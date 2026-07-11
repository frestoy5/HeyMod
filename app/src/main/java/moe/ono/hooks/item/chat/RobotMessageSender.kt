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
    description = "在快捷菜单中切换，使用官方机器人 API 代发消息/图片/视频/语音/文件，支持撤回\n* 群聊需绑定群 OpenID"
)
class RobotMessageSender : BaseClickableFunctionHookItem(), OnMenuBuilder {
    companion object {
        var isRobotModeEnabled = false

        private const val BASE_URL = "https://api.sgroup.qq.com"
        private const val JSON_TYPE = "application/json; charset=utf-8"
        private const val LOG_FILE_NAME = "robot_sender.log"

        private val sentMessageIds = ConcurrentHashMap<String, SentMessageInfo>()

        data class SentMessageInfo(
            val apiMessageId: String,
            val timestamp: Long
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
            try { getLogFile().appendText(line) } catch (_: Exception) {}
            Logger.d("$tag: $message")
        }

        fun logError(tag: String, message: String, e: Exception? = null) {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date())
            val errorDetail = if (e != null) " | Exception: ${e.javaClass.simpleName}: ${e.message}" else ""
            val line = "[$time] [ERROR][$tag] $message$errorDetail\n"
            try { getLogFile().appendText(line) } catch (_: Exception) {}
            if (e != null) Logger.e(tag, e) else Logger.e(tag, RuntimeException(message))
        }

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

        // 2. 快捷菜单：绑定 OpenID
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean = getItem(RobotMessageSender::class.java).isEnabled
            override val menuName: String = "绑定当前群 OpenID"
            override fun clickHandle(context: Context) { showBindingDialog(context) }
        })

        // 3. 快捷菜单：撤回最近一条
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean = getItem(RobotMessageSender::class.java).isEnabled
            override val menuName: String = "撤回最近一条机器人消息"
            override fun clickHandle(context: Context) { recallLastMessage(context) }
        })

        // 4. 监听并拦截发消息
        QQSendMsgListener.listeners.add { param, elems ->
            if (!getItem(RobotMessageSender::class.java).isEnabled || !isRobotModeEnabled) return@add

            val realTargetId = Session.getCurrentPeerID()
            val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
            val groupOpenId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

            log("Intercept", "拦截消息 -> groupOpenId=$groupOpenId, elems.size=${elems.size}")

            // 文本
            if (elems.size == 1 && elems[0].textElement != null) {
                val text = elems[0].textElement.content
                if (!text.isNullOrEmpty()) {
                    log("Intercept", "拦截文本: $text")
                    param.result = null
                    sendTextMessage(groupOpenId, text)
                }
            }
            // 图片
            else if (elems.size == 1 && elems[0].picElement != null) {
                val picElem = elems[0].picElement
                param.result = null
                val localPath = picElem.sourcePath
                log("Intercept", "拦截图片: localPath=$localPath")
                if (!localPath.isNullOrEmpty() && File(localPath).exists()) {
                    sendFileByBase64(groupOpenId, File(localPath), 1)
                } else {
                    var imageUrl = picElem.originImageUrl
                    if (imageUrl.isNullOrEmpty() && !picElem.md5HexStr.isNullOrEmpty()) {
                        imageUrl = "https://gchat.qpic.cn/gchatpic_new/0/0-0-${picElem.md5HexStr.uppercase()}/0"
                    }
                    if (!imageUrl.isNullOrEmpty()) {
                        sendMediaByUrl(groupOpenId, 1, imageUrl)
                    } else {
                        logError("Intercept", "无法提取图片")
                        SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "无法提取图片，发送失败") }
                    }
                }
            }
            // 视频
            else if (elems.size == 1 && elems[0].videoElement != null) {
                val videoElem = elems[0].videoElement
                param.result = null
                val localPath = videoElem.filePath
                log("Intercept", "拦截视频: localPath=$localPath")
                if (!localPath.isNullOrEmpty() && File(localPath).exists()) {
                    sendFileByBase64(groupOpenId, File(localPath), 2)
                } else {
                    logError("Intercept", "无法获取视频本地路径")
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "无法获取视频文件，发送失败") }
                }
            }
            // 语音
            else if (elems.size == 1 && elems[0].pttElement != null) {
                val pttElem = elems[0].pttElement
                param.result = null
                val localPath = pttElem.filePath
                log("Intercept", "拦截语音: localPath=$localPath")
                if (!localPath.isNullOrEmpty() && File(localPath).exists()) {
                    sendFileByBase64(groupOpenId, File(localPath), 3)
                } else {
                    logError("Intercept", "无法获取语音本地路径")
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "无法获取语音文件，发送失败") }
                }
            }
            // 文件
            else if (elems.size == 1 && elems[0].fileElement != null) {
                val fileElem = elems[0].fileElement
                param.result = null
                val localPath = fileElem.filePath
                log("Intercept", "拦截文件: localPath=$localPath")
                if (!localPath.isNullOrEmpty() && File(localPath).exists()) {
                    sendFileByBase64(groupOpenId, File(localPath), 4)
                } else {
                    logError("Intercept", "无法获取文件本地路径")
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "无法获取文件，发送失败") }
                }
            }
        }
    }
