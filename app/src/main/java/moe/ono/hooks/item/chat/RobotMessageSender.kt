// 路径: main/java/moe/ono/hooks/item/chat/RobotMessageSender.kt
package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.api.QQSendMsgListener
import moe.ono.hooks.base.util.Toasts
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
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
    description = "在快捷菜单中切换，使用第三方平台接口代发消息\n* 点击此选项开启并配置接口密钥"
)
class RobotMessageSender : BaseClickableFunctionHookItem() {
    companion object {
        var isRobotModeEnabled = false
    }

    override fun entry(classLoader: ClassLoader) {
        // 在快捷菜单中注册开关项
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(RobotMessageSender::class.java).isEnabled
            }

            override val menuName: String
                get() = if (isRobotModeEnabled) "关闭机器人代发" else "开启机器人代发"

            override fun clickHandle(context: Context) {
                isRobotModeEnabled = !isRobotModeEnabled
                Toasts.info(context, if (isRobotModeEnabled) "已切换至: 机器人代发模式" else "已切换至: 正常说话模式")
            }
        })

        // 监听并拦截消息发送
        QQSendMsgListener.listeners.add { param, elems ->
            // 如果功能没启用或者没处于机器人模式，不拦截
            if (!this.isEnabled || !isRobotModeEnabled) return@add

            // 仅对单条纯文本消息进行接管
            if (elems.size == 1 && elems[0].textElement != null) {
                val text = elems[0].textElement.content
                if (!text.isNullOrEmpty()) {
                    param.result = null // 拦截原生发送请求

                    val targetId = Session.getCurrentPeerID()
                    val chatType = Session.getCurrentChatType()
                    val targetType = if (chatType == 2) "group" else "c2c"

                    sendViaRobot(text, targetId, targetType)
                }
            }
        }
    }

    private fun sendViaRobot(content: String, targetId: String, targetType: String) {
        val sendSecret = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_send_secret", "")
        val key = ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_key", "")

        if (sendSecret.isEmpty()) {
            SyncUtils.runOnUiThread {
                Toasts.error(HostInfo.getApplication(), "请先配置机器人 Send Secret 密钥")
            }
            return
        }

        val urlBuilder = java.lang.StringBuilder("https://api.qx0.cn/api/qxypt/text.php?")
        urlBuilder.append("send_secret=").append(URLEncoder.encode(sendSecret, "UTF-8"))
        urlBuilder.append("&target_id=").append(URLEncoder.encode(targetId, "UTF-8"))
        urlBuilder.append("&target_type=").append(URLEncoder.encode(targetType, "UTF-8"))
        urlBuilder.append("&content=").append(URLEncoder.encode(content, "UTF-8"))

        if (key.isNotEmpty()) {
            urlBuilder.append("&key=").append(URLEncoder.encode(key, "UTF-8"))
        }

        val client = OkHttpClient()
        val request = Request.Builder().url(urlBuilder.toString()).get().build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Logger.e("RobotMessageSender", e)
                SyncUtils.runOnUiThread {
                    Toasts.error(HostInfo.getApplication(), "机器人代发失败: 网络错误")
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string()
                Logger.d("RobotMessageSender response: $body")
            }
        })
    }

    override fun onClick(context: Context?) {
        if (context == null) return
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("机器人代发配置")

        val layout = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // 添加核心的启用开关！
        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用此功能 (打勾后快捷菜单才会出现按钮)"
            isChecked = this@RobotMessageSender.isEnabled
        }
        layout.addView(cbEnable)

        val etSecret = EditText(fixContext).apply {
            hint = "Send Secret"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_send_secret", ""))
        }
        layout.addView(etSecret)

        val etKey = EditText(fixContext).apply {
            hint = "Key (可选)"
            setText(ConfigManager.dGetString(Constants.PrekCfgXXX + "robot_key", ""))
        }
        layout.addView(etKey)

        builder.setView(layout)
        builder.setPositiveButton("保存") { _, _ ->
            // 1. 保存开关状态并立刻应用
            val isChecked = cbEnable.isChecked
            this.isEnabled = isChecked
            ConfigManager.dPutBoolean(Constants.PrekClickableXXX + this.path, isChecked)
            if (isChecked) {
                this.startLoad() // 重新载入，使其注册到快捷菜单
            }

            // 2. 保存密钥
            ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_send_secret", etSecret.text.toString().trim())
            ConfigManager.dPutString(Constants.PrekCfgXXX + "robot_key", etKey.text.toString().trim())
            
            Toasts.success(fixContext, "保存成功，请重启 QQ 生效")
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }

    override fun alwaysRun(): Boolean {
        return true
    }
}