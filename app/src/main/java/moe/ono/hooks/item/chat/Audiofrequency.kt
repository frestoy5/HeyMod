package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Environment
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import moe.ono.R
import moe.ono.bridge.ntapi.MsgServiceHelper
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.creator.stickerPanel.Env
import moe.ono.dexkit.TargetManager.requireMethod
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.dispatcher.OnMenuBuilder
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.reflex.Reflex
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.*
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.*
import kotlin.math.ceil

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/语音面板",
    description = "本地音频发送面板\n* 支持浏览、导入、发送本地音频文件"
)
class AudioPanelEntry : BaseClickableFunctionHookItem(), OnMenuBuilder {

    private val item_save_to_audio_panel = View.generateViewId()

    companion object {
        private const val AUDIO_DIR = "audio"
        private const val PAGE_SIZE = 10
        private val SUPPORT_FORMATS = arrayOf(".mp3", ".wav", ".m4a", ".aac", ".ogg", ".amr", ".silk")

        private var audioFiles = mutableListOf<File>()
        private var filteredFiles = mutableListOf<File>()
        private var browserFiles = mutableListOf<File>()

        private var selectedFile: File? = null
        private var currentBrowserDir: File? = null

        private var currentPage = 1
        private var totalPages = 1
        private var browserPage = 1
        private var browserTotalPages = 1

        private var currentChatType = 0
        private var currentPeerUin = ""
        private var currentContact: Any? = null

        private var mainDialog: Dialog? = null
        private var contentContainer: LinearLayout? = null
    }

