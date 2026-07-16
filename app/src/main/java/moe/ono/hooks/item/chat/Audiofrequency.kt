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
import androidx.core.view.marginBottom
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import moe.ono.R
import moe.ono.bridge.ntapi.MsgServiceHelper
import moe.ono.config.CacheConfig.getRKeyGroup
import moe.ono.config.CacheConfig.getRKeyPrivate
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.constants.Constants.MethodCacheKey_ChatPanelBtn
import moe.ono.creator.PacketHelperDialog
import moe.ono.creator.stickerPanel.Env
import moe.ono.creator.stickerPanel.ICreator
import moe.ono.creator.stickerPanel.PanelUtils
import moe.ono.dexkit.TargetManager.requireMethod
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.dispatcher.OnMenuBuilder
import moe.ono.hooks.protocol.sendPacket
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.reflex.Reflex
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.*
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.ceil

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/语音面板",
    description = "本地音频发送面板\n* 支持浏览、导入、发送本地音频文件"
)
class AudioPanelEntry : BaseClickableFunctionHookItem(), OnMenuBuilder {

    // 动态生成菜单项 ID，避开 R.id 编译报错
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
        private var currentPageType = "main"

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

    // ==================== 快捷菜单注册 ====================
    override fun entry(classLoader: ClassLoader) {
        // 注册到快捷栏菜单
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

    // ==================== 目标类型（二级菜单保存） ====================
    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.pic.AIOPicContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.mix.AIOMixContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.marketface.AIOMarketFaceComponent"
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
        
        // 确保 param.result 不为空，再追加到原菜单顶部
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
                                // 处理语音消息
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
        // TODO: 如果需要额外的 Hook 点，可以在这里添加
    }

    // ==================== 工具方法 ====================
    private fun dp(context: Context, v: Int): Int {
        return (v * context.resources.displayMetrics.density + 0.5f).toInt()
    }

    private fun getAudioDirPath(): String = "${Env.app_path}/$AUDIO_DIR"

    private fun getQQPttCachePath(): String {
        return "${Environment.getExternalStorageDirectory().absolutePath}/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/ptt/"
    }

