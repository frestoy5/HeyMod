package moe.ono.hooks.item.chat

import android.content.Context
import android.view.View
import android.widget.*
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.api.QQSendMsgListener
import moe.ono.hooks.base.util.Toasts
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.ContextUtils
import moe.ono.util.Logger
import moe.ono.util.Utils
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

@HookItem(
    path = "聊天与消息/图片自定义外显",
    description = "发送的图片自定义外显\n* 点击配置\n* 重启生效"
)
class ImageCustomPrompt : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add { _, msgElements ->
            if (!getItem(ImageCustomPrompt::class.java).isEnabled) return@add Unit
            if (ConfigManager.dGetString(SETTING_CONTENT, "").isEmpty()) return@add Unit

            for (element in msgElements) {
                element.picElement?.let { picElement ->
                    when (ConfigManager.dGetInt(SETTING_MODE, 0)) {
                        0 -> {
                            // 本地随机文本模式
                            val lines = ConfigManager.dGetString(SETTING_CONTENT, "")
                                .split("\n")
                                .filter { it.isNotBlank() }
                            if (lines.isNotEmpty()) {
                                picElement.summary = lines.random()
                            }
                        }
                        1 -> {
                            // 一言 API 模式
                            try {
                                val content = ConfigManager.dGetString(SETTING_CONTENT, "")
                                val path = ConfigManager.dGetString(SETTING_PATH, "")
                                val result = HitokotoCache.getOne(content, path)
                                if (!result.isNullOrEmpty()) {
                                    picElement.summary = result
                                }
                            } catch (e: Exception) {
                                Logger.e(e)
                                Toasts.error(ContextUtils.getCurrentActivity(), "一言接口发生错误")
                            }
                        }
                    }
                }
            }
            return@add Unit
        }
    }

    override fun onClick(context: Context?) {
        context ?: return
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("图片自定义外显")

        // 启用开关
        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用"
            isChecked = getItem(ImageCustomPrompt::class.java).isEnabled
        }

        // 模式选择下拉框
        val modeOptions = listOf("本地随机文本", "每日一言 API")
        val currentMode = ConfigManager.dGetInt(SETTING_MODE, 0)

        // 内容输入框
        val editContent = EditText(fixContext).apply {
            hint = modeOptions[currentMode]
            setText(ConfigManager.dGetString(SETTING_CONTENT, ""))
        }

        // JSON路径输入框
        val editPath = EditText(fixContext).apply {
            hint = "如果一言接口返回的是 JSON 在这里填路径 (如: 填 content 对应的是 {\"content\": \"内容\"} data.content 对应的是 {\"data\":{\"content\":\"内容\"}})"
            setText(ConfigManager.dGetString(SETTING_PATH, ""))
        }

        // 模式选择下拉框 (必须先定义 editContent)
        val autoCompleteTextView = AutoCompleteTextView(fixContext).apply {
            setAdapter(ArrayAdapter(fixContext, android.R.layout.simple_list_item_1, modeOptions))
            setText(modeOptions[currentMode], false)
            isFocusable = false
            isCursorVisible = false
            isLongClickable = false
            keyListener = null
            inputType = 0
            isTextSelectable = false
            setCompoundDrawablesWithIntrinsicBounds(0, 0, com.google.android.material.R.drawable.mtrl_dropdown_arrow, 0)
            compoundDrawablePadding = 16

            setOnClickListener {
                showDropDown()
            }

            setOnItemClickListener { _, _, position, _ ->
                ConfigManager.dPutInt(SETTING_MODE, position)
                editContent.hint = modeOptions[position]
            }
        }

        // 模式标签
        val labelMode = TextView(fixContext).apply {
            text = "选择外显内容获取模式"
            textSize = 15f
            setPadding(0, 24, 0, 8)
        }

        // 布局
        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            addView(cbEnable)
            addView(labelMode)
            addView(autoCompleteTextView)
            addView(editContent)
            addView(editPath)
        }

        builder.setView(root)
        builder.setPositiveButton("确定") { dialog, _ ->
            val content = editContent.text.toString()
            if (content.isEmpty()) {
                Toasts.error(builder.context, "内容或接口不能为空")
                return@setPositiveButton
            }
            // 使用 getItem 获取实例再设置
            getItem(ImageCustomPrompt::class.java).isEnabled = cbEnable.isChecked
            ConfigManager.dPutString(SETTING_CONTENT, content)
            ConfigManager.dPutString(SETTING_PATH, editPath.text.toString())
            Toasts.success(builder.context, "保存成功, 重启生效")
            dialog.dismiss()
        }
        builder.setNeutralButton("清空一言缓存") { dialog, _ ->
            HitokotoCache.clear()
            Toasts.success(builder.context, "缓存已清空")
            dialog.dismiss()
        }
        builder.setNegativeButton("取消", null)
        builder.show()
    }

    override fun alwaysRun(): Boolean = true

    companion object {
        private const val SETTING_MODE = "setting_cfg_value_image_custom_prompt_mode"
        private const val SETTING_CONTENT = "setting_cfg_value_image_custom_prompt_content"
        private const val SETTING_PATH = "setting_cfg_value_image_custom_prompt_path"
        private const val PREF_KEY = "image_custom_prompt_hitokoto_cache"
        private const val FETCH_COUNT = 10
        private const val LOW_WATER_MARK = 5
    }

    /**
     * 一言缓存管理
     */
    object HitokotoCache {
        private val lock = ReentrantLock()
        private val client = OkHttpClient()

        fun getOne(url: String, path: String): String? {
            return lock.withLock {
                val cache = loadCache().toMutableList()
                if (cache.size <= LOW_WATER_MARK) {
                    Thread {
                        fetchAndAppend(url, path)
                    }.start()
                }
                if (cache.isEmpty()) {
                    return fetchOnce(url, path)
                }
                val result = cache.removeAt(0)
                saveCache(cache)
                return result
            }
        }

        private fun fetchAndAppend(url: String, path: String) {
            lock.withLock {
                val cache = loadCache().toMutableList()
                repeat(FETCH_COUNT) {
                    fetchOnce(url, path)?.let { cache.add(it) }
                }
                saveCache(cache)
            }
        }

        private fun fetchOnce(url: String, path: String): String? {
            return try {
                val request = Request.Builder().url(url).get().build()
                val response = client.newCall(request).execute()
                val body = response.body?.string()
                if (body != null) {
                    if (path.isNotEmpty()) {
                        val json = JSONObject(body)
                        val result = Utils.deepGet(json, path, "")
                        return if (result is String) result else null
                    }
                    return body
                }
                null
            } catch (e: Exception) {
                Logger.e(e)
                null
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun loadCache(): List<String> {
            val data = ConfigManager.dGetString(PREF_KEY, "")
            if (data.isEmpty()) return emptyList()
            return data.split("\n").filter { it.isNotBlank() }
        }

        private fun saveCache(cache: List<String>) {
            ConfigManager.dPutString(PREF_KEY, cache.joinToString("\n"))
        }

        fun clear() {
            ConfigManager.dPutString(PREF_KEY, "")
        }
    }
}