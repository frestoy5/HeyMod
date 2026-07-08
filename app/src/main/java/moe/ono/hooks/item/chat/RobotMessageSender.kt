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
import moe.ono.bridge.ntapi.MsgServiceHelper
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
import java.net.URLEncoder

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/机器人代发",
    description = "在快捷菜单中切换，使用第三方平台接口代发消息/图片，支持长按撤回\n* 由于官方机器人的限制，群聊需绑定 OpenID"
)
class RobotMessageSender : BaseClickableFunctionHookItem(), OnMenuBuilder {
    companion object {
        var isRobotModeEnabled = false
    }

    // ==========================================
    // 注册长按消息菜单的目标组件（支持文本、图片、回复等）
    // ==========================================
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
            if (!this.isEnabled || !isRobotModeEnabled) return@add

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
                    sendImageViaRobot(imageUrl, finalTargetId, targetType)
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
        if (!this.isEnabled) return

        val item: Any = CustomMenu.createItemIconNt(
            aioMsgItem,
            "机器人代撤回",
            R.drawable.ic_baseline_auto_fix_high_24, // 复用魔法棒图标
            R.id.item_respond_face // 随便借用一个无冲突的ID
        ) {
            try {
                // 取出本地 msgId
                val msgId = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
                
                val realTargetId = Session.getCurrentPeerID()
                val isGroup = Session.getCurrentChatType() == 2
                val mappedOpenId = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_openid_$realTargetId", "")
                val finalTargetId = if (mappedOpenId.isNotEmpty()) mappedOpenId else realTargetId

                recallViaRobot(msgId.toString(), finalTargetId, isGroup)

            } catch (e: Exception) {
                Logger.e("RobotRecall", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "获取消息ID失败") }
            }
        }
        param.result = listOf(item) + param.result as List<*>
    }

    // ==========================================
    // 接口请求方法集
    // ==========================================

    private fun sendTextViaRobot(content: String, targetId: String, targetType: String) {
        val sendSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_send_secret", "")
        val key = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_key", "")
        if (sendSecret.isEmpty()) return notifyMissSecret()

        val url = StringBuilder("https://api.qx0.cn/api/qxypt/text.php?")
            .append("send_secret=").append(URLEncoder.encode(sendSecret, "UTF-8"))
            .append("&target_id=").append(URLEncoder.encode(targetId, "UTF-8"))
            .append("&target_type=").append(URLEncoder.encode(targetType, "UTF-8"))
            .append("&content=").append(URLEncoder.encode(content, "UTF-8"))
            .apply { if (key.isNotEmpty()) append("&key=").append(URLEncoder.encode(key, "UTF-8")) }

        doHttpGet(url.toString(), "机器人代发失败")
    }

    private fun sendImageViaRobot(imageUrl: String, targetId: String, targetType: String) {
        val sendSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_send_secret", "")
        val key = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_key", "")
        if (sendSecret.isEmpty()) return notifyMissSecret()

        val url = StringBuilder("https://api.qx0.cn/api/qxypt/image.php?")
            .append("send_secret=").append(URLEncoder.encode(sendSecret, "UTF-8"))
            .append("&target_id=").append(URLEncoder.encode(targetId, "UTF-8"))
            .append("&target_type=").append(URLEncoder.encode(targetType, "UTF-8"))
            .append("&image_url=").append(URLEncoder.encode(imageUrl, "UTF-8"))
            .apply { if (key.isNotEmpty()) append("&key=").append(URLEncoder.encode(key, "UTF-8")) }

        SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "正在通过接口发送图片...") }
        doHttpGet(url.toString(), "机器人发送图片失败")
    }

    private fun recallViaRobot(messageId: String, targetId: String, isGroup: Boolean) {
        val sendSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_send_secret", "")
        val key = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_key", "")
        if (sendSecret.isEmpty()) return notifyMissSecret()

        val url = StringBuilder("https://api.qx0.cn/api/qxypt/recall.php?")
            .append("send_secret=").append(URLEncoder.encode(sendSecret, "UTF-8"))
            .append("&message_id=").append(URLEncoder.encode(messageId, "UTF-8"))

        if (isGroup) {
            url.append("&group_id=").append(URLEncoder.encode(targetId, "UTF-8"))
        } else {
            url.append("&openid=").append(URLEncoder.encode(targetId, "UTF-8"))
        }

        if (key.isNotEmpty()) url.append("&key=").append(URLEncoder.encode(key, "UTF-8"))

        SyncUtils.runOnUiThread { Toasts.info(HostInfo.getApplication(), "请求撤回中...") }
        doHttpGet(url.toString(), "机器人撤回请求失败")
    }

    private fun doHttpGet(url: String, errorMsg: String) {
        OkHttpClient().newCall(Request.Builder().url(url).get().build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Logger.e("RobotMessageSender", e)
                SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "$errorMsg: 网络异常") }
            }
            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: ""
                Logger.d("RobotResponse: $body")
                if (body.contains("\"code\":200") || body.contains("\"code\": 200")) {
                    // Success, silent
                } else {
                    SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "接口返回错误: $body") }
                }
            }
        })
    }

    private fun notifyMissSecret() = SyncUtils.runOnUiThread { Toasts.error(HostInfo.getApplication(), "请前往模块设置配置 Send Secret") }

    // ==========================================
    // UI: 对话框
    // ==========================================

    private fun showBindingDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val realId = try { Session.getCurrentPeerID() } catch (e: Exception) { "" }
        if (realId.isEmpty()) return Toasts.error(fixContext, "无法获取当前会话")

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("绑定机器人 OpenID")
            setMessage("当前真实 ID：$realId\n\n请在下方填入机器人返回的 32 位 OpenID：")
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

        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用此功能"
            isChecked = this@RobotMessageSender.isEnabled
        }
        val etSecret = EditText(fixContext).apply {
            hint = "Send Secret"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_send_secret", ""))
        }
        val etKey = EditText(fixContext).apply {
            hint = "Key (可选)"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_key", ""))
        }
        
        layout.addView(cbEnable)
        layout.addView(etSecret)
        layout.addView(etKey)

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("机器人代发配置")
            setView(layout)
            setPositiveButton("保存") { _, _ ->
                val isChecked = cbEnable.isChecked
                this@RobotMessageSender.isEnabled = isChecked
                ConfigManager.dPutBoolean(Constants.PrekClickableXXX + this@RobotMessageSender.path, isChecked)
                if (isChecked) this@RobotMessageSender.startLoad()

                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_send_secret", etSecret.text.toString().trim())
                ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_key", etKey.text.toString().trim())
                Toasts.success(fixContext, "保存成功，请重启 QQ 生效")
            }
            setNegativeButton("取消", null)
        }.show()
    }

    override fun alwaysRun(): Boolean = true
}