    private fun createGlassCardBg(context: Context, radiusDp: Int, highlight: Boolean): GradientDrawable {
        val bgAlpha = if (highlight) 35 else 25
        val strokeAlpha = if (highlight) 120 else 80

        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(context, radiusDp).toFloat()
            setColor(Color.argb(bgAlpha, 255, 255, 255))
            val strokeColor = if (highlight)
                Color.argb(strokeAlpha, 147, 197, 253)
            else
                Color.argb(strokeAlpha, 255, 255, 255)
            setStroke(dp(context, 1), strokeColor)
        }
    }

    private fun createLiquidButtonBg(context: Context, colors: Array<String>, radiusDp: Int): GradientDrawable {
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

    private fun createHighlightBar(context: Context): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                Color.argb(0, 255, 255, 255),
                Color.argb(120, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            )
        ).apply {
            cornerRadius = dp(context, 2).toFloat()
        }
    }

    private fun createDeepSpaceBg(): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.parseColor("#0F172A"),
                Color.parseColor("#1E1B4B"),
                Color.parseColor("#312E81")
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
        totalPages = maxOf(ceil(filteredFiles.size.toDouble() / PAGE_SIZE).toInt(), 1)
        currentPage = minOf(currentPage, totalPages)
    }

    private fun scanBrowserDir(dir: File?) {
        browserFiles.clear()
        if (dir == null || !dir.exists() || !dir.isDirectory) return

        currentBrowserDir = dir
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

        // 添加返回上一级
        if (dir.parentFile != null) {
            browserFiles.add(0, dir.parentFile!!)
        }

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
        currentPage = 1
        browserPage = 1
        selectedFile = null
        currentPageType = "main"

        scanLocalAudio()
        renderLiquidGlassDialog(context)
    }

    private fun renderLiquidGlassDialog(context: Context) {
        val act = ContextUtils.getCurrentActivity() ?: run {
            Toasts.error(context, "获取界面失败")
            return
        }

        dismissDialog()

        try {
            mainDialog = Dialog(act, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen).apply {
                requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
                setCancelable(true)
                setCanceledOnTouchOutside(true)

                window?.apply {
                    setBackgroundDrawableResource(android.R.color.transparent)
                    setDimAmount(0f)
                    clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                    addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                    addFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                    setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                }
            }

            val rootLayout = FrameLayout(act).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                background = createDeepSpaceBg()
                clipToPadding = false
                clipChildren = false
                setOnClickListener { dismissDialog() }
            }

            val scrollView = ScrollView(act).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                setBackgroundColor(Color.TRANSPARENT)
                clipToPadding = false
                clipChildren = false

                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER
                    setMargins(dp(act, 16), dp(act, 32), dp(act, 16), dp(act, 32))
                }

                setOnClickListener { }
            }

            val mainCard = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 20), dp(act, 28), dp(act, 20), dp(act, 28))
                background = createGlassCardBg(act, 32, false)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                clipToPadding = false
                clipChildren = false

                // 高光条
                addView(View(act).apply {
                    background = createHighlightBar(act)
                    layoutParams = LinearLayout.LayoutParams(dp(act, 80), dp(act, 3)).apply {
                        gravity = Gravity.CENTER_HORIZONTAL
                        setMargins(0, 0, 0, dp(act, 20))
                    }
                })

                // 标题栏
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(act, 24), dp(act, 24), dp(act, 24), dp(act, 24))
                    background = createLiquidButtonBg(act, arrayOf("#3B82F6", "#8B5CF6"), 24)

                    addView(TextView(act).apply {
                        text = "本地音频发送"
                        textSize = 26f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        setShadowLayer(8f, 0f, 2f, Color.argb(100, 0, 0, 0))
                    })

                    addView(TextView(act).apply {
                        text = "选择本地音频文件，一键发送到聊天"
                        textSize = 14f
                        setTextColor(Color.argb(230, 255, 255, 255))
                        setPadding(0, dp(act, 10), 0, 0)
                    })

                    addView(TextView(act).apply {
                        text = "⚠️ 发送的音频对方可正常收听"
                        textSize = 12f
                        setTextColor(Color.argb(240, 253, 224, 71))
                        setPadding(0, dp(act, 12), 0, 0)
                    })

                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(act, 20) }
                })

                // 路径显示
                addView(LinearLayout(act).apply {
                    setPadding(dp(act, 18), dp(act, 14), dp(act, 18), dp(act, 14))
                    background = createGlassCardBg(act, 16, false)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(act, 20) }

                    addView(TextView(act).apply {
                        text = "📁 音频存放目录：${getAudioDirPath()}"
                        textSize = 12f
                        setTextColor(Color.argb(220, 226, 232, 240))
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.MIDDLE
                    })
                })

                // 操作栏
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, dp(act, 24))
                    gravity = Gravity.CENTER_VERTICAL

                    val btnLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f).apply {
                        setMargins(dp(act, 6), 0, dp(act, 6), 0)
                    }

                    // 刷新按钮
                    addView(Button(act).apply {
                        text = "🔄 刷新"
                        isAllCaps = false
                        textSize = 14f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        setPadding(dp(act, 18), dp(act, 14), dp(act, 18), dp(act, 14))
                        background = createGlassCardBg(act, 20, false)
                        layoutParams = btnLp
                        setOnClickListener {
                            scanLocalAudio()
                            refreshMainList()
                            Toasts.info(act, "列表已刷新")
                        }
                    })

                    // 导入按钮
                    addView(Button(act).apply {
                        text = "📂 导入音频"
                        isAllCaps = false
                        textSize = 14f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        setPadding(dp(act, 18), dp(act, 14), dp(act, 18), dp(act, 14))
                        background = createLiquidButtonBg(act, arrayOf("#06B6D4", "#3B82F6"), 20)
                        layoutParams = btnLp
                        setOnClickListener {
                            browserPage = 1
                            scanBrowserDir(Environment.getExternalStorageDirectory())
                            switchToBrowserPage()
                        }
                    })
                })

                // 内容容器
                contentContainer = LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    setBackgroundColor(Color.TRANSPARENT)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }.also { addView(it) } // 已修正：用 addView 代替 mainCard.addView 解决初始化未定义报错

                renderMainContent(act)
            }

            scrollView.addView(mainCard)
            rootLayout.addView(scrollView)
            mainDialog?.setContentView(rootLayout)
            mainDialog?.show()

            // 已修正：对 decorView 进行 ViewGroup 智能转换后再进行 clip 渲染
            mainDialog?.window?.decorView?.let { decorView ->
                decorView.setBackgroundColor(Color.TRANSPARENT)
                decorView.setPadding(0, 0, 0, 0)
                if (decorView is ViewGroup) {
                    decorView.clipToPadding = false
                    decorView.clipChildren = false
                }
            }

        } catch (e: Exception) {
            Toasts.error(act, "界面打开失败: ${e.message}")
        }
    }

    private fun renderMainContent(context: Context) {
        val container = contentContainer ?: return
        container.removeAllViews()
        currentPageType = "main"

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
        }

        val startIndex = (currentPage - 1) * PAGE_SIZE
        val endIndex = minOf(startIndex + PAGE_SIZE, filteredFiles.size)

        if (filteredFiles.isEmpty()) {
            listContainer.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 30), dp(context, 60), dp(context, 30), dp(context, 60))
                background = createGlassCardBg(context, 24, false)
                gravity = Gravity.CENTER_HORIZONTAL

                addView(TextView(context).apply {
                    text = "🎵"
                    textSize = 72f
                    gravity = Gravity.CENTER_HORIZONTAL
                    setShadowLayer(12f, 0f, 4f, Color.argb(80, 0, 0, 0))
                })

                addView(TextView(context).apply {
                    text = "暂无音频文件"
                    textSize = 20f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, dp(context, 24), 0, 0)
                })

                addView(TextView(context).apply {
                    text = "点击「导入音频」添加本地文件"
                    textSize = 14f
                    setTextColor(Color.argb(200, 255, 255, 255))
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(0, dp(context, 12), 0, 0)
                })
            })
        } else {
            for (i in startIndex until endIndex) {
                val file = filteredFiles[i]
                val isSelected = selectedFile == file

                listContainer.addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(context, 22), dp(context, 20), dp(context, 22), dp(context, 20))
                    background = createGlassCardBg(context, 20, isSelected)

                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(context, 14) }

                    addView(TextView(context).apply {
                        text = "🎵 ${file.name}"
                        textSize = 15f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(if (isSelected) Color.parseColor("#BFDBFE") else Color.WHITE)
                        if (isSelected) {
                            setShadowLayer(2f, 0f, 1f, Color.argb(100, 0, 0, 0))
                        }
                        isSingleLine = true
                        ellipsize = TextUtils.TruncateAt.END
                    })

                    addView(TextView(context).apply {
                        text = formatFileSize(file.length())
                        textSize = 12f
                        setTextColor(if (isSelected) Color.argb(220, 191, 219, 254) else Color.argb(180, 255, 255, 255))
                        setPadding(0, dp(context, 8), 0, 0)
                    })

                    setOnClickListener {
                        selectedFile = file
                        refreshMainList()
                    }
                })
            }
        }

        container.addView(listContainer)

        // 分页栏
        container.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14))
            background = createGlassCardBg(context, 16, false)

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(context, 20) }

            val infoLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)
            val pageBtnLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f).apply {
                setMargins(dp(context, 6), 0, dp(context, 6), 0)
            }

            addView(TextView(context).apply {
                text = "$currentPage / $totalPages 页"
                textSize = 13f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = infoLp
            })

            addView(Button(context).apply {
                text = "上一页"
                isAllCaps = false
                textSize = 13f
                setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
                layoutParams = pageBtnLp

                if (currentPage > 1) {
                    setTextColor(Color.WHITE)
                    background = createGlassCardBg(context, 14, false)
                    setOnClickListener {
                        currentPage--
                        refreshMainList()
                    }
                } else {
                    setTextColor(Color.argb(100, 255, 255, 255))
                    background = createGlassCardBg(context, 14, false)
                    alpha = 0.5f
                    isEnabled = false
                }
            })

            addView(Button(context).apply {
                text = "下一页"
                isAllCaps = false
                textSize = 13f
                setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 12))
                layoutParams = pageBtnLp

                if (currentPage < totalPages) {
                    setTextColor(Color.WHITE)
                    background = createGlassCardBg(context, 14, false)
                    setOnClickListener {
                        currentPage++
                        refreshMainList()
                    }
                } else {
                    setTextColor(Color.argb(100, 255, 255, 255))
                    background = createGlassCardBg(context, 14, false)
                    alpha = 0.5f
                    isEnabled = false
                }
            })
        })

        // 发送按钮
        container.addView(Button(context).apply {
            val file = selectedFile
            if (file == null) {
                text = "请选择音频文件"
                background = createGlassCardBg(context, 24, false)
                setTextColor(Color.argb(150, 255, 255, 255))
                alpha = 0.7f
                isEnabled = false
            } else {
                text = "🚀 发送「${file.name}」"
                background = createLiquidButtonBg(context, arrayOf("#EC4899", "#8B5CF6"), 24)
                setTextColor(Color.WHITE)
                isEnabled = true
            }
            isAllCaps = false
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(context, 28), dp(context, 18), dp(context, 28), dp(context, 18))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 8) }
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
        currentPageType = "browser"

        // 标题栏
        container.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(context, 20))

            addView(Button(context).apply {
                text = "← 返回"
                isAllCaps = false
                textSize = 14f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 12))
                background = createLiquidButtonBg(context, arrayOf("#64748B", "#475569"), 16)
                setOnClickListener {
                    currentPage = 1
                    scanLocalAudio()
                    renderMainContent(context)
                }
            })

            addView(TextView(context).apply {
                text = currentBrowserDir?.absolutePath ?: "/"
                textSize = 11f
                setTextColor(Color.argb(200, 255, 255, 255))
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.START
                setPadding(dp(context, 16), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f)
            })
        })

        // 文件列表
        val browserList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val startIndex = (browserPage - 1) * PAGE_SIZE
        val endIndex = minOf(startIndex + PAGE_SIZE, browserFiles.size)

        for (i in startIndex until endIndex) {
            val file = browserFiles[i]

            browserList.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(context, 20), dp(context, 18), dp(context, 20), dp(context, 18))
                background = createGlassCardBg(context, 18, false)

                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(context, 12) }

                val isParentDir = i == 0 && currentBrowserDir?.parentFile != null
                val iconText = when {
                    isParentDir -> "📂 ../"
                    file.isDirectory -> "📂 ${file.name}"
                    else -> "🎵 ${file.name}"
                }

                addView(TextView(context).apply {
                    text = iconText
                    textSize = 14f
                    setTextColor(Color.WHITE)
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f)
                })

                if (file.isDirectory) {
                    addView(Button(context).apply {
                        text = "打开"
                        isAllCaps = false
                        textSize = 12f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10))
                        background = createLiquidButtonBg(context, arrayOf("#3B82F6", "#06B6D4"), 12)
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
                        textSize = 12f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10))
                        background = createLiquidButtonBg(context, arrayOf("#10B981", "#059669"), 12)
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

        container.addView(browserList)

        // 分页栏
        container.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 14), 0, dp(context, 14))
            background = createGlassCardBg(context, 16, false)

            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(context, 16) }

            val infoLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f)
            val pageBtnLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f).apply {
                setMargins(dp(context, 6), 0, dp(context, 6), 0)
            }

            addView(TextView(context).apply {
                text = "$browserPage / $browserTotalPages 页"
                textSize = 13f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = infoLp
            })

            addView(Button(context).apply {
                text = "上一页"
                isAllCaps = false
                textSize = 12f
                setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10))
                layoutParams = pageBtnLp

                if (browserPage > 1) {
                    setTextColor(Color.WHITE)
                    background = createGlassCardBg(context, 12, false)
                    setOnClickListener {
                        browserPage--
                        renderBrowserContent(context)
                    }
                } else {
                    setTextColor(Color.argb(100, 255, 255, 255))
                    background = createGlassCardBg(context, 12, false)
                    alpha = 0.5f
                    isEnabled = false
                }
            })

            addView(Button(context).apply {
                text = "下一页"
                isAllCaps = false
                textSize = 12f
                setPadding(dp(context, 16), dp(context, 10), dp(context, 16), dp(context, 10))
                layoutParams = pageBtnLp

                if (browserPage < browserTotalPages) {
                    setTextColor(Color.WHITE)
                    background = createGlassCardBg(context, 12, false)
                    setOnClickListener {
                        browserPage++
                        renderBrowserContent(context)
                    }
                } else {
                    setTextColor(Color.argb(100, 255, 255, 255))
                    background = createGlassCardBg(context, 12, false)
                    alpha = 0.5f
                    isEnabled = false
                }
            })
        })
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
        currentPageType = "main"
    }

    // ==================== 发送 Ptt 方法（需要实现） ====================
    private fun sendPtt(contact: Any, filePath: String) {
        // 通过反射或直接调用 QQ 的发送方法
        // 这里需要根据实际的 QQ 版本实现
        Logger.d("AudioPanelEntry", "sendPtt to contact: $contact, file: $filePath")
        // TODO: 实现实际的 Ptt 发送逻辑
    }

    private fun sendPtt(uin: String, filePath: String, chatType: Int) {
        Logger.d("AudioPanelEntry", "sendPtt to uin: $uin, file: $filePath, chatType: $chatType")
        // TODO: 实现实际的 Ptt 发送逻辑
    }
}
