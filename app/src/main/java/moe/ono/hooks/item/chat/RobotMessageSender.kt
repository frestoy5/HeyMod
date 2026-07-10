// 路径: main/java/moe/ono/hooks/item/chat/RobotMessageSender.kt
package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.content.Context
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
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import org.json.JSONObject

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/机器人代发",
    description = "在快捷菜单中切换，使用QQ官方机器人接口代发消息/图片，支持长按撤回\n* 由于官方机器人的限制，群聊需绑定 OpenID"
)
class RobotMessageSender : BaseClickableFunctionHookItem(), OnMenuBuilder {

    private data class SentBotMessage(
        val botMsgId: String,
        val content: String,
        val timestamp: Long
    )

    companion object {
        var isRobotModeEnabled = false
        
        @Volatile
        private var cachedAccessToken: String? = null
        @Volatile
        private var tokenExpiresAt: Long = 0

        // 用于匹配撤回的已发送消息记录缓存（2分钟有效）
        private val sentMessagesCache = ConcurrentLinkedQueue<SentBotMessage>()
    }

    // 注册长按消息菜单的目标组件
    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.text.AIOTextContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.pic.AIOPicContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.reply.AIOReplyComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.mix.AIOMixContentComponent"
    )

    override fun entry(classLoader: ClassLoader) {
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
            override val menuName: String = "绑定当前群/好友 OpenID"

            override fun clickHandle(context: Context) {
                showBindingDialog(context)
            }
        })

        // 3. 监听并拦截发消息（文本与图片）
        QQSendMsgListener.listeners.add { param, elems ->
            if (!getItem(RobotMessageSender::class.java).isEnabled || !isRobotModeEnabled) return@add

            val realTargetId = Session.getCurrentPeerID()
            val chatType = Session.getCurrentChatType()
            val targetType = if (chatType == 2) "group" else "c2c"

            val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
            val finalTargetId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

            // 拦截单条文本
            if (elems.size == 1 && elems[0].textElement != null) {
                val text = elems[0].textElement.content
                if (!text.isNullOrEmpty()) {
                    param.result = null // 拦截
                    sendTextViaRobot(text, finalTargetId, targetType)
                }
            }
            // 拦截单张图片
            else if (elems.size == 1 && elems[0].picElement != null) {
                val picElem = elems[0].picElement
                param.result = null // 拦截

                var imageUrl = picElem.originImageUrl
                if (imageUrl.isNullOrEmpty() && !picElem.md5HexStr.isNullOrEmpty()) {
                    imageUrl = "https://gchat.qpic.cn/gchatpic_new/0/0-0-${picElem.md5HexStr.uppercase()}/0"
                }

                if (!imageUrl.isNullOrEmpty()) {
                    sendImageViaRobot(imageUrl, finalTargetId, targetType, picElem.md5HexStr ?: "")
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "无法提取图片链接，发送失败") }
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
                // 1. 尝试提取长按消息的特征标识（文本内容或图片MD5）
                val contentIdentifier = extractContentFromMsgItem(aioMsgItem)
                
                // 2. 匹配本地两分钟内的缓存记录
                var finalBotMsgId = ""
                if (contentIdentifier.isNotEmpty()) {
                    val match = sentMessagesCache.firstOrNull { it.content == contentIdentifier }
                    if (match != null) {
                        finalBotMsgId = match.botMsgId
                    }
                }
                
                // 3. 回退机制：若无内容匹配，采用最新发出的消息
                if (finalBotMsgId.isEmpty()) {
                    val latest = sentMessagesCache.lastOrNull()
                    if (latest != null) {
                        finalBotMsgId = latest.botMsgId
                    }
                }

                if (finalBotMsgId.isEmpty()) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "无法找到机器人对应的消息记录或已超时") }
                    return@createItemIconNt
                }

                val realTargetId = Session.getCurrentPeerID()
                val isGroup = Session.getCurrentChatType() == 2
                val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
                val finalTargetId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

                recallViaRobot(finalBotMsgId, finalTargetId, isGroup)

            } catch (e: Exception) {
                Logger.e("RobotRecall", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "撤回流程异常") }
            }
        }
        param.result = listOf(item) + param.result as List<*>
    }

    // ==========================================
    // 接口请求方法集
    // ==========================================

    private fun getApiBaseUrl(): String {
        val isSandbox = ConfigManager.dGetBoolean(Constants.PrekCfgXXX + "robot_use_sandbox", false)
        return if (isSandbox) "https://sandbox.api.sgroup.qq.com" else "https://api.sgroup.qq.com"
    }

    @Synchronized
    private fun getAccessToken(onSuccess: (String) -> Unit, onFailure: (String) -> Unit) {
        val appId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_appid", "")
        val clientSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_client_secret", "")
        if (appId.isEmpty() || clientSecret.isEmpty()) {
            onFailure("请在模块设置中完善机器人 AppID 与 Secret 凭证")
            return
        }

        val now = System.currentTimeMillis()
        val currentToken = cachedAccessToken
        if (currentToken != null && now < tokenExpiresAt) {
            onSuccess(currentToken)
            return
        }

        val request = Request.Builder()
            .url("https://bots.qq.com/app/getAppAccessToken")
            .post(okhttp3.RequestBody.create(
                okhttp3.MediaType.parse("application/json; charset=utf-8"),
                "{\"appId\":\"$appId\",\"clientSecret\":\"$clientSecret\"}"
            ))
            .build()

        OkHttpClient().newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onFailure("获取凭证失败: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    onFailure("获取凭证返回异常: HTTP ${response.code}")
                    return
                }
                try {
                    val json = JSONObject(body)
                    val token = json.getString("access_token")
                    val expires = json.getLong("expires_in")
                    cachedAccessToken = token
                    tokenExpiresAt = System.currentTimeMillis() + (expires - 60) * 1000L
                    onSuccess(token)
                } catch (e: Exception) {
                    onFailure("解析凭据失败")
                }
            }
        })
    }

    private fun sendTextViaRobot(content: String, targetId: String, targetType: String) {
        getAccessToken(
            onSuccess = { token ->
                val baseUrl = getApiBaseUrl()
                val path = if (targetType == "group") "/v2/groups/$targetId/messages" else "/v2/users/$targetId/messages"
                val randomSeq = java.util.Random().nextInt(999999) + 1

                val json = JSONObject().apply {
                    put("msg_type", 0)
                    put("content", content)
                    put("msg_seq", randomSeq)
                }

                val request = Request.Builder()
                    .url(baseUrl + path)
                    .addHeader("Authorization", "QQBot $token")
                    .addHeader("Content-Type", "application/json")
                    .post(okhttp3.RequestBody.create(okhttp3.MediaType.parse("application/json; charset=utf-8"), json.toString()))
                    .build()

                OkHttpClient().newCall(request).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        Logger.e("RobotMessageSender", e)
                        SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "代发文本连接异常") }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val body = response.body?.string() ?: ""
                        if (response.isSuccessful) {
                            try {
                                val resJson = JSONObject(body)
                                val msgId = resJson.optString("id", "")
                                if (msgId.isNotEmpty()) {
                                    addToSentCache(msgId, content)
                                }
                            } catch (e: Exception) {
                                Logger.e("RobotMessageSender", e)
                            }
                        } else {
                            SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "代发失败: $body") }
                        }
                    }
                })
            },
            onFailure = { errorMsg ->
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), errorMsg) }
            }
        )
    }

    private fun sendImageViaRobot(imageUrl: String, targetId: String, targetType: String, md5: String) {
        SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "正在上传图片到开放平台...") }
        getAccessToken(
            onSuccess = { token ->
                // Step 1: 上传图片获取凭证
                uploadFile(
                    token = token,
                    targetId = targetId,
                    targetType = targetType,
                    fileType = 1, // 1 表示图片
                    url = imageUrl,
                    onSuccess = { fileInfo ->
                        // Step 2: 发送媒体消息
                        val baseUrl = getApiBaseUrl()
                        val path = if (targetType == "group") "/v2/groups/$targetId/messages" else "/v2/users/$targetId/messages"
                        val randomSeq = java.util.Random().nextInt(999999) + 1

                        val mediaObj = JSONObject().apply {
                            put("file_info", fileInfo)
                        }
                        val json = JSONObject().apply {
                            put("msg_type", 7)
                            put("media", mediaObj)
                            put("msg_seq", randomSeq)
                        }

                        val request = Request.Builder()
                            .url(baseUrl + path)
                            .addHeader("Authorization", "QQBot $token")
                            .addHeader("Content-Type", "application/json")
                            .post(okhttp3.RequestBody.create(okhttp3.MediaType.parse("application/json; charset=utf-8"), json.toString()))
                            .build()

                        OkHttpClient().newCall(request).enqueue(object : Callback {
                            override fun onFailure(call: Call, e: IOException) {
                                Logger.e("RobotMessageSender", e)
                                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送媒体消息失败") }
                            }

                            override fun onResponse(call: Call, response: Response) {
                                val body = response.body?.string() ?: ""
                                if (response.isSuccessful) {
                                    try {
                                        val resJson = JSONObject(body)
                                        val msgId = resJson.optString("id", "")
                                        if (msgId.isNotEmpty()) {
                                            addToSentCache(msgId, md5)
                                        }
                                    } catch (e: Exception) {
                                        Logger.e("RobotMessageSender", e)
                                    }
                                } else {
                                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送媒体消息返回失败: $body") }
                                }
                            }
                        })
                    },
                    onFailure = { errorMsg ->
                        SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), errorMsg) }
                    }
                )
            },
            onFailure = { errorMsg ->
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), errorMsg) }
            }
        )
    }

    private fun uploadFile(
        token: String,
        targetId: String,
        targetType: String,
        fileType: Int,
        url: String,
        onSuccess: (String) -> Unit,
        onFailure: (String) -> Unit
    ) {
        val baseUrl = getApiBaseUrl()
        val path = if (targetType == "group") "/v2/groups/$targetId/files" else "/v2/users/$targetId/files"

        val jsonBody = JSONObject().apply {
            put("file_type", fileType)
            put("url", url)
        }

        val request = Request.Builder()
            .url(baseUrl + path)
            .addHeader("Authorization", "QQBot $token")
            .addHeader("Content-Type", "application/json")
            .post(okhttp3.RequestBody.create(okhttp3.MediaType.parse("application/json; charset=utf-8"), jsonBody.toString()))
            .build()

        OkHttpClient().newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onFailure("向平台上传媒体失败: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    onFailure("平台拒绝上传: HTTP ${response.code} $body")
                    return
                }
                try {
                    val json = JSONObject(body)
                    val fileInfo = json.optString("file_info", json.optString("file_uuid", ""))
                    if (fileInfo.isNotEmpty()) {
                        onSuccess(fileInfo)
                    } else {
                        onFailure("上传响应参数缺失: $body")
                    }
                } catch (e: Exception) {
                    onFailure("解析上传响应错误")
                }
            }
        })
    }

    private fun recallViaRobot(messageId: String, targetId: String, isGroup: Boolean) {
        SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "请求官方撤回中...") }
        getAccessToken(
            onSuccess = { token ->
                val baseUrl = getApiBaseUrl()
                val path = if (isGroup) {
                    "/v2/groups/$targetId/messages/$messageId"
                } else {
                    "/v2/users/$targetId/messages/$messageId"
                }

                val request = Request.Builder()
                    .url(baseUrl + path)
                    .addHeader("Authorization", "QQBot $token")
                    .delete()
                    .build()

                OkHttpClient().newCall(request).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        Logger.e("RobotMessageSender", e)
                        SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "撤回网络异常") }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val body = response.body?.string() ?: ""
                        if (response.isSuccessful || response.code == 204 || response.code == 200) {
                            SyncUtils.runOnUiThread { Toasts.success(HostInfo.getApplication(), "已撤回代发消息") }
                        } else {
                            SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "撤回请求被官方拒绝: $body") }
                        }
                    }
                })
            },
            onFailure = { errorMsg ->
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), errorMsg) }
            }
        )
    }

    private fun addToSentCache(botMsgId: String, content: String) {
        val now = System.currentTimeMillis()
        // 自动清理过期(超过2分钟，即官方撤回有效期)的消息
        val iterator = sentMessagesCache.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().timestamp > 120 * 1000L) {
                iterator.remove()
            }
        }
        sentMessagesCache.add(SentBotMessage(botMsgId, content, now))
    }

    private fun extractContentFromMsgItem(msgItem: Any): String {
        try {
            val elements = Reflex.invokeVirtual(msgItem, "getElements") as? List<*>
            if (elements != null && elements.isNotEmpty()) {
                val firstElem = elements[0]
                if (firstElem != null) {
                    val textElem = Reflex.invokeVirtual(firstElem, "getTextElement")
                    if (textElem != null) {
                        return Reflex.invokeVirtual(textElem, "getContent") as? String ?: ""
                    }
                    val picElem = Reflex.invokeVirtual(firstElem, "getPicElement")
                    if (picElem != null) {
                        return Reflex.invokeVirtual(picElem, "getMd5HexStr") as? String ?: ""
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("ExtractContent", e)
        }
        return ""
    }

    // ==========================================
    // UI: 对话框
    // ==========================================

    private fun showBindingDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val realId = try { Session.getCurrentPeerID() } catch (e: Exception) { "" }
        if (realId.isEmpty()) return Toasts.error(fixContext, "无法获取当前会话")

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("绑定机器人 OpenID")
            setMessage("当前真实 ID：$realId\n\n请在下方填入机器人返回的群聊/好友 OpenID：")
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
            hint = "机器人 AppID"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_appid", ""))
        }
        val etClientSecret = EditText(fixContext).apply {
            hint = "机器人 Client Secret (密钥)"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_client_secret", ""))
        }
        val cbSandbox = MaterialCheckBox(fixContext).apply {
            text = "使用沙箱测试环境"
            isChecked = ConfigManager.dGetBoolean(Constants.PrekCfgXXX + "robot_use_sandbox", false)
        }
        
        layout.addView(cbEnable)
        layout.addView(etAppId)
        layout.addView(etClientSecret)
        layout.addView(cbSandbox)

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("机器人代发配置 (官方 API)")
            setView(layout)
            setPositiveButton("保存") { _, _ ->
                val isChecked = cbEnable.isChecked
                globalItem.isEnabled = isChecked
                ConfigManager.dPutBoolean(Constants.PrekClickableXXX + globalItem.path, isChecked)
                if (isChecked) globalItem.startLoad()

                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_appid", etAppId.text.toString().trim())
                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_client_secret", etClientSecret.text.toString().trim())
                ConfigManager.dPutBoolean(Constants.PrekCfgXXX + "robot_use_sandbox", cbSandbox.isChecked)
                
                // 重置 Token 强制重新请求
                cachedAccessToken = null
                tokenExpiresAt = 0

                Toasts.success(fixContext, "保存成功，请重启 QQ 生效")
            }
            setNegativeButton("取消", null)
        }.show()
    }

    override fun alwaysRun(): Boolean = true
}
