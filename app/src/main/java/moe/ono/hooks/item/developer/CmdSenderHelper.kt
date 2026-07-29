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
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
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
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ConcurrentHashMap

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "开发者选项/CMD发包",
    description = "自定义发送CMD协议包并显示回包\n* 点击打开工具\n* 支持查看服务端真实响应"
)
class CmdSenderWithResponseHelper : BaseClickableFunctionHookItem() {

    companion object {
        private const val TAG = "CmdSenderWithResp"
        private var currentContext: Context? = null
        
        // 存储待匹配的请求
        private val pendingRequests = ConcurrentHashMap<String, PendingRequest>()
        
        // 响应回调接口
        interface ResponseCallback {
            fun onResponse(cmd: String, response: String)
            fun onError(cmd: String, error: String)
        }
        
        data class PendingRequest(
            val cmd: String,
            val timestamp: Long,
            val callback: ResponseCallback
        )
    }

    override fun entry(classLoader: ClassLoader) {
        // Hook 回包
        hookResponse(classLoader)
        
        // 注册快捷栏菜单
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(CmdSenderWithResponseHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "CMD发包"

            override fun clickHandle(context: Context) {
                currentContext = context
                showMainDialog(context)
            }
        })
    }

    override fun onClick(context: Context?) {
        context?.let { 
            currentContext = it
            showMainDialog(it) 
        }
    }

    override fun alwaysRun(): Boolean {
        return true
    }

    // ==================== Hook 回包 ====================
    private fun hookResponse(classLoader: ClassLoader) {
        try {
            // 尝试 Hook OidbSvc 回包 (不同QQ版本类名可能不同)
            val targetClasses = listOf(
                "com.tencent.mobileqq.pb.PBProtocol",
                "com.tencent.mobileqq.app.PBProtocol",
                "com.tencent.qqnt.kernel.nativeinterface.PBProtocol"
            )
            
            for (className in targetClasses) {
                try {
                    XposedHelpers.findAndHookMethod(
                        className,
                        classLoader,
                        "onResponse",
                        String::class.java,
                        ByteArray::class.java,
                        object : XC_MethodHook() {
                            override fun afterHookedMethod(param: MethodHookParam) {
                                try {
                                    val cmd = param.args[0] as? String ?: return
                                    val data = param.args[1] as? ByteArray ?: return
                                    
                                    // 尝试解析为 JSON
                                    val response = try {
                                        val jsonStr = String(data, Charsets.UTF_8)
                                        formatJson(jsonStr)
                                    } catch (e: Exception) {
                                        "二进制数据 (${data.size} bytes)"
                                    }
                                    
                                    // 查找匹配的请求
                                    val pending = pendingRequests.values.find { it.cmd == cmd }
                                    if (pending != null) {
                                        pending.callback.onResponse(cmd, response)
                                        pendingRequests.remove(cmd)
                                    } else {
                                        // 没匹配到请求也显示，方便调试
                                        Logger.d(TAG, "收到回包: $cmd")
                                    }
                                } catch (e: Exception) {
                                    Logger.e(TAG, "处理回包失败: ${e.message}")
                                }
                            }
                        }
                    )
                    Logger.d(TAG, "Hook 回包成功: $className")
                    break
                } catch (e: Exception) {
                    Logger.d(TAG, "Hook $className 失败: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Logger.e(TAG, "Hook 回包失败: ${e.message}")
        }
    }

    // ==================== 格式化 JSON ====================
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

    // ==================== 带回调的发送 ====================
    private fun sendPacketWithCallback(cmd: String, json: String, callback: ResponseCallback) {
        try {
            // 验证 JSON
            JSONObject(json)
            
            // 注册等待回包
            val requestId = "${cmd}_${System.currentTimeMillis()}"
            pendingRequests[requestId] = PendingRequest(cmd, System.currentTimeMillis(), callback)
            
            // 发送协议
            sendPacket(cmd, json)
            
            // 5秒超时清理
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                val pending = pendingRequests.remove(requestId)
                if (pending != null) {
                    callback.onError(cmd, "超时未收到回包 (5s)")
                }
            }, 5000)
            
        } catch (e: Exception) {
            callback.onError(cmd, "发送失败: ${e.message}")
        }
    }

    // ==================== UI ====================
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
            isChecked = getItem(CmdSenderWithResponseHelper::class.java).isEnabled
            setOnCheckedChangeListener { _, isChecked ->
                getItem(CmdSenderWithResponseHelper::class.java).isEnabled = isChecked
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(Constants.PrekClickableXXX + getItem(CmdSenderWithResponseHelper::class.java).path, isChecked)
                    .apply()
                Toasts.info(fixContext, if (isChecked) "CMD发包已启用" else "CMD发包已禁用")
            }
        }
        root.addView(cbEnable)

        val inputMarginTop = (12 * fixContext.resources.displayMetrics.density).toInt()

        val tilCmd = TextInputLayout(fixContext).apply {
            hint = "CMD数据"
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

            // 显示加载中
            val loadingBuilder = MaterialAlertDialogBuilder(fixContext)
            loadingBuilder.setTitle("发送中")
            loadingBuilder.setMessage("正在发送中，等待回包...")
            loadingBuilder.setCancelable(false)
            val loadingDialog = loadingBuilder.show()

            // 发送并等待回包
            sendPacketWithCallback(cmd, json, object : ResponseCallback {
                override fun onResponse(cmd: String, response: String) {
                    SyncUtils.runOnUiThread {
                        loadingDialog.dismiss()
                        showResultDialog(fixContext, cmd, json, response, null)
                    }
                }

                override fun onError(cmd: String, error: String) {
                    SyncUtils.runOnUiThread {
                        loadingDialog.dismiss()
                        showResultDialog(fixContext, cmd, json, null, error)
                    }
                }
            })
        }
        builder.show()
    }

    // ==================== 结果对话框 ====================
    private fun showResultDialog(
        context: Context,
        cmd: String,
        json: String,
        response: String?,
        error: String?
    ) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("执行结果")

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
            text = "回包数据:"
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
            "未收到回包"
        }

        val tvResponse = TextView(fixContext).apply {
            text = responseText
            textSize = 12f
            setTextColor(0xFF222222.toInt())
            setTextIsSelectable(true)
            val pad = (10 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(0xFFF5F5F5.toInt())
            maxLines = 25
        }
        root.addView(tvResponse)

        // 复制按钮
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
                        append("\n回包:\n${responseText}")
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