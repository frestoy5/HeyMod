package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.content.Context
import android.os.Environment
import android.util.Base64
import android.widget.EditText
import android.widget.LinearLayout
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import de.robv.android.xposed.XC_MethodHook
import moe.ono.R
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.api.QQSendMsgListener
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.dispatcher.OnMenuBuilder
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.reflex.Reflex
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.AppRuntimeHelper
import moe.ono.util.CustomMenu
import moe.ono.util.HostInfo
import moe.ono.util.Logger
import moe.ono.util.Session
import moe.ono.util.SyncUtils
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/机器人代发",
    description = "在快捷菜单中切换，使用官方机器人 API 代发消息/图片，支持长按撤回\n* 群聊需绑定群 OpenID"
)
class RobotMessageSender : BaseClickableFunctionHookItem(), OnMenuBuilder {
    companion object {
        var isRobotModeEnabled = false

        private const val BASE_URL = "https://api.sgroup.qq.com"
        private const val JSON_TYPE = "application/json; charset=utf-8"
        private const val LOG_FILE_NAME = "robot_sender.log"

        // 缓存：QQ本地msgId -> 官方API返回的消息ID（用于撤回）
        private val sentMessageIds = ConcurrentHashMap<String, SentMessageInfo>()

        data class SentMessageInfo(
            val apiMessageId: String,  // 官方API返回的ID (ROBOT1.0_xxx)
            val timestamp: Long        // 发送时间
        )

        @Volatile
        private var cachedAccessToken: String? = null

        @Volatile
        private var tokenExpireTime: Long = 0

        private val httpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        private fun getLogFile(): File {
            val dir = File(Environment.getExternalStorageDirectory(), "Download")
            if (!dir.exists()) dir.mkdirs()
            return File(dir, LOG_FILE_NAME)
        }

        fun log(tag: String, message: String) {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
            val line = "[$time] [$tag] $message\n"
            try {
                getLogFile().appendText(line)
            } catch (_: Exception) {}
            Logger.d("$tag: $message")
        }

        fun logError(tag: String, message: String, e: Exception? = null) {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
            val errorDetail = if (e != null) " | Exception: ${e.javaClass.simpleName}: ${e.message}" else ""
            val line = "[$time] [ERROR][$tag] $message$errorDetail\n"
            try {
                getLogFile().appendText(line)
            } catch (_: Exception) {}
            if (e != null) Logger.e(tag, e) else Logger.e(tag, RuntimeException(message))
        }

        // 清理超过 2 分钟的缓存消息 ID
        private fun cleanExpiredSentIds() {
            val now = System.currentTimeMillis()
            sentMessageIds.entries.removeAll { now - it.value.timestamp > 120_000 }
        }
    }

    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.text.AIOTextContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.pic.AIOPicContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.reply.AIOReplyComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.mix.AIOMixContentComponent"
    )

    override fun entry(classLoader: ClassLoader) {
        log("Init", "RobotMessageSender 初始化")

        // 1. 快捷菜单：开关代发模式
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean = getItem(RobotMessageSender::class.java).isEnabled
            override val menuName: String
                get() = if (isRobotModeEnabled) "关闭机器人代发" else "开启机器人代发"

            override fun clickHandle(context: Context) {
                isRobotModeEnabled = !isRobotModeEnabled
                Toasts.info(context, if (isRobotModeEnabled) "已切换至: 机器人代发模式" else "已恢复: 正常说话模式")
            }
        })

        // 2. 快捷菜单：绑定当前会话的 OpenID
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean = getItem(RobotMessageSender::class.java).isEnabled
            override val menuName: String = "绑定当前群 OpenID"

            override fun clickHandle(context: Context) {
                showBindingDialog(context)
            }
        })

        // 3. 快捷菜单：查看最近发送的消息（用于调试撤回）
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean = getItem(RobotMessageSender::class.java).isEnabled
            override val menuName: String = "撤回最近一条机器人消息"

            override fun clickHandle(context: Context) {
                recallLastMessage(context)
            }
        })

        // 4. 监听并拦截发消息（文本与图片）
        QQSendMsgListener.listeners.add { param, elems ->
            if (!getItem(RobotMessageSender::class.java).isEnabled || !isRobotModeEnabled) return@add

            val realTargetId = Session.getCurrentPeerID()
            val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
            val groupOpenId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

            log("Intercept", "拦截消息 -> groupOpenId=$groupOpenId, elems.size=${elems.size}")

            // 拦截单条文本
            if (elems.size == 1 && elems[0].textElement != null) {
                val text = elems[0].textElement.content
                if (!text.isNullOrEmpty()) {
                    log("Intercept", "拦截文本: $text")
                    param.result = null
                    sendTextMessage(groupOpenId, text)
                }
            }
            // 拦截单张图片
            else if (elems.size == 1 && elems[0].picElement != null) {
                val picElem = elems[0].picElement
                param.result = null

                // 优先使用本地文件路径转 base64
                val localPath = picElem.sourcePath
                log("Intercept", "拦截图片: localPath=$localPath, originUrl=${picElem.originImageUrl}")

                if (!localPath.isNullOrEmpty() && File(localPath).exists()) {
                    sendImageByFile(groupOpenId, File(localPath))
                } else {
                    // 本地文件不存在，尝试用 URL（可能失败）
                    var imageUrl = picElem.originImageUrl
                    if (imageUrl.isNullOrEmpty() && !picElem.md5HexStr.isNullOrEmpty()) {
                        imageUrl = "https://gchat.qpic.cn/gchatpic_new/0/0-0-${picElem.md5HexStr.uppercase()}/0"
                    }
                    if (!imageUrl.isNullOrEmpty()) {
                        sendMediaMessage(groupOpenId, 1, imageUrl)
                    } else {
                        logError("Intercept", "无法提取图片链接或本地路径")
                        SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "无法提取图片，发送失败") }
                    }
                }
            }
        }
    }

    // ==========================================
    // 长按消息菜单：机器人代撤回
    // ==========================================
    override fun onGetMenu(aioMsgItem: Any, targetType: String, param: XC_MethodHook.MethodHookParam) {
        if (!getItem(RobotMessageSender::class.java).isEnabled) return

        val item: Any = CustomMenu.createItemIconNt(
            aioMsgItem,
            "机器人代撤回",
            R.drawable.ic_baseline_auto_fix_high_24,
            R.id.item_respond_face
        ) {
            try {
                val msgId = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
                val realTargetId = Session.getCurrentPeerID()
                val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
                val groupOpenId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

                // 尝试从缓存找到对应的 API 消息 ID
                val sentInfo = sentMessageIds[msgId.toString()]
                if (sentInfo != null) {
                    log("Recall", "找到缓存: localMsgId=$msgId -> apiMsgId=${sentInfo.apiMessageId}")
                    recallMessage(groupOpenId, sentInfo.apiMessageId)
                } else {
                    log("Recall", "缓存未命中: localMsgId=$msgId, 尝试直接使用")
                    // 如果缓存里没有，说明不是机器人发的消息，或者已过期
                    SyncUtils.runOnUiThread {
                        Toasts.error(HostInfo.getApplication(), "该消息不是机器人发的，或已超过2分钟")
                    }
                }
            } catch (e: Exception) {
                logError("Recall", "获取消息ID失败", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "获取消息ID失败") }
            }
        }
        param.result = listOf(item) + param.result as List<*>
    }

    // ==========================================
    // 撤回最近一条机器人消息
    // ==========================================
    private fun recallLastMessage(context: Context) {
        cleanExpiredSentIds()
        if (sentMessageIds.isEmpty()) {
            Toasts.error(context, "没有可撤回的消息（2分钟内）")
            return
        }

        // 取最近一条
        val latest = sentMessageIds.entries.maxByOrNull { it.value.timestamp }
        if (latest != null) {
            val realTargetId = Session.getCurrentPeerID()
            val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
            val groupOpenId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

            log("Recall", "撤回最近消息: apiMsgId=${latest.value.apiMessageId}")
            recallMessage(groupOpenId, latest.value.apiMessageId)
            sentMessageIds.remove(latest.key)
        }
    }

    // ==========================================
    // 官方 API 鉴权
    // ==========================================

    private fun getAccessToken(): String? {
        if (cachedAccessToken != null && System.currentTimeMillis() < tokenExpireTime) {
            log("Auth", "使用缓存 token")
            return cachedAccessToken
        }

        val appId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_app_id", "")
        val clientSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_client_secret", "")

        log("Auth", "请求新 token: appId=$appId")

        if (appId.isEmpty() || clientSecret.isEmpty()) {
            logError("Auth", "appId 或 clientSecret 为空")
            return null
        }

        val body = JSONObject().apply {
            put("appId", appId)
            put("clientSecret", clientSecret)
        }

        val request = Request.Builder()
            .url("https://bots.qq.com/app/getAppAccessToken")
            .post(body.toString().toRequestBody(JSON_TYPE.toMediaType()))
            .build()

        return try {
            val response = httpClient.newCall(request).execute()
            val respBody = response.body?.string() ?: ""
            log("Auth", "token 响应: code=${response.code}, body=$respBody")

            val json = JSONObject(respBody)
            val token = json.optString("access_token", "")
            val expiresIn = json.optString("expires_in", "7200").toIntOrNull() ?: 7200

            if (token.isNotEmpty()) {
                cachedAccessToken = token
                tokenExpireTime = System.currentTimeMillis() + (expiresIn - 60) * 1000L
                log("Auth", "token 获取成功, 有效期 ${expiresIn}s")
                token
            } else {
                logError("Auth", "token 为空: $respBody")
                null
            }
        } catch (e: Exception) {
            logError("Auth", "获取 token 异常", e)
            null
        }
    }

    // ==========================================
    // 官方 API 请求方法
    // ==========================================

    private fun sendTextMessage(groupOpenId: String, content: String) {
        Thread {
            try {
                val token = getAccessToken()
                if (token == null) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }

                val body = JSONObject().apply {
                    put("msg_type", 0)
                    put("content", content)
                    put("msg_seq", (1..999999).random())
                }

                val url = "$BASE_URL/v2/groups/$groupOpenId/messages"
                log("SendText", "请求: POST $url")
                log("SendText", "请求体: $body")

                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "QQBot $token")
                    .post(body.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()

                val response = httpClient.newCall(request).execute()
                val respBody = response.body?.string() ?: ""
                log("SendText", "响应: code=${response.code}, body=$respBody")

                if (response.isSuccessful) {
                    val json = JSONObject(respBody)
                    val apiMsgId = json.optString("id", "")
                    if (apiMsgId.isNotEmpty()) {
                        // 缓存 API 消息 ID，用于后续撤回
                        // 注意：这里我们无法直接拿到 QQ 本地 msgId，所以按时间存
                        sentMessageIds[System.currentTimeMillis().toString()] = SentMessageInfo(apiMsgId, System.currentTimeMillis())
                        cleanExpiredSentIds()
                        log("SendText", "已缓存消息ID: $apiMsgId")
                    }
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送失败: $respBody") }
                }
            } catch (e: Exception) {
                logError("SendText", "发送异常", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送异常: ${e.message}") }
            }
        }.start()
    }

    private fun sendImageByFile(groupOpenId: String, file: File) {
        Thread {
            try {
                val token = getAccessToken()
                if (token == null) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }

                SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "正在上传图片...") }

                // 读取文件转 base64
                val fileBytes = file.readBytes()
                val base64Data = Base64.encodeToString(fileBytes, Base64.NO_WRAP)
                log("SendImage", "图片文件大小: ${fileBytes.size} bytes, base64长度: ${base64Data.length}")

                // 第一步：上传文件
                val uploadBody = JSONObject().apply {
                    put("file_type", 1)
                    put("file_data", base64Data)
                }

                val uploadUrl = "$BASE_URL/v2/groups/$groupOpenId/files"
                log("SendImage", "上传请求: POST $uploadUrl")

                val uploadRequest = Request.Builder()
                    .url(uploadUrl)
                    .addHeader("Authorization", "QQBot $token")
                    .post(uploadBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()

                val uploadResponse = httpClient.newCall(uploadRequest).execute()
                val uploadRespBody = uploadResponse.body?.string() ?: ""
                log("SendImage", "上传响应: code=${uploadResponse.code}, body=$uploadRespBody")

                if (!uploadResponse.isSuccessful) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传图片失败: $uploadRespBody") }
                    return@Thread
                }

                val uploadJson = JSONObject(uploadRespBody)
                val fileInfo = uploadJson.optString("file_info", "")
                if (fileInfo.isEmpty()) {
                    logError("SendImage", "上传返回无 file_info: $uploadRespBody")
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传返回无 file_info") }
                    return@Thread
                }

                // 第二步：发送富媒体消息
                val msgBody = JSONObject().apply {
                    put("msg_type", 7)
                    put("media", JSONObject().put("file_info", fileInfo))
                    put("msg_seq", (1..999999).random())
                }

                val msgUrl = "$BASE_URL/v2/groups/$groupOpenId/messages"
                log("SendImage", "发送请求: POST $msgUrl")

                val msgRequest = Request.Builder()
                    .url(msgUrl)
                    .addHeader("Authorization", "QQBot $token")
                    .post(msgBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()

                val msgResponse = httpClient.newCall(msgRequest).execute()
                val msgRespBody = msgResponse.body?.string() ?: ""
                log("SendImage", "发送响应: code=${msgResponse.code}, body=$msgRespBody")

                if (msgResponse.isSuccessful) {
                    val json = JSONObject(msgRespBody)
                    val apiMsgId = json.optString("id", "")
                    if (apiMsgId.isNotEmpty()) {
                        sentMessageIds[System.currentTimeMillis().toString()] = SentMessageInfo(apiMsgId, System.currentTimeMillis())
                        cleanExpiredSentIds()
                    }
                    SyncUtils.runOnUiThread { Toasts.success(HostInfo.getApplication(), "图片发送成功") }
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送图片失败: $msgRespBody") }
                }
            } catch (e: Exception) {
                logError("SendImage", "发送图片异常", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送图片异常: ${e.message}") }
            }
        }.start()
    }

    private fun sendMediaMessage(groupOpenId: String, fileType: Int, url: String) {
        Thread {
            try {
                val token = getAccessToken()
                if (token == null) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }

                SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "正在上传媒体文件...") }

                val uploadBody = JSONObject().apply {
                    put("file_type", fileType)
                    put("url", url)
                }

                val uploadUrl = "$BASE_URL/v2/groups/$groupOpenId/files"
                log("SendMedia", "上传请求: POST $uploadUrl")
                log("SendMedia", "上传请求体: $uploadBody")

                val uploadRequest = Request.Builder()
                    .url(uploadUrl)
                    .addHeader("Authorization", "QQBot $token")
                    .post(uploadBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()

                val uploadResponse = httpClient.newCall(uploadRequest).execute()
                val uploadRespBody = uploadResponse.body?.string() ?: ""
                log("SendMedia", "上传响应: code=${uploadResponse.code}, body=$uploadRespBody")

                if (!uploadResponse.isSuccessful) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传失败: $uploadRespBody") }
                    return@Thread
                }

                val uploadJson = JSONObject(uploadRespBody)
                val fileInfo = uploadJson.optString("file_info", "")
                if (fileInfo.isEmpty()) {
                    logError("SendMedia", "上传返回无 file_info: $uploadRespBody")
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传返回无 file_info") }
                    return@Thread
                }

                val msgBody = JSONObject().apply {
                    put("msg_type", 7)
                    put("media", JSONObject().put("file_info", fileInfo))
                    put("msg_seq", (1..999999).random())
                }

                val msgUrl = "$BASE_URL/v2/groups/$groupOpenId/messages"
                log("SendMedia", "发送请求: POST $msgUrl")

                val msgRequest = Request.Builder()
                    .url(msgUrl)
                    .addHeader("Authorization", "QQBot $token")
                    .post(msgBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()

                val msgResponse = httpClient.newCall(msgRequest).execute()
                val msgRespBody = msgResponse.body?.string() ?: ""
                log("SendMedia", "发送响应: code=${msgResponse.code}, body=$msgRespBody")

                if (msgResponse.isSuccessful) {
                    val json = JSONObject(msgRespBody)
                    val apiMsgId = json.optString("id", "")
                    if (apiMsgId.isNotEmpty()) {
                        sentMessageIds[System.currentTimeMillis().toString()] = SentMessageInfo(apiMsgId, System.currentTimeMillis())
                        cleanExpiredSentIds()
                    }
                    SyncUtils.runOnUiThread { Toasts.success(HostInfo.getApplication(), "媒体发送成功") }
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送媒体失败: $msgRespBody") }
                }
            } catch (e: Exception) {
                logError("SendMedia", "发送媒体异常", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送媒体异常: ${e.message}") }
            }
        }.start()
    }

    private fun recallMessage(groupOpenId: String, messageId: String) {
        Thread {
            try {
                val token = getAccessToken()
                if (token == null) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }

                SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "请求撤回中...") }

                val recallUrl = "$BASE_URL/v2/groups/$groupOpenId/messages/$messageId"
                log("Recall", "撤回请求: DELETE $recallUrl")

                val request = Request.Builder()
                    .url(recallUrl)
                    .addHeader("Authorization", "QQBot $token")
                    .delete()
                    .build()

                val response = httpClient.newCall(request).execute()
                val respBody = response.body?.string() ?: ""
                log("Recall", "撤回响应: code=${response.code}, body=$respBody")

                if (response.isSuccessful || response.code == 200) {
                    SyncUtils.runOnUiThread { Toasts.success(HostInfo.getApplication(), "撤回成功") }
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "撤回失败: $respBody") }
                }
            } catch (e: Exception) {
                logError("Recall", "撤回异常", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "撤回异常: ${e.message}") }
            }
        }.start()
    }

    // ==========================================
    // UI: 对话框
    // ==========================================

    private fun showBindingDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val realId = try { Session.getCurrentPeerID() } catch (e: Exception) { "" }
        if (realId.isEmpty()) return Toasts.error(fixContext, "无法获取当前会话")

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("绑定群 OpenID")
            setMessage("当前真实 ID：$realId\n\n请在下方填入群的 OpenID（32位大写字母数字）：")
            <file_content>
            val etOpenId = EditText(fixContext).apply {
                hint = "留空则使用真实数字 ID"
                setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realId", ""))
            }
            setView(LinearLayout(fixContext).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(50, 0, 50, 50)
                addView(etOpenId)
            })
            setPositiveButton("保存") { _, _ ->
                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_openid_$realId", etOpenId.text.toString().trim())
                Toasts.success(fixContext, "绑定成功！")
            }
            setNegativeButton("取消", null)
        }.show()
    }

    override fun onClick(context: Context?) {
        if (context == null) return
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val layout = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 50, 50, 50)
        }

        val globalItem = getItem(RobotMessageSender::class.java)

        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用此功能"
            isChecked = globalItem.isEnabled
        }
        val etAppId = EditText(fixContext).apply {
            hint = "App ID（机器人 appid）"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_app_id", ""))
        }
        val etClientSecret = EditText(fixContext).apply {
            hint = "Client Secret（机器人密钥）"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_client_secret", ""))
        }

        layout.addView(cbEnable)
        layout.addView(etAppId)
        layout.addView(etClientSecret)

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("机器人代发配置（官方 API）")
            setMessage("日志文件路径: Download/$LOG_FILE_NAME")
            setView(layout)
            setPositiveButton("保存") { _, _ ->
                val isChecked = cbEnable.isChecked
                globalItem.isEnabled = isChecked
                ConfigManager.dPutBoolean(Constants.PrekClickableXXX + globalItem.path, isChecked)
                if (isChecked) globalItem.startLoad()

                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_app_id", etAppId.text.toString().trim())
                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_client_secret", etClientSecret.text.toString().trim())

                cachedAccessToken = null
                tokenExpireTime = 0

                Toasts.success(fixContext, "保存成功")
            }
            setNeutralButton("清除日志") { _, _ ->
                try {
                    getLogFile().writeText("")
                    Toasts.success(fixContext, "日志已清除")
                } catch (e: Exception) {
                    Toasts.error(fixContext, "清除失败: ${e.message}")
                }
            }
            setNegativeButton("取消", null)
        }.show()
    }

    override fun alwaysRun(): Boolean = true
}