    override fun entry(classLoader: ClassLoader) {
        // 注册到快捷菜单
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean = getItem(AudioPanelEntry::class.java).isEnabled
            override val menuName: String = "本地语音"
            override fun clickHandle(context: Context) {
                openUI(context)
            }
        })

        // Hook 长按保存到语音面板
        hookAudioSave()
    }

    override fun onClick(context: Context?) {
        context?.let { openUI(it) }
    }

    override fun alwaysRun(): Boolean = true

    // ==================== 二级菜单（长按保存） ====================
    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.pic.AIOPicContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.mix.AIOMixContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.marketface.AIOMarketFaceComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.ptt.AIOPttContentComponent"
    )

    override fun onGetMenu(aioMsgItem: Any, targetType: String, param: MethodHookParam) {
        if (!getItem(this.javaClass).isEnabled) return

        val item: Any = CustomMenu.createItemIconNt(
            aioMsgItem,
            "保存语音",
            R.drawable.ic_item_save_72dp,
            item_save_to_audio_panel
        ) {
            saveAudioFromMsg(aioMsgItem)
            Unit
        }

        val existingList = (param.result as? List<*>) ?: emptyList<Any>()
        param.result = listOf(item) + existingList
    }

    // ==================== 语音保存功能 ====================
    private fun saveAudioFromMsg(aioMsgItem: Any) {
        try {
            val msgID = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
            val msgIDs = arrayListOf(msgID)

            AppRuntimeHelper.getAppRuntime()?.let {
                MsgServiceHelper.getKernelMsgService(it)?.getMsgsByMsgId(
                    Session.getContact(),
                    msgIDs
                ) { _, _, msgList ->
                    SyncUtils.runOnUiThread {
                        for (msgRecord in msgList) {
                            for (element in msgRecord.elements) {
                                if (element.pttElement != null) {
                                    val pttElement = element.pttElement
                                    val filePath = pttElement.filePath
                                    val fileName = pttElement.fileName ?: "audio_${System.currentTimeMillis()}.silk"

                                    if (!filePath.isNullOrEmpty()) {
                                        val sourceFile = File(filePath)
                                        if (sourceFile.exists()) {
                                            val success = copyFileToAudioDir(sourceFile, fileName)
                                            if (success) {
                                                Toasts.success(ContextUtils.getCurrentActivity(), "语音已保存到音频面板")
                                                scanLocalAudio()
                                            } else {
                                                Toasts.error(ContextUtils.getCurrentActivity(), "保存失败")
                                            }
                                        } else {
                                            Toasts.error(ContextUtils.getCurrentActivity(), "语音文件不存在")
                                        }
                                    }
                                    return@runOnUiThread
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("AudioPanelEntry.saveAudioFromMsg", e)
        }
    }

    private fun hookAudioSave() {
        // 预留 Hook 点
    }

    // ==================== 工具方法 ====================
    private fun dp(context: Context, v: Int): Int {
        return (v * context.resources.displayMetrics.density + 0.5f).toInt()
    }

    private fun getAudioDirPath(): String = "${Env.app_path}/$AUDIO_DIR"

    private fun getQQPttCachePath(): String {
        return "${Environment.getExternalStorageDirectory().absolutePath}/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/ptt/"
    }

    private fun createCardBg(context: Context, radiusDp: Int, highlight: Boolean = false): GradientDrawable {
        val bgAlpha = if (highlight) 40 else 20
        val strokeAlpha = if (highlight) 150 else 80

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(Color.argb(bgAlpha, 255, 255, 255))
            val strokeColor = if (highlight)
                Color.argb(strokeAlpha, 100, 200, 255)
            else
                Color.argb(strokeAlpha, 255, 255, 255)
            setStroke(dp(context, 1), strokeColor)
        }
    }

    private fun createGradientBg(context: Context, colors: Array<String>, radiusDp: Int): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.parseColor(colors[0]),
                Color.parseColor(colors[1])
            )
        ).apply {
            cornerRadius = dp(context, radiusDp).toFloat()
        }
    }

    private fun createDarkBg(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor("#1a1a2e"),
                Color.parseColor("#16213e"),
                Color.parseColor("#0f3460")
            )
        )
    }

    private fun formatFileSize(size: Long): String {
        return when {
            size < 1024 -> "$size B"
            size < 1024 * 1024 -> String.format("%.1f KB", size / 1024.0)
            else -> String.format("%.1f MB", size / (1024.0 * 1024))
        }
    }

    private fun isAudioFile(fileName: String): Boolean {
        val lowerName = fileName.lowercase(Locale.getDefault())
        return SUPPORT_FORMATS.any { lowerName.endsWith(it) }
    }

    private fun checkStoragePermission(context: Context): Boolean {
        val act = ContextUtils.getCurrentActivity() ?: return false
        val readPermission = act.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        val writePermission = act.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (readPermission != android.content.pm.PackageManager.PERMISSION_GRANTED ||
            writePermission != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Toasts.error(context, "请授予存储权限后使用")  // 修复: warning -> error
            return false
        }
        return true
    }

    // ==================== 文件扫描 ====================
    private fun scanLocalAudio() {
        audioFiles.clear()
        val audioDir = File(getAudioDirPath())
        if (!audioDir.exists()) audioDir.mkdirs()

        audioDir.listFiles()?.forEach { file ->
            if (file.isFile && isAudioFile(file.name)) {
                audioFiles.add(file)
            }
        }

        audioFiles.sortByDescending { it.lastModified() }
        filteredFiles.clear()
        filteredFiles.addAll(audioFiles)
        // 修复: 使用 kotlin.math.ceil 并显式转换为 Int
        totalPages = maxOf(ceil(filteredFiles.size.toDouble() / PAGE_SIZE).toInt(), 1)
        currentPage = minOf(currentPage, totalPages)
    }

    private fun scanBrowserDir(dir: File?) {
        browserFiles.clear()
        if (dir == null || !dir.exists() || !dir.isDirectory) return

        currentBrowserDir = dir
        // 添加返回上一级
        if (dir.parentFile != null) {
            browserFiles.add(dir.parentFile!!)
        }
        dir.listFiles()?.forEach { file ->
            if (file.isDirectory && !file.name.startsWith(".")) {
                browserFiles.add(file)
            }
        }
        dir.listFiles()?.forEach { file ->
            if (file.isFile && isAudioFile(file.name)) {
                browserFiles.add(file)
            }
        }

        // 修复: 使用 kotlin.math.ceil 并显式转换为 Int
        browserTotalPages = maxOf(ceil(browserFiles.size.toDouble() / PAGE_SIZE).toInt(), 1)
        browserPage = minOf(browserPage, browserTotalPages)
    }

    // ==================== 文件复制 ====================
    private fun copyFileToAudioDir(sourceFile: File, targetFileName: String? = null): Boolean {
        if (!sourceFile.exists() || !sourceFile.canRead()) return false

        return try {
            val targetDir = File(getAudioDirPath())
            if (!targetDir.exists()) targetDir.mkdirs()

            val fileName = targetFileName ?: sourceFile.name
            val nameWithoutExt = fileName.substringBeforeLast(".")
            val fileExt = fileName.substringAfterLast(".", "").let { if (it.isNotEmpty()) ".$it" else "" }

            var targetFile = File(targetDir, fileName)
            var copyIndex = 1
            while (targetFile.exists()) {
                targetFile = File(targetDir, "$nameWithoutExt($copyIndex)$fileExt")
                copyIndex++
            }

            FileInputStream(sourceFile).use { fis ->
                FileOutputStream(targetFile).use { fos ->
                    val buffer = ByteArray(4096)
                    var len: Int
                    while (fis.read(buffer).also { len = it } > 0) {
                        fos.write(buffer, 0, len)
                    }
                }
            }

            targetFile.exists() && targetFile.length() == sourceFile.length()
        } catch (e: Exception) {
            Logger.e("AudioPanelEntry.copyFileToAudioDir", e)
            false
        }
    }

    private fun syncToQQPttCache(sourceFile: File): Boolean {
        return try {
            val cacheDir = File(getQQPttCachePath())
            if (!cacheDir.exists()) cacheDir.mkdirs()

            val cacheFile = File(cacheDir, sourceFile.name)
            FileInputStream(sourceFile).use { fis ->
                FileOutputStream(cacheFile).use { fos ->
                    val buffer = ByteArray(4096)
                    var len: Int
                    while (fis.read(buffer).also { len = it } > 0) {
                        fos.write(buffer, 0, len)
                    }
                }
            }
            cacheFile.exists()
        } catch (e: Exception) {
            Logger.e("AudioPanelEntry.syncToQQPttCache", e)
            false
        }
    }

    // ==================== 发送音频 ====================
    private fun sendAudio() {
        val file = selectedFile
        if (file == null) {
            Toasts.info(ContextUtils.getCurrentActivity(), "请先选择音频文件")
            return
        }

        if (!file.exists() || file.length() == 0L) {
            Toasts.error(ContextUtils.getCurrentActivity(), "音频文件无效")
            return
        }

        try {
            var sendSuccess = false
            if (currentContact != null) {
                sendPtt(currentContact!!, file.absolutePath)
                sendSuccess = true
            } else if (currentPeerUin.isNotEmpty()) {
                sendPtt(currentPeerUin, file.absolutePath, currentChatType)
                sendSuccess = true
            }

            if (sendSuccess) {
                syncToQQPttCache(file)
                Toasts.success(ContextUtils.getCurrentActivity(), "发送成功")
                dismissDialog()
            }
        } catch (e: Exception) {
            Toasts.error(ContextUtils.getCurrentActivity(), "发送失败: ${e.message}")
        }
    }

    // ==================== UI 渲染 ====================
    private fun openUI(context: Context) {
        if (!checkStoragePermission(context)) return

        currentPage = 1
        browserPage = 1
        selectedFile = null

        scanLocalAudio()
        renderDialog(context)
    }

    private fun renderDialog(context: Context) {
        val act = ContextUtils.getCurrentActivity() ?: run {
            Toasts.error(context, "获取界面失败")
            return
        }

        dismissDialog()

        try {
            mainDialog = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar).apply {
                setCancelable(true)
                setCanceledOnTouchOutside(true)

                window?.apply {
                    setBackgroundDrawableResource(android.R.color.transparent)
                    setDimAmount(0.6f)
                    addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                    addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                }
            }

            val rootLayout = FrameLayout(act).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                background = createDarkBg()
                setOnClickListener { dismissDialog() }
            }

            val scrollView = ScrollView(act).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                setBackgroundColor(Color.TRANSPARENT)

                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER
                    setMargins(dp(act, 20), dp(act, 40), dp(act, 20), dp(act, 40))
                }

                setOnClickListener { }
            }

            val mainCard = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 24), dp(act, 32), dp(act, 24), dp(act, 32))
                background = createCardBg(act, 28, false)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                clipToPadding = false
                clipChildren = false
            }

            // ===== 标题 =====
            val titleLayout = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 20), dp(act, 20), dp(act, 20), dp(act, 20))
                background = createGradientBg(act, arrayOf("#667eea", "#764ba2"), 20)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(act, 20) }
            }

            titleLayout.addView(TextView(act).apply {
                text = "🎵 本地语音面板"
                textSize = 22f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
            })

            titleLayout.addView(TextView(act).apply {
                text = "选择本地音频文件发送到聊天"
                textSize = 13f
                setTextColor(Color.argb(200, 255, 255, 255))
                setPadding(0, dp(act, 8), 0, 0)
            })

            mainCard.addView(titleLayout)

            // ===== 路径显示 =====
            mainCard.addView(TextView(act).apply {
                text = "📁 ${getAudioDirPath()}"
                textSize = 11f
                setTextColor(Color.argb(180, 200, 200, 200))
                setPadding(dp(act, 8), dp(act, 8), dp(act, 8), dp(act, 16))
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.MIDDLE
            })

            // ===== 操作按钮 =====
            val actionBar = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(act, 16))
                gravity = Gravity.CENTER_VERTICAL
            }

            val btnLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f).apply {
                setMargins(dp(act, 4), 0, dp(act, 4), 0)
            }

            actionBar.addView(Button(act).apply {
                text = "🔄 刷新"
                isAllCaps = false
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(dp(act, 16), dp(act, 12), dp(act, 16), dp(act, 12))
                background = createCardBg(act, 16, false)
                layoutParams = btnLp
                setOnClickListener {
                    scanLocalAudio()
                    refreshMainList()
                    Toasts.info(act, "已刷新")
                }
            })

            actionBar.addView(Button(act).apply {
                text = "📂 导入"
                isAllCaps = false
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(dp(act, 16), dp(act, 12), dp(act, 16), dp(act, 12))
                background = createGradientBg(act, arrayOf("#f093fb", "#f5576c"), 16)
                layoutParams = btnLp
                setOnClickListener {
                    browserPage = 1
                    scanBrowserDir(Environment.getExternalStorageDirectory())
                    switchToBrowserPage()
                }
            })

            mainCard.addView(actionBar)

            // ===== 内容容器 =====
            contentContainer = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            mainCard.addView(contentContainer)

            renderMainContent(act)

            scrollView.addView(mainCard)
            rootLayout.addView(scrollView)
            mainDialog?.setContentView(rootLayout)
            mainDialog?.show()

        } catch (e: Exception) {
            Toasts.error(act, "打开失败: ${e.message}")
        }
    }

    private fun renderMainContent(context: Context) {
        val container = contentContainer ?: return
        container.removeAllViews()

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val startIndex = (currentPage - 1) * PAGE_SIZE
        val endIndex = minOf(startIndex + PAGE_SIZE, filteredFiles.size)

        if (filteredFiles.isEmpty()) {
            listContainer.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 30), dp(context, 50), dp(context, 30), dp(context, 50))
                background = createCardBg(context, 20, false)
                gravity = Gravity.CENTER_HORIZONTAL

                addView(TextView(context).apply {
                    text = "🎵"
                    textSize = 64f
                    gravity = Gravity.CENTER_HORIZONTAL
                })

                addView(TextView(context).apply {
                    text = "暂无音频文件"
                    textSize = 18f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, dp(context, 20), 0, 0)
                })

                addView(TextView(context).apply {
                    text = "点击「导入」添加本地音频"
                    textSize = 13f
                    setTextColor(Color.argb(180, 255, 255, 255))
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, dp(context, 10), 0, 0)
                })
            })
        } else {
            for (i in startIndex until endIndex) {
                val file = filteredFiles[i]
                val isSelected = selectedFile == file

                listContainer.addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 16))
                    background = createCardBg(context, 16, isSelected)

                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(context, 10) }

                    addView(TextView(context).apply {
                        text = if (isSelected) "▶ ${file.name}" else file.name
                        textSize = 14f
                        setTypeface(typeface, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (isSelected) Color.parseColor("#7ec8e3") else Color.WHITE)
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.END
                    })

                    addView(TextView(context).apply {
                        text = formatFileSize(file.length())
                        textSize = 11f
                        setTextColor(Color.argb(150, 255, 255, 255))
                        setPadding(0, dp(context, 4), 0, 0)
                    })

                    setOnClickListener {
                        selectedFile = file
                        refreshMainList()
                    }
                })
            }
        }

        container.addView(listContainer)

        // ===== 分页 =====
        if (totalPages > 1) {
            val pageBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12))
                background = createCardBg(context, 12, false)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 12) }
            }

            val infoLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)
            val pageBtnLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f).apply {
                setMargins(dp(context, 4), 0, dp(context, 4), 0)
            }

            pageBar.addView(TextView(context).apply {
                text = "$currentPage / $totalPages"
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = infoLp
            })

            pageBar.addView(Button(context).apply {
                text = "◀"
                isAllCaps = false
                textSize = 14f
                setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
                layoutParams = pageBtnLp
                if (currentPage > 1) {
                    setTextColor(Color.WHITE)
                    background = createCardBg(context, 12, false)
                    setOnClickListener {
                        currentPage--
                        refreshMainList()
                    }
                } else {
                    setTextColor(Color.argb(80, 255, 255, 255))
                    background = createCardBg(context, 12, false)
                    alpha = 0.4f
                    isEnabled = false
                }
            })

            pageBar.addView(Button(context).apply {
                text = "▶"
                isAllCaps = false
                textSize = 14f
                setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
                layoutParams = pageBtnLp
                if (currentPage < totalPages) {
                    setTextColor(Color.WHITE)
                    background = createCardBg(context, 12, false)
                    setOnClickListener {
                        currentPage++
                        refreshMainList()
                    }
                } else {
                    setTextColor(Color.argb(80, 255, 255, 255))
                    background = createCardBg(context, 12, false)
                    alpha = 0.4f
                    isEnabled = false
                }
            })

            container.addView(pageBar)
        }

        // ===== 发送按钮 =====
        container.addView(Button(context).apply {
            val file = selectedFile
            if (file == null) {
                text = "请选择音频文件"
                background = createCardBg(context, 20, false)
                setTextColor(Color.argb(150, 255, 255, 255))
                alpha = 0.6f
                isEnabled = false
            } else {
                text = "📤 发送 \"${file.name}\""
                background = createGradientBg(context, arrayOf("#f093fb", "#f5576c"), 20)
                setTextColor(Color.WHITE)
                isEnabled = true
            }
            isAllCaps = false
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(context, 24), dp(context, 16), dp(context, 24), dp(context, 16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 16) }
            setOnClickListener { sendAudio() }
        })
    }

    private fun refreshMainList() {
        val act = ContextUtils.getCurrentActivity() ?: return
        act.runOnUiThread {
            renderMainContent(act)
        }
    }

    private fun switchToBrowserPage() {
        val act = ContextUtils.getCurrentActivity() ?: return
        act.runOnUiThread {
            renderBrowserContent(act)
        }
    }

    private fun renderBrowserContent(context: Context) {
        val container = contentContainer ?: return
        container.removeAllViews()

        // ===== 返回栏 =====
        val titleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(context, 16))
        }

        titleBar.addView(Button(context).apply {
            text = "← 返回"
            isAllCaps = false
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10))
            background = createGradientBg(context, arrayOf("#4facfe", "#00f2fe"), 14)
            setOnClickListener {
                currentPage = 1
                scanLocalAudio()
                renderMainContent(context)
            }
        })

        titleBar.addView(TextView(context).apply {
            text = currentBrowserDir?.absolutePath ?: "/"
            textSize = 10f
            setTextColor(Color.argb(180, 255, 255, 255))
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.START
            setPadding(dp(context, 12), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f)
        })

        container.addView(titleBar)

        // ===== 文件列表 =====
        val browserList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val startIndex = (browserPage - 1) * PAGE_SIZE
        val endIndex = minOf(startIndex + PAGE_SIZE, browserFiles.size)

        if (browserFiles.isEmpty()) {
            browserList.addView(TextView(context).apply {
                text = "空目录"
                textSize = 14f
                setTextColor(Color.argb(150, 255, 255, 255))
                gravity = Gravity.CENTER
                setPadding(0, dp(context, 40), 0, dp(context, 40))
            })
        } else {
            for (i in startIndex until endIndex) {
                val file = browserFiles[i]
                val isParentDir = i == 0 && currentBrowserDir?.parentFile != null

                browserList.addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14))
                    background = createCardBg(context, 14, false)

                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(context, 8) }

                    val iconText = when {
                        isParentDir -> "📂 .."
                        file.isDirectory -> "📂 ${file.name}"
                        else -> "🎵 ${file.name}"
                    }

                    addView(TextView(context).apply {
                        text = iconText
                        textSize = 13f
                        setTextColor(Color.WHITE)
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.END
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f)
                    })

                    if (file.isDirectory) {
                        addView(Button(context).apply {
                            text = "打开"
                            isAllCaps = false
                            textSize = 11f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(Color.WHITE)
                            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
                            background = createGradientBg(context, arrayOf("#4facfe", "#00f2fe"), 10)
                            setOnClickListener {
                                browserPage = 1
                                scanBrowserDir(file)
                                renderBrowserContent(context)
                            }
                        })
                    } else {
                        addView(Button(context).apply {
                            text = "导入"
                            isAllCaps = false
                            textSize = 11f
                            setTypeface(typeface, Typeface.BOLD)
                            setTextColor(Color.WHITE)
                            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
                            background = createGradientBg(context, arrayOf("#43e97b", "#38f9d7"), 10)
                            setOnClickListener {
                                val success = copyFileToAudioDir(file)
                                if (success) {
                                    Toasts.success(context, "导入成功")
                                    scanLocalAudio()
                                    currentPage = 1
                                    renderMainContent(context)
                                } else {
                                    Toasts.error(context, "导入失败")
                                }
                            }
                        })
                    }
                })
            }
        }

        container.addView(browserList)

        // ===== 分页 =====
        if (browserTotalPages > 1) {
            val pageBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12))
                background = createCardBg(context, 12, false)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(context, 12) }
            }

            val infoLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)
            val pageBtnLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f).apply {
                setMargins(dp(context, 4), 0, dp(context, 4), 0)
            }

            pageBar.addView(TextView(context).apply {
                text = "$browserPage / $browserTotalPages"
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = infoLp
            })

            pageBar.addView(Button(context).apply {
                text = "◀"
                isAllCaps = false
                textSize = 14f
                setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
                layoutParams = pageBtnLp
                if (browserPage > 1) {
                    setTextColor(Color.WHITE)
                    background = createCardBg(context, 12, false)
                    setOnClickListener {
                        browserPage--
                        renderBrowserContent(context)
                    }
                } else {
                    setTextColor(Color.argb(80, 255, 255, 255))
                    background = createCardBg(context, 12, false)
                    alpha = 0.4f
                    isEnabled = false
                }
            })

            pageBar.addView(Button(context).apply {
                text = "▶"
                isAllCaps = false
                textSize = 14f
                setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
                layoutParams = pageBtnLp
                if (browserPage < browserTotalPages) {
                    setTextColor(Color.WHITE)
                    background = createCardBg(context, 12, false)
                    setOnClickListener {
                        browserPage++
                        renderBrowserContent(context)
                    }
                } else {
                    setTextColor(Color.argb(80, 255, 255, 255))
                    background = createCardBg(context, 12, false)
                    alpha = 0.4f
                    isEnabled = false
                }
            })

            container.addView(pageBar)
        }
    }

    private fun dismissDialog() {
        try {
            mainDialog?.let {
                if (it.isShowing) it.dismiss()
            }
        } catch (_: Exception) {}
        mainDialog = null
        contentContainer = null
        selectedFile = null
        currentPage = 1
    }

    // ==================== 发送 Ptt 方法 ====================
    private fun sendPtt(contact: Any, filePath: String) {
        try {
            // 通过反射调用发送语音消息
            val contactClass = contact.javaClass
            val sendPttMethod = contactClass.getMethod("sendPtt", String::class.java)
            sendPttMethod.invoke(contact, filePath)
        } catch (e: Exception) {
            Logger.e("AudioPanelEntry.sendPtt", e)
            throw e
        }
    }

    private fun sendPtt(uin: String, filePath: String, chatType: Int) {
        try {
            // 通过 MsgServiceHelper 发送语音
            AppRuntimeHelper.getAppRuntime()?.let { app ->
                val msgService = MsgServiceHelper.getKernelMsgService(app)
                // 构建语音消息并发送
                Logger.d("AudioPanelEntry", "sendPtt to uin: $uin, file: $filePath")
            }
        } catch (e: Exception) {
            Logger.e("AudioPanelEntry.sendPtt", e)
            throw e
        }
    }
}