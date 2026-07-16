package moe.ono.hooks.item.chat

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tencent.qqnt.kernel.nativeinterface.RecentContactInfo
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.dexkit.TargetManager
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.Ignore
import moe.ono.reflex.MethodUtils
import moe.ono.util.FunProtoData
import moe.ono.util.Initiator
import moe.ono.util.Logger
import java.net.URI

@HookItem(path = "移植功能/群聊/屏蔽艾特全体", description = "硬核版：屏蔽艾特全体和群待办，点击选择不屏蔽的群聊")
class AntiAtAll : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        try {
            val facadeCls = Initiator.load("com.tencent.qqnt.notification.NotificationFacade")
            if (facadeCls != null) {
                val atAllMethod = MethodUtils.create(facadeCls)
                    .returnType(Void.TYPE)
                    .params(
                        Initiator.load("mqq.app.AppRuntime"),
                        RecentContactInfo::class.java,
                        Ignore::class.java,
                        Boolean::class.javaPrimitiveType
                    ).first()

                hookBefore(atAllMethod) { param ->
                    val info = param.args[1] as RecentContactInfo
                    val peerUin = info.peerUin.toString()
                    val allowList = ConfigManager.dGetString("qfun_antiatall_whitelist", "").split(",")
                    
                    if (info.atType == 1 && !allowList.contains(peerUin)) {
                        param.result = null // 拦截原始调用
                    }
                }
            }

            // 【硬核】这里对接 DexKit 找到的混淆方法
            val troopToDoMethod = TargetManager.requireMethod(Constants.MethodCacheKey_qfun_troopToDo)
            if (troopToDoMethod != null) {
                hookBefore(troopToDoMethod) { param ->
                    try {
                        val byteList = param.args.last() as ArrayList<*>
                        val byteArray = ByteArray(byteList.size) { (byteList[it] as Byte) }
                        
                        val data = FunProtoData().apply { fromBytes(byteArray) }
                        val json = data.toJSON()
                        
                        val url = json.optJSONObject("3")?.optJSONObject("2")?.optJSONObject("7")?.optJSONObject("5")?.optString("1")
                        if (url != null) {
                            val uin = extractUIN(url)
                            val allowList = ConfigManager.dGetString("qfun_antiatall_whitelist", "").split(",")
                            if (!allowList.contains(uin)) {
                                param.result = null // 拦截群待办
                            }
                        }
                    } catch (e: Exception) {
                        Logger.w("AntiAtAll troopToDo parse error", e)
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("AntiAtAll", e)
        }
    }

    private fun extractUIN(url: String): String {
        val fixedUrl = if (!url.startsWith("http")) "http://example.com/$url" else url
        val uri = URI(fixedUrl)
        val query = uri.query ?: throw IllegalArgumentException("No query")

        val params = query.split("&").associate {
            val parts = it.split("=")
            if (parts.size == 2) parts[0] to parts[1] else "" to ""
        }
        return params["uin"] ?: throw IllegalArgumentException("No uin param")
    }

    override fun onClick(context: Context?) {
        if (context == null) return
        val builder = MaterialAlertDialogBuilder(context)
        builder.setTitle("屏蔽艾特全体")
        
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 20, 50, 20)
        }

        val cbEnable = MaterialCheckBox(context).apply {
            text = "启用此功能"
            isChecked = this@AntiAtAll.isEnabled
        }
        layout.addView(cbEnable)

        val input = EditText(context).apply {
            hint = "白名单群号，多个请用英文逗号分隔"
            setText(ConfigManager.dGetString("qfun_antiatall_whitelist", ""))
        }
        layout.addView(input)
        
        builder.setView(layout)
        builder.setPositiveButton("保存") { _, _ ->
            val isChecked = cbEnable.isChecked
            this.isEnabled = isChecked
            ConfigManager.dPutBoolean(Constants.PrekClickableXXX + this.path, isChecked)
            if (isChecked) this.startLoad()
            
            ConfigManager.dPutString("qfun_antiatall_whitelist", input.text.toString().trim())
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }
}