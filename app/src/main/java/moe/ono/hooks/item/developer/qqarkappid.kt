package moe.ono.hooks.item.developer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.appcompat.app.AppCompatDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.item.chat.BottomShortcutMenu
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import moe.ono.util.Utils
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
    private var dropdownText: TextView? = null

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

    // ==================== UI 工具 ====================
    private fun createBg(color: Int, radiusDp: Int, density: Float): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * density
            shape = GradientDrawable.RECTANGLE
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
        // 使用 Utils 获取聊天信息
        val chatType = Utils.getChatType()
        val pbChatType = chatType - 1
        val targetUin: Long

        if (chatType == 2) {
            val g = Utils.getCurrentGroupUin()
            if (g == null) {
                Toasts.error(Utils.getActivity(), "获取群号失败")
                return
            }
            targetUin = g.toLong()
        } else {
            val f = Utils.getCurrentFriendUin()
            if (f == null) {
                Toasts.error(Utils.getActivity(), "获取好友号失败")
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
        
        // 使用 moe.ono.hooks.protocol.sendPacket 发送
        moe.ono.hooks.protocol.sendPacket("OidbSvc.0xdc2_34", root.toString())
        
        val activity = Utils.getActivity()
        if (activity != null) {
            SyncUtils.runOnUiThread {
                Toasts.success(activity, "已发送 ($currentAppName)")
            }
        }
    }

    // ==================== 主对话框 ====================
    private fun showMainDialog(context: Context) {
        val activity = Utils.getActivity() ?: run {
            Toasts.error(context, "无法获取Activity")
            return
        }

        activity.runOnUiThread {
            loadPresets()
            showDialogInternal(activity)
        }
    }

    private fun showDialogInternal(activity: Activity) {
        if (appList.isEmpty()) loadPresets()

        val COLOR_PRIMARY = Color.parseColor("#6852A0")
        val COLOR_BG_INPUT = Color.parseColor("#EEE7F2")
        val COLOR_BG_DIALOG = Color.parseColor("#FFFFFF")
        val COLOR_TEXT_TITLE = Color.parseColor("#222222")
        val COLOR_TEXT_HINT = Color.parseColor("#9C94A8")
        val COLOR_DROPDOWN = Color.parseColor("#F5F5F7")

        val density = activity.resources.displayMetrics.density
        val padRoot = (24 * density).toInt()
        val padInputH = (16 * density).toInt()
        val padInputV = (12 * density).toInt()
        val marginV = (14 * density).toInt()

        val rootLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = createBg(COLOR_BG_DIALOG, 20, density)
            setPadding(padRoot, padRoot, padRoot, padRoot)
        }

        val tvTitle = TextView(activity).apply {
            text = "发送ARK图文卡片"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(COLOR_TEXT_TITLE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (20 * density).toInt()
            }
        }
        rootLayout.addView(tvTitle)

        val hints = arrayOf("标题", "简介", "外显(列表显示)", "跳转链接", "预览图链接")
        val inputs = arrayOfNulls<EditText>(hints.size)

        for (i in hints.indices) {
            val et = EditText(activity).apply {
                setHint(hints[i])
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setHintTextColor(COLOR_TEXT_HINT)
                setTextColor(Color.BLACK)
                background = createBg(COLOR_BG_INPUT, 12, density)
                setPadding(padInputH, padInputV, padInputH, padInputV)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = marginV
                }
            }
            inputs[i] = et
            rootLayout.addView(et)
        }

        dropdownText = TextView(activity).apply {
            updateDropdownText()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Color.BLACK)
            background = createBg(COLOR_DROPDOWN, 12, density)
            setPadding(padInputH, padInputV, padInputH, padInputV)
            setCompoundDrawablesWithIntrinsicBounds(0, 0, android.R.drawable.arrow_down_float, 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (24 * density).toInt()
            }
            setOnClickListener {
                showSelectionDialog(activity)
            }
        }
        rootLayout.addView(dropdownText)

        val btnLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dialog = AppCompatDialog(activity)

        val btnAdd = TextView(activity).apply {
            text = " + "
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(COLOR_PRIMARY)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = createBg(Color.parseColor("#F0EBFA"), 12, density)
            val size = (42 * density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size)
            setOnClickListener {
                showAddDialog(activity)
            }
        }
        btnLayout.addView(btnAdd)

        val rightBtns = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnCancel = TextView(activity).apply {
            text = "取消"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.parseColor("#757575"))
            setTypeface(null, Typeface.BOLD)
            val pad = (20 * density).toInt()
            val padV = (10 * density).toInt()
            setPadding(pad, padV, pad, padV)
            setOnClickListener { dialog.dismiss() }
        }

        val btnSend = TextView(activity).apply {
            text = "发送"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = createBg(COLOR_PRIMARY, 20, density)
            val padH = (30 * density).toInt()
            val padV = (10 * density).toInt()
            setPadding(padH, padV, padH, padV)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = (10 * density).toInt()
            }
            setOnClickListener {
                try {
                    sendPB(
                        inputs[0]?.text.toString(),
                        inputs[1]?.text.toString(),
                        inputs[2]?.text.toString(),
                        inputs[3]?.text.toString(),
                        inputs[4]?.text.toString(),
                        currentAppId
                    )
                    dialog.dismiss()
                } catch (e: Exception) {
                    val act = Utils.getActivity()
                    if (act != null) {
                        SyncUtils.runOnUiThread {
                            Toasts.error(act, "发送失败: ${e.message}")
                        }
                    }
                    log("发送失败: ${e.message}")
                }
            }
        }

        rightBtns.addView(btnCancel)
        rightBtns.addView(btnSend)
        btnLayout.addView(rightBtns)
        rootLayout.addView(btnLayout)

        val scrollView = ScrollView(activity).apply {
            isFillViewport = true
            addView(rootLayout)
        }

        dialog.setContentView(scrollView)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val dm = activity.resources.displayMetrics
            val lp = attributes
            lp.width = (dm.widthPixels * 0.9).toInt()
            lp.height = (dm.heightPixels * 0.7).toInt()
            lp.gravity = Gravity.CENTER
            attributes = lp
        }
        dialog.show()
        log("打开ARK发送对话框")
    }

    private fun updateDropdownText() {
        dropdownText?.text = "当前应用: $currentAppName ($currentAppId)"
    }

    private fun showSelectionDialog(activity: Activity) {
        val items = appList.map { "${it[0]} (${it[1]})" }.toTypedArray()

        MaterialAlertDialogBuilder(activity)
            .setTitle("选择应用 ID")
            .setItems(items) { _, which ->
                val selected = appList[which]
                currentAppName = selected[0]
                currentAppId = selected[1].toInt()
                updateDropdownText()
                log("切换预设: $currentAppName|$currentAppId")
            }
            .show()
    }

    private fun showAddDialog(activity: Activity) {
        val COLOR_PRIMARY = Color.parseColor("#6852A0")
        val COLOR_BG_INPUT = Color.parseColor("#EEE7F2")
        val COLOR_BG_DIALOG = Color.parseColor("#FFFFFF")
        val COLOR_TEXT_TITLE = Color.parseColor("#222222")
        val COLOR_TEXT_HINT = Color.parseColor("#9C94A8")

        val density = activity.resources.displayMetrics.density
        val padRoot = (24 * density).toInt()
        val padInput = (14 * density).toInt()
        val marginV = (16 * density).toInt()

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = createBg(COLOR_BG_DIALOG, 20, density)
            setPadding(padRoot, padRoot, padRoot, padRoot)
        }

        val tvTitle = TextView(activity).apply {
            text = "添加新应用"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(COLOR_TEXT_TITLE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (20 * density).toInt()
            }
        }
        root.addView(tvTitle)

        val etName = EditText(activity).apply {
            hint = "应用名称"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setHintTextColor(COLOR_TEXT_HINT)
            background = createBg(COLOR_BG_INPUT, 12, density)
            setPadding(padInput, padInput, padInput, padInput)
            setTextColor(Color.BLACK)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = marginV
            }
        }
        root.addView(etName)

        val etId = EditText(activity).apply {
            hint = "AppID (纯数字)"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setHintTextColor(COLOR_TEXT_HINT)
            background = createBg(COLOR_BG_INPUT, 12, density)
            setPadding(padInput, padInput, padInput, padInput)
            setTextColor(Color.BLACK)
            inputType = InputType.TYPE_CLASS_NUMBER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (24 * density).toInt()
            }
        }
        root.addView(etId)

        val btnLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.RIGHT
        }

        val dialog = AppCompatDialog(activity)

        val btnCancel = TextView(activity).apply {
            text = "取消"
            setTextColor(Color.parseColor("#757575"))
            setTypeface(null, Typeface.BOLD)
            setPadding(padInput, (10 * density).toInt(), padInput, (10 * density).toInt())
            setOnClickListener { dialog.dismiss() }
        }

        val btnSave = TextView(activity).apply {
            text = "保存"
            setTextColor(Color.WHITE)
            setTypeface(null, Typeface.BOLD)
            background = createBg(COLOR_PRIMARY, 16, density)
            setPadding((24 * density).toInt(), (10 * density).toInt(), (24 * density).toInt(), (10 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                leftMargin = (12 * density).toInt()
            }
            setOnClickListener {
                val name = etName.text.toString().trim()
                val idStr = etId.text.toString().trim()
                if (name.isEmpty() || idStr.isEmpty()) {
                    Toasts.error(activity, "请完整填写信息")
                    return@setOnClickListener
                }
                savePreset(name, idStr)
                Toasts.success(activity, "已添加: $name")
                log("添加预设: $name|$idStr")
                dialog.dismiss()
            }
        }

        btnLayout.addView(btnCancel)
        btnLayout.addView(btnSave)
        root.addView(btnLayout)

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val dm = activity.resources.displayMetrics
            val lp = attributes
            lp.width = (dm.widthPixels * 0.85).toInt()
            lp.gravity = Gravity.CENTER
            attributes = lp
        }
        dialog.show()
    }
}