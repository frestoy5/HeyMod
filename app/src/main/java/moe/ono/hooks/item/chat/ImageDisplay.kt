package moe.ono.hooks.item.chat

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge.hookAllMethods
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.reflex.FieldUtils
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Logger
import moe.ono.util.NetworkUtils
import org.json.JSONArray
import org.json.JSONObject

@HookItem(
    path = "聊天与消息/修改图片外显",
    description = "修改图片消息的外显文字（摘要）\n" +
            "* 支持纯文本（长度需小于30）\n" +
            "* 支持从URL获取（返回Json格式时支持读取嵌套的key）\n" +
            "* 点击进行配置"
)
class ModifyPicSummary : BaseClickableFunctionHookItem() {

    companion object {
        private var cachedSummary: String = ""
        private var isHooked = false
    }

    override fun entry(classLoader: ClassLoader) {
        if (isHooked) return

        try {
            // Hook 消息发送
            hookAllMethods(
                Class.forName("com.tencent.qqnt.kernel.api.IMessageService"),
                "sendMsg",
                object : XC_MethodHook() {
                    @Throws(Throwable::class)
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            if (cachedSummary.isEmpty()) return

                            // 从参数中获取 MsgRecord
                            for (arg in param.args) {
                                if (arg is MsgRecord) {
                                    val elements = arg.elements
                                    if (elements != null && elements.isNotEmpty()) {
                                        var hasPic = false
                                        elements.forEach { element ->
                                            // 修改图片摘要
                                            element.picElement?.let {
                                                it.summary = cachedSummary
                                                hasPic = true
                                            }
                                            // 修改商城表情摘要
                                            element.marketFaceElement?.let {
                                                it.faceName = cachedSummary
                                                hasPic = true
                                            }
                                        }
                                        if (hasPic) {
                                            fetchNextSummary()
                                        }
                                    }
                                    break
                                }
                            }
                        } catch (e: Exception) {
                            Logger.e(e)
                        }
                    }
                }
            )
            isHooked = true
            fetchNextSummary()
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    override fun alwaysRun(): Boolean {
        return true
    }

