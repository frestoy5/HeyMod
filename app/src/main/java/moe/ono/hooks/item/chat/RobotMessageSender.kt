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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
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

        @Volatile
        private var cachedAccessToken: String? = null

        @Volatile
        private var tokenExpireTime: Long = 0

        private val httpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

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
            override val menuName: String = "绑定当前群 OpenID"

            override fun clickHandle(context: Context) {
                showBindingDialog(context)
            }
        })

        // 3. 监听并拦截发消息（文本与图片）
        QQSendMsgListener.listeners.add { param, elems ->
            if (!getItem(RobotMessageSender::class.java).isEnabled || !isRobotModeEnabled) return@add

            val realTargetId = Session.getCurrentPeerID()
            val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
            val groupOpenId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

            // 拦截单条文本
            if (elems.size == 1 && elems[0].textElement != null) {
                val text = elems[0].textElement.content
                if (!text.isNullOrEmpty()) {
                    param.result = null
                    sendTextMessage(groupOpenId, text)
                }
            }
            // 拦截单张图片
            else if (elems.size == 1 && elems[0].picElement != null) {
                val picElem = elems[0].picElement
                param.result = null

                var imageUrl = picElem.originImageUrl
                if (imageUrl.isNullOrEmpty() && !picElem.md5HexStr.isNullOrEmpty()) {
                    imageUrl = "https://gchat.qpic.cn/gchatpic_new/0/0-0-${picElem.md5HexStr.uppercase()}/0"
                }

                if (!imageUrl.isNullOrEmpty()) {
                    sendMediaMessage(groupOpenId, 1, imageUrl)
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
                val msgId = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
                val realTargetId = Session.getCurrentPeerID()
                val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
                val groupOpenId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

                recallMessage(groupOpenId, msgId.toString())
            } catch (e: Exception) {
                Logger.e("RobotRecall", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "获取消息ID失败") }
            }
        }
        param.result = listOf(item) + param.result as List<*>
    }

    // ==========================================
    // 官方 API 鉴权
    // ==========================================

    private fun getAccessToken(): String? {
        // 缓存未过期则直接返回
        if (cachedAccessToken != null && System.currentTimeMillis() < tokenExpireTime) {
            return cachedAccessToken
        }

        val appId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_app_id", "")
        val clientSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_client_secret", "")
        if (appId.isEmpty() || clientSecret.isEmpty()) return null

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
            val respBody = response.body?.string() ?: return null
            val json = JSONObject(respBody)
            val token = json.optString("access_token", "")
            val expiresIn = json.optInt("expires_in", 7200)

            if (token.isNotEmpty()) {
                cachedAccessToken = token
                // 提前 60 秒过期，避免边界问题
                tokenExpireTime = System.currentTimeMillis() + (expiresIn - 60) * 1000L
                token
            } else {
                Logger.e("RobotAuth", "获取 token 失败: $respBody")
                null
            }
        } catch (e: Exception) {
            Logger.e("RobotAuth", e)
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

                val request = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/messages")
                    .addHeader("Authorization", "QQBot $token")
                    .post(body.toString().toRequestBody(JSON_TYPE.toMediaType()))
                    .build()

                val response = httpClient.newCall(request).execute()
                val respBody = response.body?.string() ?: ""
                Logger.d("RobotSendText: $respBody")

                if (!response.isSuccessful) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送失败: $respBody") }
                }
            } catch (e: Exception) {
                Logger.e("RobotSendText", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送异常: ${e.message}") }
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

                // 第一步：上传文件获取 file_info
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

                if (!uploadResponse.isSuccessful) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传失败: $uploadRespBody") }
                    return@Thread
                }

                val uploadJson = JSONObject(uploadRespBody)
                val fileInfo = uploadJson.optString("file_info", "")
                if (fileInfo.isEmpty()) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "上传返回无 file_info") }
                    return@Thread
                }

                // 第二步：发送富媒体消息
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
                Logger.d("RobotSendMedia: $msgRespBody")

                if (!msgResponse.isSuccessful) {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "发送媒体失败: $msgRespBody") }
                }
            } catch (e: Exception) {
                Logger.e("RobotSendMedia", e)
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

                val request = Request.Builder()
                    .url("$BASE_URL/v2/groups/$groupOpenId/messages/$messageId")
                    .addHeader("Authorization", "QQBot $token")
                    .delete()
                    .build()

                val response = httpClient.newCall(request).execute()
                val respBody = response.body?.string() ?: ""
                Logger.d("RobotRecall: code=${response.code}, body=$respBody")

                if (response.isSuccessful || response.code == 200) {
                    SyncUtils.runOnUiThread { Toasts.success(HostInfo.getApplication(), "撤回成功") }
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "撤回失败: $respBody") }
                }
            } catch (e: Exception) {
                Logger.e("RobotRecall", e)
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
            setView(layout)
            setPositiveButton("保存") { _, _ ->
                val isChecked = cbEnable.isChecked
                globalItem.isEnabled = isChecked
                ConfigManager.dPutBoolean(Constants.PrekClickableXXX + globalItem.path, isChecked)
                if (isChecked) globalItem.startLoad()

                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_app_id", etAppId.text.toString().trim())
                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_client_secret", etClientSecret.text.toString().trim())

                // 清除缓存 token，下次请求重新获取
                cachedAccessToken = null
                tokenExpireTime = 0

                Toasts.success(fixContext, "保存成功")
            }
            setNegativeButton("取消", null)
        }.show()
    }

    override fun alwaysRun(): Boolean = true
}