</file_content>

第二段（从 `onGetMenu` 到文件结束）：

<file_content>
    // ==========================================
    // 长按消息菜单：撤回最近一条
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
                val realTargetId = Session.getCurrentPeerID()
                val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
                val groupOpenId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

                cleanExpiredSentIds()
                if (sentMessageIds.isEmpty()) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "没有可撤回的机器人消息（2分钟内）") }
                    return@createItemIconNt
                }
                val latest = sentMessageIds.entries.maxByOrNull { it.value.timestamp }
                if (latest != null) {
                    log("Recall", "长按撤回最近消息: apiMsgId=${latest.value.apiMessageId}")
                    recallMessage(groupOpenId, latest.value.apiMessageId)
                    sentMessageIds.remove(latest.key)
                }
            } catch (e: Exception) {
                logError("Recall", "撤回失败", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "撤回失败") }
            }
        }
        param.result = listOf(item) + param.result as List<*>
    }

    // ==========================================
    // 撤回最近一条
    // ==========================================
    private fun recallLastMessage(context: Context) {
        cleanExpiredSentIds()
        if (sentMessageIds.isEmpty()) {
            Toasts.error(context, "没有可撤回的消息（2分钟内）")
            return
        }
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
    // 鉴权
    // ==========================================
    private fun getAccessToken(): String? {
        if (cachedAccessToken != null && System.currentTimeMillis() < tokenExpireTime) {
            return cachedAccessToken
        }
        val appId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_app_id", "")
        val clientSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_client_secret", "")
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
    // 发送文本
    // ==========================================
    private fun sendTextMessage(groupOpenId: String, content: String) {
        Thread {
            try {
                val token = getAccessToken() ?: run {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }
                val body = JSONObject().apply {
                    put("msg_type", 0)
                    put("content", content)
                    put("msg_seq", (1..999999).random())
                }
                val request = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/messages")
                    .addHeader("Authorization", "QQBot $token")
                    .post(body.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()
                val response = httpClient.newCall(request).execute()
                val respBody = response.body?.string() ?: ""
                log("SendText", "响应: code=${response.code}, body=$respBody")
                if (response.isSuccessful) {
                    val apiMsgId = JSONObject(respBody).optString("id", "")
                    if (apiMsgId.isNotEmpty()) {
                        sentMessageIds[System.currentTimeMillis().toString()] = SentMessageInfo(apiMsgId, System.currentTimeMillis())
                        cleanExpiredSentIds()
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

    // ==========================================
    // 发送富媒体（base64 上传本地文件）
    // ==========================================
    private fun sendFileByBase64(groupOpenId: String, file: File, fileType: Int) {
        val typeName = when (fileType) { 1 -> "图片"; 2 -> "视频"; 3 -> "语音"; 4 -> "文件"; else -> "媒体" }
        Thread {
            try {
                val token = getAccessToken() ?: run {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }
                SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "正在上传${typeName}...") }

                val fileBytes = file.readBytes()
                val base64Data = Base64.encodeToString(fileBytes, Base64.NO_WRAP)
                log("SendFile", "${typeName}文件大小: ${fileBytes.size} bytes")

                // 上传
                val uploadBody = JSONObject().apply {
                    put("file_type", fileType)
                    put("file_data", base64Data)
                }
                val uploadRequest = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/files")
                    .addHeader("Authorization", "QQBot $token")
                    .post(uploadBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()
                val uploadResponse = httpClient.newCall(uploadRequest).execute()
                val uploadRespBody = uploadResponse.body?.string() ?: ""
                log("SendFile", "上传响应: code=${uploadResponse.code}, body=$uploadRespBody")

                if (!uploadResponse.isSuccessful) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传${typeName}失败: $uploadRespBody") }
                    return@Thread
                }
                val fileInfo = JSONObject(uploadRespBody).optString("file_info", "")
                if (fileInfo.isEmpty()) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传返回无 file_info") }
                    return@Thread
                }

                // 发送
                val msgBody = JSONObject().apply {
                    put("msg_type", 7)
                    put("media", JSONObject().put("file_info", fileInfo))
                    put("msg_seq", (1..999999).random())
                }
                val msgRequest = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/messages")
                    .addHeader("Authorization", "QQBot $token")
                    .post(msgBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()
                val msgResponse = httpClient.newCall(msgRequest).execute()
                val msgRespBody = msgResponse.body?.string() ?: ""
                log("SendFile", "发送响应: code=${msgResponse.code}, body=$msgRespBody")

                if (msgResponse.isSuccessful) {
                    val apiMsgId = JSONObject(msgRespBody).optString("id", "")
                    if (apiMsgId.isNotEmpty()) {
                        sentMessageIds[System.currentTimeMillis().toString()] = SentMessageInfo(apiMsgId, System.currentTimeMillis())
                        cleanExpiredSentIds()
                    }
                    SyncUtils.runOnUiThread { Toasts.success(HostInfo.getApplication(), "${typeName}发送成功") }
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送${typeName}失败: $msgRespBody") }
                }
            } catch (e: Exception) {
                logError("SendFile", "发送${typeName}异常", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送${typeName}异常: ${e.message}") }
            }
        }.start()
    }

    // ==========================================
    // 发送富媒体（URL 上传）
    // ==========================================
    private fun sendMediaByUrl(groupOpenId: String, fileType: Int, url: String) {
        val typeName = when (fileType) { 1 -> "图片"; 2 -> "视频"; 3 -> "语音"; 4 -> "文件"; else -> "媒体" }
        Thread {
            try {
                val token = getAccessToken() ?: run {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }
                SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "正在上传${typeName}...") }

                val uploadBody = JSONObject().apply {
                    put("file_type", fileType)
                    put("url", url)
                }
                val uploadRequest = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/files")
                    .addHeader("Authorization", "QQBot $token")
                    .post(uploadBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()
                val uploadResponse = httpClient.newCall(uploadRequest).execute()
                val uploadRespBody = uploadResponse.body?.string() ?: ""
                log("SendMedia", "上传响应: code=${uploadResponse.code}, body=$uploadRespBody")

                if (!uploadResponse.isSuccessful) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传${typeName}失败: $uploadRespBody") }
                    return@Thread
                }
                val fileInfo = JSONObject(uploadRespBody).optString("file_info", "")
                if (fileInfo.isEmpty()) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传返回无 file_info") }
                    return@Thread
                }

                val msgBody = JSONObject().apply {
                    put("msg_type", 7)
                    put("media", JSONObject().put("file_info", fileInfo))
                    put("msg_seq", (1..999999).random())
                }
                val msgRequest = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/messages")
                    .addHeader("Authorization", "QQBot $token")
                    .post(msgBody.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()
                val msgResponse = httpClient.newCall(msgRequest).execute()
                val msgRespBody = msgResponse.body?.string() ?: ""
                log("SendMedia", "发送响应: code=${msgResponse.code}, body=$msgRespBody")

                if (msgResponse.isSuccessful) {
                    val apiMsgId = JSONObject(msgRespBody).optString("id", "")
                    if (apiMsgId.isNotEmpty()) {
                        sentMessageIds[System.currentTimeMillis().toString()] = SentMessageInfo(apiMsgId, System.currentTimeMillis())
                        cleanExpiredSentIds()
                    }
                    SyncUtils.runOnUiThread { Toasts.success(HostInfo.getApplication(), "${typeName}发送成功") }
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送${typeName}失败: $msgRespBody") }
                }
            } catch (e: Exception) {
                logError("SendMedia", "发送${typeName}异常", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送${typeName}异常: ${e.message}") }
            }
        }.start()
    }

    // ==========================================
    // 撤回
    // ==========================================
    private fun recallMessage(groupOpenId: String, messageId: String) {
        Thread {
            try {
                val token = getAccessToken() ?: run {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请先配置 App ID 和 Client Secret") }
                    return@Thread
                }
                SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "请求撤回中...") }
                val request = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/messages/$messageId")
                    .addHeader("Authorization", "QQBot $token")
                    .delete()
                    .build()
                val response = httpClient.newCall(request).execute()
                val respBody = response.body?.string() ?: ""
                log("Recall", "撤回响应: code=${response.code}, body=$respBody")
                if (response.isSuccessful) {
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
    // UI
    // ==========================================
    private fun showBindingDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val realId = try { Session.getCurrentPeerID() } catch (_: Exception) { "" }
        if (realId.isEmpty()) return Toasts.error(fixContext, "无法获取当前会话")

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("绑定群 OpenID")
            setMessage("当前真实 ID：$realId\n\n请在下方填入群的 OpenID：")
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