    /**
     * 获取配置
     * [
     *   {
     *     "summary": "",  // 文本或URL
     *     "key": ""       // 如果从JSON中提取，指定key
     *   }
     * ]
     */
    private fun getConfig(): JSONArray {
        return try {
            JSONArray(ConfigManager.dGetString(Constants.PrekCfgXXX + "modify_pic_summary", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
    }

    private fun saveConfig(config: JSONArray) {
        ConfigManager.dPutString(Constants.PrekCfgXXX + "modify_pic_summary", config.toString())
    }

    private fun fetchNextSummary() {
        try {
            val config = getConfig()
            if (config.length() == 0) {
                cachedSummary = ""
                return
            }

            val item = config.getJSONObject(0)
            val summaryOrUrl = item.optString("summary", "")
            
            if (summaryOrUrl.isEmpty()) {
                cachedSummary = ""
                return
            }

            if (!summaryOrUrl.startsWith("http")) {
                cachedSummary = if (summaryOrUrl.length <= 30) summaryOrUrl else ""
                return
            }

            // 异步获取
            Thread {
                try {
                    val response = NetworkUtils.get(summaryOrUrl)
                    cachedSummary = if (response != null) {
                        val key = item.optString("key", "")
                        if (key.isNotEmpty()) {
                            try {
                                val json: Any = if (response.trim().startsWith("[")) {
                                    JSONArray(response)
                                } else {
                                    JSONObject(response)
                                }
                                val value = findValueByKey(json, key)
                                value?.toString() ?: ""
                            } catch (e: Exception) {
                                if (summaryOrUrl.length <= 30) summaryOrUrl else ""
                            }
                        } else {
                            if (response.length <= 30) response else ""
                        }
                    } else {
                        if (summaryOrUrl.length <= 30) summaryOrUrl else ""
                    }
                } catch (e: Exception) {
                    Logger.e(e)
                    cachedSummary = if (summaryOrUrl.length <= 30) summaryOrUrl else ""
                }
            }.start()
            
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /**
     * 在 JSON 中递归查找指定 key 的值
     */
    private fun findValueByKey(json: Any, key: String): Any? {
        return when (json) {
            is JSONObject -> {
                if (json.has(key)) return json.get(key)
                json.keys().asSequence().forEach { k ->
                    val value = json.get(k)
                    val result = findValueByKey(value, key)
                    if (result != null) return result
                }
                null
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val result = findValueByKey(json.get(i), key)
                    if (result != null) return result
                }
                null
            }
            else -> null
        }
    }

    override fun onClick(context: Context?) {
        if (context == null) return
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val config = getConfig()

        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("修改图片外显配置")

        if (config.length() > 0) {
            val item = config.getJSONObject(0)
            val summary = item.optString("summary", "未设置")
            val key = item.optString("key", "")
            
            val message = buildString {
                append("当前配置：\n")
                append("摘要来源：$summary\n")
                if (key.isNotEmpty()) {
                    append("提取Key：$key\n")
                }
                append("\n提示：\n")
                append("• 纯文本长度需小于30\n")
                append("• URL返回JSON时可指定key提取值\n")
                append("• 支持嵌套key，如：data.content")
            }
            builder.setMessage(message)

            builder.setPositiveButton("修改") { _, _ ->
                showEditDialog(fixContext, config)
            }
            
            builder.setNegativeButton("清空") { _, _ ->
                saveConfig(JSONArray())
                cachedSummary = ""
                Toasts.success(fixContext, "已清空配置")
            }
        } else {
            builder.setMessage("当前没有配置\n点击「添加」进行设置")
            builder.setPositiveButton("添加") { _, _ ->
                showEditDialog(fixContext, config)
            }
        }

        builder.setNeutralButton("关闭", null)
        builder.show()
    }

    private fun showEditDialog(context: Context, config: JSONArray) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        
        val builder1 = MaterialAlertDialogBuilder(fixContext)
        builder1.setTitle("编辑配置")

        val linearLayout = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 20, 50, 20)
        }

        val summaryInput = EditText(fixContext).apply {
            hint = "摘要文本或URL"
            if (config.length() > 0) {
                setText(config.getJSONObject(0).optString("summary", ""))
            }
        }
        linearLayout.addView(summaryInput)

        val keyInput = EditText(fixContext).apply {
            hint = "提取Key（可选，仅URL返回JSON时有效）"
            if (config.length() > 0) {
                setText(config.getJSONObject(0).optString("key", ""))
            }
            setSingleLine()
        }
        linearLayout.addView(keyInput)

        builder1.setView(linearLayout)

        builder1.setPositiveButton("保存", null)
        builder1.setNegativeButton("取消", null)

        val alertDialog = builder1.create()
        
        alertDialog.setOnShowListener {
            val positive = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positive.setOnClickListener {
                val summary = summaryInput.text.toString().trim()
                
                if (summary.isEmpty()) {
                    Toasts.error(context, "摘要不能为空")
                    return@setOnClickListener
                }
                
                // 如果是纯文本且长度超过30，提示
                if (!summary.startsWith("http") && summary.length > 30) {
                    Toasts.error(context, "纯文本长度不能超过30")
                    return@setOnClickListener
                }
                
                val newConfig = JSONArray().apply {
                    put(JSONObject().apply {
                        put("summary", summary)
                        val key = keyInput.text.toString().trim()
                        if (key.isNotEmpty()) {
                            put("key", key)
                        }
                    })
                }
                
                saveConfig(newConfig)
                fetchNextSummary()
                Toasts.success(context, "配置保存成功")
                alertDialog.dismiss()
            }

            val negative = alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            negative.setOnClickListener {
                alertDialog.dismiss()
            }
        }

        alertDialog.show()
    }
}