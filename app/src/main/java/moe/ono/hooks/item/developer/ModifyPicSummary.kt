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
import moe.ono.hooks.base.api.QQSendMsgListener
import moe.ono.hooks.base.util.Toasts
import moe.ono.reflex.FieldUtils

@HookItem(path = "移植功能/开发者/修改图片外显", description = "拦截发信流程修改图片与表情的外显文字（为纯文本长度需小于30）")
class ModifyPicSummary : BaseClickableFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add { _, elems ->
            if (!this.isEnabled) return@add
            val cachedSummary = ConfigManager.dGetString("qfun_ModifyPicSummary_text", "")
            if (cachedSummary.isEmpty()) return@add

            elems.forEach { element ->
                element.picElement?.let { pic ->
                    FieldUtils.setField(pic, "summary", cachedSummary)
                }
                element.marketFaceElement?.let { face ->
                    FieldUtils.setField(face, "faceName", cachedSummary)
                }
            }
        }
    }

    override fun onClick(context: Context?) {
        if (context == null) return
        val builder = MaterialAlertDialogBuilder(context)
        builder.setTitle("修改图片外显")
        
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 20, 50, 20)
        }

        val cbEnable = MaterialCheckBox(context).apply {
            text = "启用此功能"
            isChecked = this@ModifyPicSummary.isEnabled
        }
        layout.addView(cbEnable)

        val input = EditText(context).apply {
            hint = "输入外显文本(长度<=30)"
            setText(ConfigManager.dGetString("qfun_ModifyPicSummary_text", ""))
        }
        layout.addView(input)
        
        builder.setView(layout)
        builder.setPositiveButton("保存") { _, _ ->
            val isChecked = cbEnable.isChecked
            this.isEnabled = isChecked
            ConfigManager.dPutBoolean(Constants.PrekClickableXXX + this.path, isChecked)
            if (isChecked) this.startLoad()
            
            val text = input.text.toString().trim()
            ConfigManager.dPutString("qfun_ModifyPicSummary_text", text)
            Toasts.success(context, "设置成功: $text")
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }
}