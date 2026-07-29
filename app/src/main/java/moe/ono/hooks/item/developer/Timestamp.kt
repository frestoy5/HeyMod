package moe.ono.hooks.item.developer

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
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
        builder.setTitle("时间戳工具")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // 1. 启用开关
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
        val now = Calendar.getInstance()

        // 第一行：年 月 日
        val row1 = LinearLayout(fixContext).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }

        val tilYear = TextInputLayout(fixContext).apply {
            hint = "年"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * resources.displayMetrics.density).toInt()
            }
        }
        val etYear = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(now.get(Calendar.YEAR).toString())
            filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        }
        tilYear.addView(etYear)
        row1.addView(tilYear)

        val tilMonth = TextInputLayout(fixContext).apply {
            hint = "月"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * resources.displayMetrics.density).toInt()
            }
        }
        val etMonth = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText((now.get(Calendar.MONTH) + 1).toString())
            filters = arrayOf(android.text.InputFilter.LengthFilter(2))
        }
        tilMonth.addView(etMonth)
        row1.addView(tilMonth)

        val tilDay = TextInputLayout(fixContext).apply {
            hint = "日"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val etDay = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(now.get(Calendar.DAY_OF_MONTH).toString())
            filters = arrayOf(android.text.InputFilter.LengthFilter(2))
        }
        tilDay.addView(etDay)
        row1.addView(tilDay)

        root.addView(row1)

        // 第二行：时 分 秒
        val row2 = LinearLayout(fixContext).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (8 * resources.displayMetrics.density).toInt()
            }
        }

        val tilHour = TextInputLayout(fixContext).apply {
            hint = "时"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * resources.displayMetrics.density).toInt()
            }
        }
        val etHour = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(now.get(Calendar.HOUR_OF_DAY).toString())
            filters = arrayOf(android.text.InputFilter.LengthFilter(2))
        }
        tilHour.addView(etHour)
        row2.addView(tilHour)

        val tilMinute = TextInputLayout(fixContext).apply {
            hint = "分"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * resources.displayMetrics.density).toInt()
            }
        }
        val etMinute = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(now.get(Calendar.MINUTE).toString())
            filters = arrayOf(android.text.InputFilter.LengthFilter(2))
        }
        tilMinute.addView(etMinute)
        row2.addView(tilMinute)

        val tilSecond = TextInputLayout(fixContext).apply {
            hint = "秒"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val etSecond = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(now.get(Calendar.SECOND).toString())
            filters = arrayOf(android.text.InputFilter.LengthFilter(2))
        }
        tilSecond.addView(etSecond)
        row2.addView(tilSecond)

        root.addView(row2)

        // 第三行：时间戳输入（独立输入框，和群号一样）
        val tilTimestamp = TextInputLayout(fixContext).apply {
            hint = "时间戳 (秒)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etTimestamp = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "输入时间戳自动转换"
        }
        tilTimestamp.addView(etTimestamp)
        root.addView(tilTimestamp)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("转换") { d, _ ->
            val year = etYear.text?.toString()?.trim().orEmpty()
            val month = etMonth.text?.toString()?.trim().orEmpty()
            val day = etDay.text?.toString()?.trim().orEmpty()
            val hour = etHour.text?.toString()?.trim().orEmpty()
            val minute = etMinute.text?.toString()?.trim().orEmpty()
            val second = etSecond.text?.toString()?.trim().orEmpty()
            val timestampInput = etTimestamp.text?.toString()?.trim().orEmpty()

            // 优先处理时间戳输入
            if (timestampInput.isNotEmpty()) {
                try {
                    val ts = timestampInput.toLong()
                    val finalTs = if (ts > 9999999999L) ts / 1000 else ts
                    val date = Date(finalTs * 1000)
                    val sdf = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
                    showResultDialog(fixContext, finalTs, sdf.format(date))
                    d.dismiss()
                    return@setPositiveButton
                } catch (e: Exception) {
                    Toasts.error(fixContext, "时间戳格式错误")
                    return@setPositiveButton
                }
            }

            // 处理日期时间输入
            if (year.isEmpty() || month.isEmpty() || day.isEmpty() ||
                hour.isEmpty() || minute.isEmpty() || second.isEmpty()) {
                Toasts.error(fixContext, "请填写完整的日期时间")
                return@setPositiveButton
            }

            try {
                val dateStr = String.format("%04d-%02d-%02d %02d:%02d:%02d",
                    year.toInt(), month.toInt(), day.toInt(),
                    hour.toInt(), minute.toInt(), second.toInt())
                val sdf = SimpleDateFormat(DATE_FORMAT, Locale.getDefault())
                val date = sdf.parse(dateStr)
                if (date != null) {
                    val timestamp = date.time / 1000
                    showResultDialog(fixContext, timestamp, dateStr)
                } else {
                    Toasts.error(fixContext, "日期解析失败")
                }
            } catch (e: Exception) {
                Toasts.error(fixContext, "日期格式错误: ${e.message}")
            }
            d.dismiss()
        }
        builder.show()
    }

    private fun showResultDialog(context: Context, timestamp: Long, dateStr: String) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("转换结果")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val resultText = android.widget.TextView(fixContext).apply {
            textSize = 16f
            setTextIsSelectable(true)
            text = "时间戳: $timestamp (秒)\n\n日期时间: $dateStr"
            setPadding(0, 0, 0, 16)
        }
        root.addView(resultText)

        builder.setView(root)
        builder.setNegativeButton("返回") { d, _ ->
            d.dismiss()
            showMainDialog(context)
        }
        builder.setPositiveButton("关闭") { d, _ -> d.dismiss() }
        builder.show()
    }
}