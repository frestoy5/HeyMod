package moe.ono.hooks.item.developer

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.item.chat.BottomShortcutMenu
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.SyncUtils
import java.text.SimpleDateFormat
import java.util.*

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "开发者选项/时间戳工具",
    description = "年月日时分秒 -> 时间戳 互转工具\n* 点击打开工具"
)
class TimestampToolHelper : BaseClickableFunctionHookItem() {

    private val DATE_FORMAT = "yyyy-MM-dd HH:mm:ss"

    override fun entry(classLoader: ClassLoader) {
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(TimestampToolHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "时间戳工具"

            override fun clickHandle(context: Context) {
                showMainDialog(context)
            }
        })
    }

    override fun onClick(context: Context?) {
        context?.let { showMainDialog(it) }
    }

    override fun alwaysRun(): Boolean {
        return true
    }

    private fun showMainDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("时间戳转换工具")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用时间戳工具"
            isChecked = getItem(TimestampToolHelper::class.java).isEnabled
            setOnCheckedChangeListener { _, isChecked ->
                getItem(TimestampToolHelper::class.java).isEnabled = isChecked
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(Constants.PrekClickableXXX + getItem(TimestampToolHelper::class.java).path, isChecked)
                    .apply()
                Toasts.info(fixContext, if (isChecked) "时间戳工具已启用" else "时间戳工具已禁用")
            }
        }
        root.addView(cbEnable)

        val inputMarginTop = (12 * fixContext.resources.displayMetrics.density).toInt()

        val modeHint = TextView(fixContext).apply {
            text = "输入时间字符串 或 时间戳(秒)"
            textSize = 14f
            setPadding(0, inputMarginTop, 0, 8)
        }
        root.addView(modeHint)

        val tilInput = TextInputLayout(fixContext).apply {
            hint = "例如: 2026-07-29 14:30:00 或 1701234567"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val etInput = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            val sdf = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
            setText(sdf.format(Date()))
        }
        tilInput.addView(etInput)
        root.addView(tilInput)

        val formatHint = TextView(fixContext).apply {
            text = "支持格式: yyyy-MM-dd HH:mm:ss | 纯数字时间戳(秒)"
            textSize = 12f
            setPadding(0, 4, 0, 0)
            setTextColor(0xFF888888.toInt())
        }
        root.addView(formatHint)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("转换") { d, _ ->
            val input = etInput.text?.toString()?.trim().orEmpty()
            if (input.isEmpty()) {
                Toasts.error(fixContext, "请输入内容")
                return@setPositiveButton
            }
            d.dismiss()
            showResultDialog(fixContext, input)
        }
        builder.show()
    }

    private fun showResultDialog(context: Context, input: String) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("转换结果")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val (timestamp, dateString, isTimestamp) = convert(input)

        val resultText = TextView(fixContext).apply {
            textSize = 16f
            setTextIsSelectable(true)
            val sb = StringBuilder()
            if (isTimestamp) {
                sb.append("日期时间:\n")
                sb.append(dateString)
                sb.append("\n\n")
                sb.append("时间戳:\n")
                sb.append(timestamp)
                sb.append(" (秒)")
            } else {
                sb.append("时间戳:\n")
                sb.append(timestamp)
                sb.append(" (秒)\n\n")
                sb.append("日期时间:\n")
                sb.append(dateString)
            }
            text = sb.toString()
            setPadding(0, 0, 0, 16)
        }
        root.addView(resultText)

        val btnCopyTimestamp = MaterialButton(fixContext).apply {
            text = "复制时间戳"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (8 * resources.displayMetrics.density).toInt()
            }
            setOnClickListener {
                SyncUtils.runOnUiThread {
                    try {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("timestamp", timestamp.toString())
                        clipboard.setPrimaryClip(clip)
                        Toasts.success(fixContext, "已复制: $timestamp")
                    } catch (e: Exception) {
                        Toasts.error(fixContext, "复制失败: ${e.message}")
                    }
                }
            }
        }
        root.addView(btnCopyTimestamp)

        val btnCopyDate = MaterialButton(fixContext).apply {
            text = "复制日期时间"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (8 * resources.displayMetrics.density).toInt()
            }
            setOnClickListener {
                SyncUtils.runOnUiThread {
                    try {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("datetime", dateString)
                        clipboard.setPrimaryClip(clip)
                        Toasts.success(fixContext, "已复制: $dateString")
                    } catch (e: Exception) {
                        Toasts.error(fixContext, "复制失败: ${e.message}")
                    }
                }
            }
        }
        root.addView(btnCopyDate)

        val btnBack = MaterialButton(fixContext).apply {
            text = "返回"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (16 * resources.displayMetrics.density).toInt()
            }
            setOnClickListener {
                builder.create().dismiss()
                showMainDialog(context)
            }
        }
        root.addView(btnBack)

        builder.setView(root)
        builder.setPositiveButton("关闭") { d, _ -> d.dismiss() }
        builder.show()
    }

    private fun convert(input: String): Triple<Long, String, Boolean> {
        val sdf = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
        val trimmed = input.trim()

        return try {
            val timestamp = trimmed.toLong()
            val ts = if (timestamp > 9999999999L) timestamp / 1000 else timestamp
            val date = Date(ts * 1000)
            val dateStr = sdf.format(date)
            Triple(ts, dateStr, true)
        } catch (e: NumberFormatException) {
            try {
                val date = sdf.parse(trimmed)
                if (date != null) {
                    val ts = date.time / 1000
                    Triple(ts, trimmed, false)
                } else {
                    val now = Date()
                    val ts = now.time / 1000
                    Triple(ts, sdf.format(now), false)
                }
            } catch (e2: Exception) {
                val now = Date()
                val ts = now.time / 1000
                Triple(ts, sdf.format(now), false)
            }
        }
    }
}