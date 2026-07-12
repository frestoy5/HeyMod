package moe.ono.hooks.item.qfun

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tencent.qqnt.kernel.nativeinterface.RecentContactInfo
import moe.ono.config.ConfigManager
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/群聊/屏蔽艾特全体", description = "屏蔽艾特全体和群待办，点击设置不屏蔽的群聊")
class AntiAtAll : BaseClickableFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val facadeCls = Initiator.load("com.tencent.qqnt.notification.NotificationFacade") ?: return
            val atAllMethod = MethodUtils.create(facadeCls)
                .returnType(Void.TYPE)
                .params(
                    Initiator.load("mqq.app.AppRuntime"),
                    Initiator.load("com.tencent.qqnt.kernel.nativeinterface.RecentContactInfo"),
                    Any::class.java,
                    Boolean::class.javaPrimitiveType
                ).first()

            hookBefore(atAllMethod) { param ->
                val info = param.args[1] as RecentContactInfo
                val peerUin = info.peerUin.toString()
                val allowList = ConfigManager.dGetString("qfun_antiatall_whitelist", "")
                
                // 1 = @All
                if (info.atType == 1 && !allowList.split(",").contains(peerUin)) {
                    param.result = null
                }
            }
        } catch (e: Exception) {
            Logger.e("AntiAtAll", e)
        }
    }

    override fun onClick(context: Context?) {
        if (context == null) return
        val builder = MaterialAlertDialogBuilder(context)
        builder.setTitle("白名单群聊 UIN")
        val input = EditText(context)
        input.hint = "多个群号请用英文逗号分隔"
        input.setText(ConfigManager.dGetString("qfun_antiatall_whitelist", ""))

        val layout = LinearLayout(context)
        layout.setPadding(50, 20, 50, 20)
        layout.addView(input)
        builder.setView(layout)

        builder.setPositiveButton("保存") { _, _ ->
            ConfigManager.dPutString("qfun_antiatall_whitelist", input.text.toString().trim())
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }
}