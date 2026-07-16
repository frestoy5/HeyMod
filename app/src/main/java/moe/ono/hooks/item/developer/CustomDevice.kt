package moe.ono.hooks.item.developer

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/开发者/伪装设备在线状态", description = "点击设置机型，可用于设置在线状态机型（包含文字可能无效）")
class CustomDevice : BaseClickableFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.load("com.tencent.qmethod.pandoraex.monitor.DeviceInfoMonitor") ?: return
            val m = MethodUtils.create(cls).methodName("getModel").first()
            hookBefore(m) { param -> 
                param.result = ConfigManager.dGetString("qfun_customdevice_model", "iPhone 16 Pro Max")
            }
        } catch (e: Exception) {
            Logger.e("CustomDevice", e)
        }
    }

    override fun onClick(context: Context?) {
        if (context == null) return
        val builder = MaterialAlertDialogBuilder(context)
        builder.setTitle("伪装机型")

        val layout = LinearLayout(context)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(50, 20, 50, 20)

        val cbEnable = MaterialCheckBox(context).apply {
            text = "启用此功能"
            isChecked = this@CustomDevice.isEnabled
        }
        layout.addView(cbEnable)

        val input = EditText(context).apply {
            hint = "例如：iPhone 16 Pro Max"
            setText(ConfigManager.dGetString("qfun_customdevice_model", "iPhone 16 Pro Max"))
        }
        layout.addView(input)
        
        builder.setView(layout)
        builder.setPositiveButton("保存") { _, _ ->
            val isChecked = cbEnable.isChecked
            this.isEnabled = isChecked
            ConfigManager.dPutBoolean(Constants.PrekClickableXXX + this.path, isChecked)
            if (isChecked) this.startLoad()
            
            ConfigManager.dPutString("qfun_customdevice_model", input.text.toString().trim())
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }
}