package moe.ono.hooks.item.chat

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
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
        private const val CONFIG_KEY = "modify_pic_summary_config"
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
                            // 获取消息元素列表
                            val elements = getElementsFromParam(param) ?: return
                            if (cachedSummary.isEmpty()) return

                            var hasPic = false
                            elements.forEach { element ->
                                // 修改图片摘要
                                val picElement = FieldUtils.create(element)
                                    .fieldTypeName("com.tencent.qqnt.kernel.nativeinterface.PicElement")
                                    .firstValue<Any>(element)
                                picElement?.let {
                                    FieldUtils.create(it)
                                        .fieldType(String::class.java)
                                        .firstValueByName("summary")
                                        ?.set(it, cachedSummary)
                                    hasPic = true
                                }
                                
                                // 修改商城表情摘要
                                val marketFaceElement = FieldUtils.create(element)
                                    .fieldTypeName("com.tencent.qqnt.kernel.nativeinterface.MarketFaceElement")
                                    .firstValue<Any>(element)
                                marketFaceElement?.let {
                                    FieldUtils.create(it)
                                        .fieldType(String::class.java)
                                        .firstValueByName("faceName")
                                        ?.set(it, cachedSummary)
                                    hasPic = true
                                }
                            }

                            if (hasPic) {
                                fetchNextSummary()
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
     * 从 Hook 参数中获取消息元素列表
     */
    private fun getElementsFromParam(param: XC_MethodHook.MethodHookParam): ArrayList<Any>? {
        return try {
            // 尝试从参数中获取 MsgRecord
            val args = param.args
            for (arg in args) {
                if (arg != null && arg.javaClass.name.contains("MsgRecord")) {
                    val elements = FieldUtils.create(arg)
                        .fieldType(ArrayList::class.java)
                        .firstValueByName("elements")
                    return elements as? ArrayList<Any>
                }
            }
            null
        } catch (e: Exception) {
            Logger.e(e)
            null
        }
    }

    /**
     * 获取配置
     * 配置格式：
     * {
     *   "summaryOrUrl": "",  // 文本或URL
     *   "key": ""            // 如果从JSON中提取，指定key
     * }
     */
    private fun getConfig(): JSONObject {
        return try {
            JSONObject(ConfigManager.dGetString(Constants.PrekCfgXXX + CONFIG_KEY, "{}"))
        } catch (e: Exception) {
            JSONObject()
        }
    }

    private fun saveConfig(config: JSONObject) {
        ConfigManager.dPutString(Constants.PrekCfgXXX + CONFIG_KEY, config.toString())
    }

    private fun fetchNextSummary() {
        try {
            val config = getConfig()
            val summaryOrUrl = config.optString("summaryOrUrl", "")
            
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
                        val key = config.optString("key", "")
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

        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("修改图片外显配置")
            
            val currentSummary = config.optString("summaryOrUrl", "")
            val currentKey = config.optString("key", "")
            
            val message = buildString {
                append("当前配置：\n")
                append("摘要来源：${if (currentSummary.isEmpty()) "未设置" else currentSummary}\n")
                if (currentKey.isNotEmpty()) {
                    append("提取Key：$currentKey\n")
                }
                append("\n提示：\n")
                append("• 纯文本长度需小于30\n")
                append("• URL返回JSON时可指定key提取值\n")
                append("• 支持嵌套key，如：data.content")
            }
            setMessage(message)

            setPositiveButton("修改") { _, _ ->
                showEditDialog(fixContext, config)
            }
            
            setNegativeButton("清空") { _, _ ->
                saveConfig(JSONObject())
                cachedSummary = ""
                Toasts.success(fixContext, "已清空配置")
            }
            
            setNeutralButton("关闭", null)
            show()
        }
    }

    private fun showEditDialog(context: Context, config: JSONObject) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        
        MaterialAlertDialogBuilder(fixContext).apply {
            setTitle("编辑配置")

            val linearLayout = LinearLayout(fixContext).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(50, 20, 50, 20)
            }

            val summaryInput = EditText(fixContext).apply {
                hint = "摘要文本或URL"
                setText(config.optString("summaryOrUrl", ""))
            }
            linearLayout.addView(summaryInput)

            val keyInput = EditText(fixContext).apply {
                hint = "提取Key（可选，仅URL返回JSON时有效）"
                setText(config.optString("key", ""))
                setSingleLine()
            }
            linearLayout.addView(keyInput)

            setView(linearLayout)

            setPositiveButton("保存", null)
            setNegativeButton("取消", null)

            val alertDialog = create()
            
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
                    
                    val newConfig = JSONObject().apply {
                        put("summaryOrUrl", summary)
                        val key = keyInput.text.toString().trim()
                        if (key.isNotEmpty()) {
                            put("key", key)
                        }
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
}