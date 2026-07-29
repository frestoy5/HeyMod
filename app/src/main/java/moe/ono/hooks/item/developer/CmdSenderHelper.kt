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
import moe.ono.hooks.protocol.sendPacket
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import org.json.JSONObject

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "开发者选项/CMD发包",
    description = "自定义发送CMD协议包\n* 点击打开工具"
)
class CmdSenderHelper : BaseClickableFunctionHookItem() {

    companion object {
        private const val TAG = "CmdSender"
    }

    override fun entry(classLoader: ClassLoader) {
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(CmdSenderHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "CMD发包"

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
        builder.setTitle("CMD发包")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用CMD发包"
            isChecked = getItem(CmdSenderHelper::class.java).isEnabled
            setOnCheckedChangeListener { _, isChecked ->
                getItem(CmdSenderHelper::class.java).isEnabled = isChecked
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(Constants.PrekClickableXXX + getItem(CmdSenderHelper::class.java).path, isChecked)
                    .apply()
                Toasts.info(fixContext, if (isChecked) "CMD发包已启用" else "CMD发包已禁用")
            }
        }
        root.addView(cbEnable)

        val inputMarginTop = (12 * fixContext.resources.displayMetrics.density).toInt()

        val tilCmd = TextInputLayout(fixContext).apply {
            hint = "CMD"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etCmd = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilCmd.addView(etCmd)
        root.addView(tilCmd)

        val tilJson = TextInputLayout(fixContext).apply {
            hint = "JSON数据"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etJson = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 6
        }
        tilJson.addView(etJson)
        root.addView(tilJson)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("发送") { d, _ ->
            val cmd = etCmd.text?.toString()?.trim().orEmpty()
            val json = etJson.text?.toString()?.trim().orEmpty()

            if (cmd.isEmpty()) {
                Toasts.error(fixContext, "请输入CMD")
                return@setPositiveButton
            }
            if (json.isEmpty()) {
                Toasts.error(fixContext, "请输入JSON")
                return@setPositiveButton
            }

            try {
                JSONObject(json)
            } catch (e: Exception) {
                Toasts.error(fixContext, "JSON格式错误: ${e.message}")
                return@setPositiveButton
            }

            d.dismiss()

            val loadingBuilder = MaterialAlertDialogBuilder(fixContext)
            loadingBuilder.setTitle("发送中")
            loadingBuilder.setMessage("正在发送中，请稍等...")
            loadingBuilder.setCancelable(false)
            val loadingDialog = loadingBuilder.show()

            Thread {
                try {
                    val response = sendPacketWithResponse(cmd, json)
                    SyncUtils.runOnUiThread {
                        loadingDialog.dismiss()
                        showResultDialog(fixContext, cmd, json, response, null)
                    }
                } catch (e: Exception) {
                    SyncUtils.runOnUiThread {
                        loadingDialog.dismiss()
                        showResultDialog(fixContext, cmd, json, null, e.message)
                    }
                    Logger.e(TAG, "发送失败: ${e.message}")
                }
            }.start()
        }
        builder.show()
    }

    private fun sendPacketWithResponse(cmd: String, json: String): String {
        return try {
            sendPacket(cmd, json)
            "发送成功，无响应数据"
        } catch (e: Exception) {
            throw e
        }
    }

    private fun formatJson(json: String): String {
        return try {
            val obj = JSONObject(json)
            obj.toString(2)
        } catch (e: Exception) {
            try {
                val arr = org.json.JSONArray(json)
                arr.toString(2)
            } catch (e2: Exception) {
                json
            }
        }
    }

    private fun showResultDialog(
        context: Context,
        cmd: String,
        json: String,
        response: String?,
        error: String?
    ) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("发送结果")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val tvCmd = TextView(fixContext).apply {
            text = "CMD: $cmd"
            textSize = 14f
            setTextColor(0xFF222222.toInt())
            setPadding(0, 0, 0, (8 * resources.displayMetrics.density).toInt())
        }
        root.addView(tvCmd)

        val statusText = if (error != null) "失败" else "成功"
        val statusColor = if (error != null) 0xFFFF0000.toInt() else 0xFF00AA00.toInt()
        val tvStatus = TextView(fixContext).apply {
            text = "状态: $statusText"
            textSize = 14f
            setTextColor(statusColor)
            setPadding(0, 0, 0, (8 * resources.displayMetrics.density).toInt())
        }
        root.addView(tvStatus)

        if (error != null) {
            val tvError = TextView(fixContext).apply {
                text = "错误: $error"
                textSize = 14f
                setTextColor(0xFFFF0000.toInt())
                setPadding(0, 0, 0, (8 * resources.displayMetrics.density).toInt())
            }
            root.addView(tvError)
        }

        val tvResponseLabel = TextView(fixContext).apply {
            text = "响应结果:"
            textSize = 14f
            setTextColor(0xFF888888.toInt())
            setPadding(0, (8 * resources.displayMetrics.density).toInt(), 0, (4 * resources.displayMetrics.density).toInt())
        }
        root.addView(tvResponseLabel)

        val responseText = if (response != null) {
            try {
                formatJson(response)
            } catch (e: Exception) {
                response
            }
        } else {
            "无响应数据"
        }

        val tvResponse = TextView(fixContext).apply {
            text = responseText
            textSize = 12f
            setTextColor(0xFF222222.toInt())
            setTextIsSelectable(true)
            val pad = (10 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(0xFFF5F5F5.toInt())
            maxLines = 20
        }
        root.addView(tvResponse)

        val btnCopy = MaterialButton(fixContext).apply {
            text = "复制结果"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (12 * resources.displayMetrics.density).toInt()
            }
            setOnClickListener {
                try {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    val copyText = buildString {
                        append("CMD: $cmd\n")
                        append("状态: ${if (error != null) "失败" else "成功"}\n")
                        if (error != null) append("错误: $error\n")
                        append("\n响应:\n${responseText}")
                    }
                    val clip = android.content.ClipData.newPlainText("cmd_result", copyText)
                    clipboard.setPrimaryClip(clip)
                    Toasts.success(fixContext, "已复制")
                } catch (e: Exception) {
                    Toasts.error(fixContext, "复制失败: ${e.message}")
                }
            }
        }
        root.addView(btnCopy)

        builder.setView(root)
        builder.setPositiveButton("关闭") { d, _ -> d.dismiss() }
        builder.setNegativeButton("再发一次") { d, _ ->
            d.dismiss()
            showMainDialog(context)
        }
        builder.show()
    }
}