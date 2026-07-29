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
import moe.ono.util.Session
import moe.ono.util.SyncUtils
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "开发者选项/ARK卡片发送器",
    description = "发送自定义ARK图文卡片\n* 点击打开工具\n* 预设文件放在 ONO/ark_presets.txt"
)
class ArkCardSenderHelper : BaseClickableFunctionHookItem() {

    companion object {
        private const val TAG = "ArkCardSender"
        private const val PRESET_DIR = "ONO"
        private const val PRESET_FILE = "ark_presets.txt"
        private const val LOG_FILE = "ark_sender.log"

        private val DEFAULT_PRESETS = listOf(
            "普通发送|100446242",
            "群作业|101846357",
            "群公告|1101236949",
            "游戏分享|1105198412"
        )
    }

    private val appList = mutableListOf<Array<String>>()
    private var currentAppId = 100446242
    private var currentAppName = "普通发送"

    override fun entry(classLoader: ClassLoader) {
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(ArkCardSenderHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "ARK卡片发送"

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

    // ==================== 日志 ====================
    private fun log(message: String) {
        try {
            val dir = File(getPresetDir())
            if (!dir.exists()) dir.mkdirs()
            val logFile = File(dir, LOG_FILE)
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            val logMsg = "[$timestamp] $message\n"
            logFile.appendText(logMsg)
            Logger.d(TAG, message)
        } catch (e: Exception) {
            Logger.e(TAG, "写入日志失败: ${e.message}")
        }
    }

    // ==================== 文件操作 ====================
    private fun getPresetDir(): String {
        return "/storage/emulated/0/Android/media/com.tencent.mobileqq/ONO"
    }

    private fun getPresetFilePath(): String {
        return File(getPresetDir(), PRESET_FILE).absolutePath
    }

    private fun ensureDirExists() {
        val dir = File(getPresetDir())
        if (!dir.exists()) {
            dir.mkdirs()
            log("创建目录: ${dir.absolutePath}")
        }
    }

    private fun loadPresets() {
        appList.clear()
        ensureDirExists()

        val file = File(getPresetFilePath())
        if (!file.exists()) {
            try {
                file.writeText(DEFAULT_PRESETS.joinToString("\n"))
                log("创建默认预设文件: ${file.absolutePath}")
            } catch (e: Exception) {
                log("创建预设文件失败: ${e.message}")
            }
        }

        try {
            val content = file.readText()
            if (content.isNotEmpty()) {
                val lines = content.split("\n")
                for (line in lines) {
                    if (line.contains("|")) {
                        val parts = line.split("|")
                        if (parts.size >= 2) {
                            appList.add(arrayOf(parts[0].trim(), parts[1].trim()))
                        }
                    }
                }
            }
            log("加载预设成功，共 ${appList.size} 条")
        } catch (e: Exception) {
            log("加载预设失败: ${e.message}")
        }

        if (appList.isEmpty()) {
            DEFAULT_PRESETS.forEach {
                val parts = it.split("|")
                appList.add(arrayOf(parts[0], parts[1]))
            }
            log("使用默认预设")
        }
    }

    private fun savePreset(name: String, id: String) {
        try {
            ensureDirExists()
            val file = File(getPresetFilePath())
            val line = "$name|$id\n"
            file.appendText(line)
            appList.add(arrayOf(name, id))
            log("添加预设: $name|$id")
        } catch (e: Exception) {
            log("保存预设失败: ${e.message}")
        }
    }

    // ==================== 发送逻辑 ====================
    @Throws(Exception::class)
    private fun sendPB(
        title: String,
        desc: String,
        show: String,
        jump: String,
        preview: String,
        appId: Int
    ) {
        val contact = Session.getContact()
        val chatType = contact?.chatType ?: 0
        val pbChatType = if (chatType == 2) 1 else 0
        val targetUin: Long

        if (chatType == 2) {
            val g = contact.peerUid
            if (g.isNullOrEmpty()) {
                Toasts.error(currentContext, "获取群号失败")
                return
            }
            targetUin = g.toLong()
        } else {
            val f = contact?.peerUid
            if (f.isNullOrEmpty()) {
                Toasts.error(currentContext, "获取好友号失败")
                return
            }
            targetUin = f.toLong()
        }

        val root = JSONObject().apply {
            put("1", 3522)
            put("2", 34)

            val obj4 = JSONObject()
            val obj4_1 = JSONObject()
            val obj4_1_5 = JSONObject()
            val obj4_1_12 = JSONObject()
            val obj4_2 = JSONObject()

            obj4_1.put("1", appId)
            obj4_1.put("2", 1)
            obj4_1.put("3", 0)
            obj4_1_5.put("1", pbChatType)
            obj4_1.put("5", obj4_1_5)
            obj4_1.put("11", targetUin)

            obj4_1_12.put("1", 1)
            obj4_1_12.put("10", title)
            obj4_1_12.put("11", desc)
            obj4_1_12.put("12", show)
            obj4_1_12.put("13", jump)
            obj4_1_12.put("14", preview)

            obj4_1.put("12", obj4_1_12)
            obj4_2.put("1", pbChatType)
            obj4_2.put("2", targetUin)
            obj4.put("1", obj4_1)
            obj4.put("2", obj4_2)
            put("4", obj4)
            put("6", "android 9.2.60")
        }

        log("发送ARK: appId=$appId, title=$title, chatType=$chatType, target=$targetUin")
        
        sendPacket("OidbSvc.0xdc2_34", root.toString())
        
        SyncUtils.runOnUiThread {
            Toasts.success(currentContext, "已发送 ($currentAppName)")
        }
    }

    private var currentContext: Context? = null

    // ==================== 主对话框 ====================
    private fun showMainDialog(context: Context) {
        currentContext = context
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        loadPresets()

        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("发送ARK图文卡片")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // 启用开关
        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用ARK卡片发送器"
            isChecked = getItem(ArkCardSenderHelper::class.java).isEnabled
            setOnCheckedChangeListener { _, isChecked ->
                getItem(ArkCardSenderHelper::class.java).isEnabled = isChecked
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(Constants.PrekClickableXXX + getItem(ArkCardSenderHelper::class.java).path, isChecked)
                    .apply()
                Toasts.info(fixContext, if (isChecked) "ARK卡片发送器已启用" else "ARK卡片发送器已禁用")
            }
        }
        root.addView(cbEnable)

        val inputMarginTop = (12 * fixContext.resources.displayMetrics.density).toInt()

        // 标题
        val tilTitle = TextInputLayout(fixContext).apply {
            hint = "标题"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etTitle = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilTitle.addView(etTitle)
        root.addView(tilTitle)

        // 简介
        val tilDesc = TextInputLayout(fixContext).apply {
            hint = "简介"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etDesc = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilDesc.addView(etDesc)
        root.addView(tilDesc)

        // 外显
        val tilShow = TextInputLayout(fixContext).apply {
            hint = "外显 (列表显示)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etShow = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilShow.addView(etShow)
        root.addView(tilShow)

        // 跳转链接
        val tilJump = TextInputLayout(fixContext).apply {
            hint = "跳转链接"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etJump = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilJump.addView(etJump)
        root.addView(tilJump)

        // 预览图链接
        val tilPreview = TextInputLayout(fixContext).apply {
            hint = "预览图链接"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etPreview = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilPreview.addView(etPreview)
        root.addView(tilPreview)

        // 预设选择标签
        val labelPreset = TextView(fixContext).apply {
            text = "选择 AppID 预设"
            textSize = 14f
            setPadding(0, inputMarginTop, 0, 8)
            setTextColor(0xFF888888.toInt())
        }
        root.addView(labelPreset)

        // 预设选择下拉框 (使用 TextView 模拟)
        val tvPreset = TextView(fixContext).apply {
            text = "当前应用: $currentAppName ($currentAppId)"
            textSize = 14f
            setTextColor(0xFF222222.toInt())
            setBackgroundResource(android.R.drawable.btn_dropdown)
            val pad = (12 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
            setOnClickListener {
                showPresetSelectionDialog(fixContext, tvPreset)
            }
        }
        root.addView(tvPreset)

        // 添加预设按钮
        val btnAddPreset = MaterialButton(fixContext).apply {
            text = "+ 添加新预设"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
            setOnClickListener {
                showAddPresetDialog(fixContext, tvPreset)
            }
        }
        root.addView(btnAddPreset)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("发送") { d, _ ->
            val title = etTitle.text?.toString()?.trim().orEmpty()
            val desc = etDesc.text?.toString()?.trim().orEmpty()
            val show = etShow.text?.toString()?.trim().orEmpty()
            val jump = etJump.text?.toString()?.trim().orEmpty()
            val preview = etPreview.text?.toString()?.trim().orEmpty()

            if (title.isEmpty() || desc.isEmpty()) {
                Toasts.error(fixContext, "标题和简介不能为空")
                return@setPositiveButton
            }

            Thread {
                try {
                    sendPB(title, desc, show, jump, preview, currentAppId)
                } catch (e: Exception) {
                    SyncUtils.runOnUiThread {
                        Toasts.error(fixContext, "发送失败: ${e.message}")
                    }
                    log("发送失败: ${e.message}")
                }
            }.start()
            d.dismiss()
        }
        builder.show()
    }

    // ==================== 预设选择对话框 ====================
    private fun showPresetSelectionDialog(context: Context, tvPreset: TextView) {
        val items = appList.map { "${it[0]} (${it[1]})" }.toTypedArray()

        MaterialAlertDialogBuilder(context)
            .setTitle("选择 AppID 预设")
            .setItems(items) { _, which ->
                val selected = appList[which]
                currentAppName = selected[0]
                currentAppId = selected[1].toInt()
                tvPreset.text = "当前应用: $currentAppName ($currentAppId)"
                log("切换预设: $currentAppName|$currentAppId")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ==================== 添加预设对话框 ====================
    private fun showAddPresetDialog(context: Context, tvPreset: TextView) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("添加新预设")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val tilName = TextInputLayout(fixContext).apply {
            hint = "应用名称"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val etName = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilName.addView(etName)
        root.addView(tilName)

        val tilId = TextInputLayout(fixContext).apply {
            hint = "AppID (纯数字)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (12 * resources.displayMetrics.density).toInt()
            }
        }
        val etId = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        tilId.addView(etId)
        root.addView(tilId)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("保存") { d, _ ->
            val name = etName.text?.toString()?.trim().orEmpty()
            val id = etId.text?.toString()?.trim().orEmpty()

            if (name.isEmpty() || id.isEmpty()) {
                Toasts.error(fixContext, "请完整填写信息")
                return@setPositiveButton
            }

            savePreset(name, id)
            tvPreset.text = "当前应用: $name ($id)"
            currentAppName = name
            currentAppId = id.toInt()
            Toasts.success(fixContext, "已添加: $name")
            d.dismiss()
        }
        builder.show()
    }
}