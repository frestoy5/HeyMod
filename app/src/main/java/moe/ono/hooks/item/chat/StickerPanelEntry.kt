package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.text.TextUtils
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedHelpers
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
import moe.ono.hooks.dispatcher.OnMenuBuilder
import moe.ono.reflex.Reflex
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.AppRuntimeHelper
import moe.ono.util.ContextUtils
import moe.ono.util.CustomMenu
import moe.ono.util.Logger
import moe.ono.util.Session
import moe.ono.util.SyncUtils
import java.util.Locale
import androidx.core.view.size
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/表情语音面板",
    description = "点击配置表情面板 (包含流体玻璃语音发送面板)"
)
class StickerPanelEntry : BaseClickableFunctionHookItem(), OnMenuBuilder {

    // ===== 语音面板基础配置 =====
    private val AUDIO_DIR = "audio"
    private val PAGE_SIZE = 10

    private val audioFiles = ArrayList<File>()
    private val filteredFiles = ArrayList<File>()
    private val browserFiles = ArrayList<File>()

    private var selectedFile: File? = null
    private var currentBrowserDir: File? = null
    private var currentPageType = "main"

    private var currentPage = 1
    private var totalPages = 1
    private var browserPage = 1
    private var browserTotalPages = 1

    private var mainDialog: android.app.Dialog? = null
    private var contentContainer: LinearLayout? = null

    private val SUPPORT_FORMATS = arrayOf(".mp3", ".wav", ".m4a", ".aac", ".ogg", ".amr", ".silk")

    private fun hookEmoBtn() {
        try {
            val method = requireMethod(MethodCacheKey_ChatPanelBtn)

            hookAfter(method) { param: MethodHookParam ->
                val layout = param.thisObject as LinearLayout
                for (i in 0 until layout.size) {
                    val child = layout.getChildAt(i)
                    if (child is ImageView && child.contentDescription != null) {
                        val panelIcon = child
                        if ("表情".contentEquals(panelIcon.contentDescription)) {
                            // 单击：打开表情面板
                            panelIcon.setOnClickListener { v ->
                                ICreator.createPanel(v.context)
                            }
                            // 长按：打开本地音频/语音面板
                            panelIcon.setOnLongClickListener { v ->
                                openVoiceUI(v.context)
                                true
                            }
                        }
                    }
                }
            }
        } catch (e: NoSuchMethodException) {
            Logger.e(this.itemName, e)
        }
    }

    override fun entry(classLoader: ClassLoader) {
        hookEmoBtn()
    }

    // 新增 PttComponent 支持语音长按
    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.pic.AIOPicContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.mix.AIOMixContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.marketface.AIOMarketFaceComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.ptt.AIOPttContentComponent"
    )

    override fun onGetMenu(aioMsgItem: Any, targetType: String, param: MethodHookParam) {
        if (!getItem(this.javaClass).isEnabled) {
            return
        }

        val menuItems = ArrayList<Any>()

        // 识别长按的是否为语音消息
        if (targetType.contains("Ptt", ignoreCase = true) || targetType.contains("Audio", ignoreCase = true)) {
            // 菜单项 1: 直接保存语音 (静默快速保存)
            val saveVoiceItem = CustomMenu.createItemIconNt(
                aioMsgItem,
                "保存语音",
                R.drawable.ic_item_save_72dp,
                R.id.item_save_to_panel + 1
            ) {
                getPttFilePath(aioMsgItem) { filePath ->
                    if (filePath == null) {
                        toast(ContextUtils.getCurrentActivity(), "获取语音路径失败")
                        return@getPttFilePath
                    }
                    val sourceFile = File(filePath)
                    if (!sourceFile.exists()) {
                        toast(ContextUtils.getCurrentActivity(), "语音文件不存在")
                        return@getPttFilePath
                    }

                    val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                    val defaultName = "ptt_$timeStamp.amr"
                    val targetDir = File(getAudioDirPath())
                    if (!targetDir.exists()) targetDir.mkdirs()
                    val targetFile = File(targetDir, defaultName)

                    try {
                        sourceFile.copyTo(targetFile, overwrite = true)
                        toast(ContextUtils.getCurrentActivity(), "语音已保存: $defaultName")
                    } catch (e: Exception) {
                        toast(ContextUtils.getCurrentActivity(), "保存失败: ${e.message}")
                    }
                }
            }

            // 菜单项 2: 新建语音项目 (弹窗命名)
            val createVoiceProjectItem = CustomMenu.createItemIconNt(
                aioMsgItem,
                "新建语音项目",
                R.drawable.ic_item_save_72dp,
                R.id.item_save_to_panel + 2
            ) {
                getPttFilePath(aioMsgItem) { filePath ->
                    if (filePath == null) {
                        toast(ContextUtils.getCurrentActivity(), "获取语音路径失败")
                        return@getPttFilePath
                    }
                    val sourceFile = File(filePath)
                    if (!sourceFile.exists()) {
                        toast(ContextUtils.getCurrentActivity(), "语音文件不存在")
                        return@getPttFilePath
                    }

                    val activity = ContextUtils.getCurrentActivity()
                    if (activity != null) {
                        SyncUtils.runOnUiThread {
                            val builder = android.app.AlertDialog.Builder(activity)
                            builder.setTitle("新建语音项目")
                            val input = android.widget.EditText(activity).apply {
                                hint = "请输入语音项目名称"
                                isSingleLine = true
                            }
                            builder.setView(input)
                            builder.setPositiveButton("创建") { dialog, _ ->
                                val nameInput = input.text.toString().trim()
                                if (nameInput.isEmpty()) {
                                    toast(activity, "名称不能为空")
                                    return@setPositiveButton
                                }
                                val fileExt = if (sourceFile.name.contains(".")) {
                                    sourceFile.name.substring(sourceFile.name.lastIndexOf("."))
                                } else {
                                    ".amr"
                                }
                                val targetName = if (nameInput.endsWith(fileExt)) nameInput else nameInput + fileExt
                                val targetDir = File(getAudioDirPath())
                                if (!targetDir.exists()) targetDir.mkdirs()
                                val targetFile = File(targetDir, targetName)

                                try {
                                    sourceFile.copyTo(targetFile, overwrite = true)
                                    toast(activity, "项目创建成功: $targetName")
                                    dialog.dismiss()
                                } catch (e: Exception) {
                                    toast(activity, "创建失败: ${e.message}")
                                }
                            }
                            builder.setNegativeButton("取消") { dialog, _ -> dialog.cancel() }
                            builder.show()
                        }
                    }
                }
            }

            menuItems.add(saveVoiceItem)
            menuItems.add(createVoiceProjectItem)
        } else {
            // 原有的表情/图片保存菜单逻辑
            val rkeyGroup = getRKeyGroup()
            val rkeyPrivate = getRKeyPrivate()

            val originalSaveItem = CustomMenu.createItemIconNt(
                aioMsgItem,
                "保存",
                R.drawable.ic_item_save_72dp,
                R.id.item_save_to_panel
            ) {
                try {
                    val msgID = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
                    val msgIDs = ArrayList<Long>()
                    msgIDs.add(msgID)
                    AppRuntimeHelper.getAppRuntime()?.let {
                        MsgServiceHelper.getKernelMsgService(it)
                    }?.getMsgsByMsgId(Session.getContact(), msgIDs) { _, _, msgList ->
                        SyncUtils.runOnUiThread {
                            for (msgRecord in msgList) {
                                val md5s = ArrayList<String>()
                                val urls = ArrayList<String>()

                                for (element in msgRecord.elements) {
                                    if (element.marketFaceElement != null) {
                                        val marketFaceElement = element.marketFaceElement
                                        val id = marketFaceElement.emojiId
                                        val localPath = Env.app_path + marketFaceElement.staticFacePath
                                        PanelUtils.preSaveMarketPicToList(
                                            localPath, id,
                                            CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity())
                                        )
                                        return@runOnUiThread
                                    }
                                    if (element.picElement != null) {
                                        val picElement = element.picElement
                                        md5s.add(picElement.md5HexStr.uppercase(Locale.getDefault()))
                                        val originUrl = picElement.originImageUrl
                                        if (TextUtils.isEmpty(originUrl)) {
                                            urls.add("https://gchat.qpic.cn/gchatpic_new/0/0-0-${picElement.md5HexStr.uppercase(Locale.getDefault())}/0")
                                        } else {
                                            if (originUrl.startsWith("/download")) {
                                                if (originUrl.contains("appid=1406")) {
                                                    urls.add("https://multimedia.nt.qq.com.cn$originUrl$rkeyGroup")
                                                } else {
                                                    urls.add("https://multimedia.nt.qq.com.cn$originUrl$rkeyPrivate")
                                                }
                                            } else {
                                                urls.add("https://gchat.qpic.cn" + picElement.originImageUrl)
                                            }
                                        }
                                    }
                                }
                                if (md5s.isNotEmpty()) {
                                    if (md5s.size > 1) {
                                        PanelUtils.preSaveMultiPicList(
                                            urls, md5s,
                                            CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity())
                                        )
                                    } else {
                                        PanelUtils.preSavePicToList(
                                            urls[0], md5s[0],
                                            CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity())
                                        )
                                    }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Logger.e("StickerPanelEntryHooker.msgLongClickSaveToLocal", e)
                }
            }
            menuItems.add(originalSaveItem)
        }

        param.result = menuItems + (param.result as List<*>)
    }

    // ===== 语音发送与面板内部业务处理逻辑 =====

    private fun getAudioDirPath(): String {
        return Env.app_path + "/" + AUDIO_DIR
    }

    private fun getQQPttCachePath(): String {
        return android.os.Environment.getExternalStorageDirectory().absolutePath +
                "/Android/data/com.tencent.mobileqq/Tencent/MobileQQ/ptt/"
    }

    private fun dp(v: Int, context: android.content.Context): Int {
        val density = context.resources.displayMetrics.density
        return (v * density + 0.5f).toInt()
    }

    private fun toast(context: android.content.Context?, msg: String) {
        if (context == null) return
        SyncUtils.runOnUiThread {
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // 获取语音消息的文件路径 (QQ NT 消息树反射解析)
    private fun getPttFilePath(aioMsgItem: Any, onResult: (String?) -> Unit) {
        try {
            val msgID = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
            val msgIDs = ArrayList<Long>()
            msgIDs.add(msgID)
            val app = AppRuntimeHelper.getAppRuntime() ?: return
            val msgService = MsgServiceHelper.getKernelMsgService(app) ?: return

            msgService.getMsgsByMsgId(Session.getContact(), msgIDs) { _, _, msgList ->
                SyncUtils.runOnUiThread {
                    for (msgRecord in msgList) {
                        for (element in msgRecord.elements) {
                            val pttElement = try {
                                XposedHelpers.getObjectField(element, "pttElement")
                            } catch (e: Exception) {
                                try {
                                    XposedHelpers.callMethod(element, "getPttElement")
                                } catch (ex: Exception) {
                                    null
                                }
                            }
                            if (pttElement != null) {
                                val filePath = try {
                                    XposedHelpers.getObjectField(pttElement, "filePath") as? String
                                } catch (e: Exception) {
                                    try {
                                        XposedHelpers.callMethod(pttElement, "getFilePath") as? String
                                    } catch (ex: Exception) {
                                        null
                                    }
                                }
                                if (!filePath.isNullOrEmpty()) {
                                    onResult(filePath)
                                    return@runOnUiThread
                                }
                            }
                        }
                    }
                    onResult(null)
                }
            }
        } catch (e: Exception) {
            Logger.e("getPttFilePathError", e)
            onResult(null)
        }
    }

    // ===== UI绘制与数据控制 =====

    private fun createGlassCardBg(context: android.content.Context, radiusDp: Int, highlight: Boolean): android.graphics.drawable.Drawable {
        val bgAlpha = if (highlight) 35 else 25
        val strokeAlpha = if (highlight) 120 else 80
        return android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp, context).toFloat()
            setColor(android.graphics.Color.argb(bgAlpha, 255, 255, 255))
            val strokeColor = if (highlight)
                android.graphics.Color.argb(strokeAlpha, 147, 197, 253)
            else
                android.graphics.Color.argb(strokeAlpha, 255, 255, 255)
            setStroke(dp(1, context), strokeColor)
        }
    }

    private fun createLiquidButtonBg(context: android.content.Context, colors: Array<String>, radiusDp: Int): android.graphics.drawable.Drawable {
        return android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                android.graphics.Color.parseColor(colors[0]),
                android.graphics.Color.parseColor(colors[1])
            )
        ).apply {
            cornerRadius = dp(radiusDp, context).toFloat()
        }
    }

    private fun createHighlightBar(context: android.content.Context): android.graphics.drawable.Drawable {
        return android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(
                android.graphics.Color.argb(0, 255, 255, 255),
                android.graphics.Color.argb(120, 255, 255, 255),
                android.graphics.Color.argb(0, 255, 255, 255)
            )
        ).apply {
            cornerRadius = dp(2, context).toFloat()
        }
    }

    private fun createDeepSpaceBg(): android.graphics.drawable.Drawable {
        return android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                android.graphics.Color.parseColor("#0F172A"),
                android.graphics.Color.parseColor("#1E1B4B"),
                android.graphics.Color.parseColor("#312E81")
            )
        )
    }

    private fun formatFileSize(size: Long): String {
        if (size < 1024) return "$size B"
        if (size < 1024 * 1024) return String.format(Locale.getDefault(), "%.1f KB", size / 1024.0)
        return String.format(Locale.getDefault(), "%.1f MB", size / (1024.0 * 1024.0))
    }

    private fun isAudioFile(fileName: String): Boolean {
        val lowerName = fileName.lowercase(Locale.getDefault())
        return SUPPORT_FORMATS.any { lowerName.endsWith(it) }
    }

    private fun scanLocalAudio() {
        audioFiles.clear()
        val audioDir = File(getAudioDirPath())
        if (!audioDir.exists()) audioDir.mkdirs()
        val files = audioDir.listFiles()
        if (files != null) {
            for (file in files) {
                if (file.isFile && isAudioFile(file.name)) {
                    audioFiles.add(file)
                }
            }
        }
        audioFiles.sortWith { a, b -> b.lastModified().compareTo(a.lastModified()) }
        filteredFiles.clear()
        filteredFiles.addAll(audioFiles)
        totalPages = Math.max(Math.ceil(filteredFiles.size * 1.0 / PAGE_SIZE).toInt(), 1)
        currentPage = Math.min(currentPage, totalPages)
    }

    private fun scanBrowserDir(dir: File?) {
        browserFiles.clear()
        if (dir == null || !dir.exists() || !dir.isDirectory) return
        currentBrowserDir = dir
        val files = dir.listFiles()
        if (files != null) {
            dir.parentFile?.let { browserFiles.add(it) }
            for (file in files) {
                if (file.isDirectory && !file.name.startsWith(".")) {
                    browserFiles.add(file)
                }
            }
            for (file in files) {
                if (file.isFile && isAudioFile(file.name)) {
                    browserFiles.add(file)
                }
            }
        }
        browserTotalPages = Math.max(Math.ceil(browserFiles.size * 1.0 / PAGE_SIZE).toInt(), 1)
        browserPage = Math.min(browserPage, browserTotalPages)
    }

    private fun dismissDialog() {
        try {
            if (mainDialog != null && mainDialog!!.isShowing) {
                mainDialog!!.dismiss()
            }
        } catch (ignored: Exception) {}
        mainDialog = null
        contentContainer = null
        selectedFile = null
        currentPage = 1
        currentPageType = "main"
    }

    fun openVoiceUI(context: android.content.Context) {
        currentPage = 1
        browserPage = 1
        selectedFile = null
        currentPageType = "main"

        try {
            scanLocalAudio()
        } catch (e: Exception) {
            toast(context, "扫描文件失败: " + e.message)
            return
        }

        SyncUtils.runOnUiThread {
            renderLiquidGlassDialog(context)
        }
    }

    private fun renderLiquidGlassDialog(context: android.content.Context) {
        dismissDialog()
        try {
            val dialog = android.app.Dialog(context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
            mainDialog = dialog
            dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            dialog.setCancelable(true)
            dialog.setCanceledOnTouchOutside(true)

            val window = dialog.window
            if (window != null) {
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
                window.setDimAmount(0f)
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
                window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }

            val rootLayout = android.widget.FrameLayout(context).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT
                )
                background = createDeepSpaceBg()
                clipToPadding = false
                clipChildren = false
                setOnClickListener { dismissDialog() }
            }

            val scrollView = android.widget.ScrollView(context).apply {
                isFillViewport = true
                isVerticalScrollBarEnabled = false
                overScrollMode = android.view.View.OVER_SCROLL_NEVER
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                clipToPadding = false
                clipChildren = false

                val scrollLp = android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = android.view.Gravity.CENTER
                    setMargins(dp(16, context), dp(32, context), dp(16, context), dp(32, context))
                }
                layoutParams = scrollLp
                setOnClickListener { /* 防止点击主板被误关闭 */ }
            }

            val mainCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20, context), dp(28, context), dp(20, context), dp(28, context))
                background = createGlassCardBg(context, 32, false)
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                )
                clipToPadding = false
                clipChildren = false
            }

            val highlightBar = android.view.View(context).apply {
                background = createHighlightBar(context)
                val highlightLp = LinearLayout.LayoutParams(dp(80, context), dp(3, context)).apply {
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    setMargins(0, 0, 0, dp(20, context))
                }
                layoutParams = highlightLp
            }
            mainCard.addView(highlightBar)

            val titleBar = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24, context), dp(24, context), dp(24, context), dp(24, context))
                background = createLiquidButtonBg(context, arrayOf("#3B82F6", "#8B5CF6"), 24)

                val titleBarLp = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(20, context))
                }
                layoutParams = titleBarLp
            }

            val titleText = android.widget.TextView(context).apply {
                text = "本地音频发送"
                textSize = 26f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(android.graphics.Color.WHITE)
                setShadowLayer(8f, 0f, 2f, android.graphics.Color.argb(100, 0, 0, 0))
            }
            titleBar.addView(titleText)

            val subtitleText = android.widget.TextView(context).apply {
                text = "选择本地音频文件，一键发送到聊天"
                textSize = 14f
                setTextColor(android.graphics.Color.argb(230, 255, 255, 255))
                setPadding(0, dp(10, context), 0, 0)
            }
            titleBar.addView(subtitleText)

            val tipText = android.widget.TextView(context).apply {
                text = "⚠️ 发送的音频对方可正常收听"
                textSize = 12f
                setTextColor(android.graphics.Color.argb(240, 253, 224, 71))
                setPadding(0, dp(12, context), 0, 0)
            }
            titleBar.addView(tipText)
            mainCard.addView(titleBar)

            val pathContainer = LinearLayout(context).apply {
                setPadding(dp(18, context), dp(14, context), dp(18, context), dp(14, context))
                background = createGlassCardBg(context, 16, false)
                val pathLp = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(20, context))
                }
                layoutParams = pathLp
            }

            val pathText = android.widget.TextView(context).apply {
                text = "📁 音频存放目录：" + getAudioDirPath()
                textSize = 12f
                setTextColor(android.graphics.Color.argb(220, 226, 232, 240))
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
            }
            pathContainer.addView(pathText)
            mainCard.addView(pathContainer)

            val actionBar = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(24, context))
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            val btnLp = LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f
            ).apply {
                setMargins(dp(6, context), 0, dp(6, context), 0)
            }

            val refreshBtn = android.widget.Button(context).apply {
                text = "🔄 刷新"
                isAllCaps = false
                textSize = 14f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(android.graphics.Color.WHITE)
                setPadding(dp(18, context), dp(14, context), dp(18, context), dp(14, context))
                background = createGlassCardBg(context, 20, false)
                layoutParams = btnLp
                setOnClickListener {
                    try {
                        scanLocalAudio()
                        refreshMainList(context)
                        toast(context, "列表已刷新")
                    } catch (e: Exception) {
                        toast(context, "刷新失败: " + e.message)
                    }
                }
            }

            val importBtn = android.widget.Button(context).apply {
                text = "📂 导入音频"
                isAllCaps = false
                textSize = 14f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(android.graphics.Color.WHITE)
                setPadding(dp(18, context), dp(14, context), dp(18, context), dp(14, context))
                background = createLiquidButtonBg(context, arrayOf("#06B6D4", "#3B82F6"), 20)
                layoutParams = btnLp
                setOnClickListener {
                    browserPage = 1
                    scanBrowserDir(android.os.Environment.getExternalStorageDirectory())
                    switchToBrowserPage(context)
                }
            }

            actionBar.addView(refreshBtn)
            actionBar.addView(importBtn)
            mainCard.addView(actionBar)

            contentContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            mainCard.addView(contentContainer!!)

            renderMainContent(context)
            scrollView.addView(mainCard)
            rootLayout.addView(scrollView)
            dialog.setContentView(rootLayout)

            dialog.show()
            window?.let { w ->
                val decorView = w.decorView
                decorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
                decorView.setPadding(0, 0, 0, 0)
                val lp = w.attributes
                lp.width = android.view.WindowManager.LayoutParams.MATCH_PARENT
                lp.height = android.view.WindowManager.LayoutParams.MATCH_PARENT
                lp.horizontalMargin = 0f
                lp.verticalMargin = 0f
                w.attributes = lp
            }
        } catch (e: Exception) {
            toast(context, "界面打开失败: " + e.message)
        }
    }

    private fun renderMainContent(context: android.content.Context) {
        val container = contentContainer ?: return
        container.removeAllViews()
        currentPageType = "main"

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }

        val startIndex = (currentPage - 1) * PAGE_SIZE
        val endIndex = Math.min(startIndex + PAGE_SIZE, filteredFiles.size)

        if (filteredFiles.isEmpty()) {
            val emptyLayout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(30, context), dp(60, context), dp(30, context), dp(60, context))
                background = createGlassCardBg(context, 24, false)
                gravity = android.view.Gravity.CENTER_HORIZONTAL
            }

            val emptyIcon = android.widget.TextView(context).apply {
                text = "🎵"
                textSize = 72f
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setShadowLayer(12f, 0f, 4f, android.graphics.Color.argb(80, 0, 0, 0))
            }
            emptyLayout.addView(emptyIcon)

            val emptyTitle = android.widget.TextView(context).apply {
                text = "暂无音频文件"
                textSize = 20f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(android.graphics.Color.WHITE)
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(24, context), 0, 0)
            }
            emptyLayout.addView(emptyTitle)

            val emptyTip = android.widget.TextView(context).apply {
                text = "点击「导入音频」添加本地文件"
                textSize = 14f
                setTextColor(android.graphics.Color.argb(200, 255, 255, 255))
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(12, context), 0, 0)
            }
            emptyLayout.addView(emptyTip)
            listContainer.addView(emptyLayout)
        } else {
            for (i in startIndex until endIndex) {
                val file = filteredFiles[i]
                val isSelected = selectedFile != null && selectedFile == file

                val item = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(22, context), dp(20, context), dp(22, context), dp(20, context))
                    background = createGlassCardBg(context, 20, isSelected)

                    val itemLp = LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, 0, 0, dp(14, context))
                    }
                    layoutParams = itemLp
                }

                val fileName = android.widget.TextView(context).apply {
                    text = "🎵 " + file.name
                    textSize = 15f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    val textColor = if (isSelected)
                        android.graphics.Color.parseColor("#BFDBFE")
                    else
                        android.graphics.Color.WHITE
                    setTextColor(textColor)
                    if (isSelected) {
                        setShadowLayer(2f, 0f, 1f, android.graphics.Color.argb(100, 0, 0, 0))
                    }
                    isSingleLine = true
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
                item.addView(fileName)

                val fileSize = android.widget.TextView(context).apply {
                    text = formatFileSize(file.length())
                    textSize = 12f
                    val sizeColor = if (isSelected)
                        android.graphics.Color.argb(220, 191, 219, 254)
                    else
                        android.graphics.Color.argb(180, 255, 255, 255)
                    setTextColor(sizeColor)
                    setPadding(0, dp(8, context), 0, 0)
                }
                item.addView(fileSize)

                item.setOnClickListener {
                    selectedFile = file
                    refreshMainList(context)
                }
                listContainer.addView(item)
            }
        }
        container.addView(listContainer)

        val pageBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(dp(16, context), dp(14, context), dp(16, context), dp(14, context))
            background = createGlassCardBg(context, 16, false)
            val pageBarLp = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 0, dp(20, context))
            }
            layoutParams = pageBarLp
        }

        val pageInfo = android.widget.TextView(context).apply {
            text = "$currentPage / $totalPages 页"
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f
            )
        }

        val pageBtnLp = LinearLayout.LayoutParams(
            0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f
        ).apply {
            setMargins(dp(6, context), 0, dp(6, context), 0)
        }

        val prevBtn = android.widget.Button(context).apply {
            text = "上一页"
            isAllCaps = false
            textSize = 13f
            setPadding(dp(16, context), dp(12, context), dp(16, context), dp(12, context))
            layoutParams = pageBtnLp

            if (currentPage > 1) {
                setTextColor(android.graphics.Color.WHITE)
                background = createGlassCardBg(context, 14, false)
                setOnClickListener {
                    currentPage--
                    refreshMainList(context)
                }
            } else {
                setTextColor(android.graphics.Color.argb(100, 255, 255, 255))
                background = createGlassCardBg(context, 14, false)
                alpha = 0.5f
                isEnabled = false
            }
        }

        val nextBtn = android.widget.Button(context).apply {
            text = "下一页"
            isAllCaps = false
            textSize = 13f
            setPadding(dp(16, context), dp(12, context), dp(16, context), dp(12, context))
            layoutParams = pageBtnLp

            if (currentPage < totalPages) {
                setTextColor(android.graphics.Color.WHITE)
                background = createGlassCardBg(context, 14, false)
                setOnClickListener {
                    currentPage++
                    refreshMainList(context)
                }
            } else {
                setTextColor(android.graphics.Color.argb(100, 255, 255, 255))
                background = createGlassCardBg(context, 14, false)
                alpha = 0.5f
                isEnabled = false
            }
        }
        pageBar.addView(pageInfo)
        pageBar.addView(prevBtn)
        pageBar.addView(nextBtn)
        container.addView(pageBar)

        val sendBtn = android.widget.Button(context).apply {
            val file = selectedFile
            if (file == null) {
                text = "请选择音频文件"
                background = createGlassCardBg(context, 24, false)
                setTextColor(android.graphics.Color.argb(150, 255, 255, 255))
                alpha = 0.7f
                isEnabled = false
            } else {
                text = "🚀 发送「${file.name}」"
                background = createLiquidButtonBg(context, arrayOf("#EC4899", "#8B5CF6"), 24)
                setTextColor(android.graphics.Color.WHITE)
                isEnabled = true
            }
            isAllCaps = false
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(dp(28, context), dp(18, context), dp(28, context), dp(18, context))
            val sendLp = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(8, context), 0, 0)
            }
            layoutParams = sendLp
            setOnClickListener {
                sendAudio(context)
            }
        }
        container.addView(sendBtn)
    }

    private fun refreshMainList(context: android.content.Context) {
        SyncUtils.runOnUiThread { renderMainContent(context) }
    }

    private fun switchToBrowserPage(context: android.content.Context) {
        SyncUtils.runOnUiThread { renderBrowserContent(context) }
    }

    private fun renderBrowserContent(context: android.content.Context) {
        val container = contentContainer ?: return
        container.removeAllViews()
        currentPageType = "browser"

        val browserTitle = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(20, context))
        }

        val backBtn = android.widget.Button(context).apply {
            text = "← 返回"
            isAllCaps = false
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(android.graphics.Color.WHITE)
            setPadding(dp(18, context), dp(12, context), dp(18, context), dp(12, context))
            background = createLiquidButtonBg(context, arrayOf("#64748B", "#475569"), 16)
            setOnClickListener {
                currentPage = 1
                scanLocalAudio()
                renderMainContent(context)
            }
        }
        browserTitle.addView(backBtn)

        val pathText = android.widget.TextView(context).apply {
            text = currentBrowserDir?.absolutePath ?: ""
            textSize = 11f
            setTextColor(android.graphics.Color.argb(200, 255, 255, 255))
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.START
            setPadding(dp(16, context), 0, 0, 0)
            val pathLp = LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f
            )
            layoutParams = pathLp
        }
        browserTitle.addView(pathText)
        container.addView(browserTitle)

        val browserList = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val startIndex = (browserPage - 1) * PAGE_SIZE
        val endIndex = Math.min(startIndex + PAGE_SIZE, browserFiles.size)

        for (i in startIndex until endIndex) {
            val file = browserFiles[i]
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(20, context), dp(18, context), dp(20, context), dp(18, context))
                background = createGlassCardBg(context, 18, false)
                val itemLp = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 0, 0, dp(12, context))
                }
                layoutParams = itemLp
            }

            val icon = android.widget.TextView(context).apply {
                if (file.isDirectory) {
                    text = if (i == 0 && currentBrowserDir?.parentFile != null) "📂 ../" else "📂 " + file.name
                } else {
                    text = "🎵 " + file.name
                }
                textSize = 14f
                setTextColor(android.graphics.Color.WHITE)
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f
                )
            }
            item.addView(icon)

            if (file.isDirectory) {
                val openBtn = android.widget.Button(context).apply {
                    text = "打开"
                    isAllCaps = false
                    textSize = 12f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(android.graphics.Color.WHITE)
                    setPadding(dp(16, context), dp(10, context), dp(16, context), dp(10, context))
                    background = createLiquidButtonBg(context, arrayOf("#3B82F6", "#06B6D4"), 12)
                    setOnClickListener {
                        browserPage = 1
                        scanBrowserDir(file)
                        renderBrowserContent(context)
                    }
                }
                item.addView(openBtn)
            } else {
                val importBtn = android.widget.Button(context).apply {
                    text = "导入"
                    isAllCaps = false
                    textSize = 12f
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(android.graphics.Color.WHITE)
                    setPadding(dp(16, context), dp(10, context), dp(16, context), dp(10, context))
                    background = createLiquidButtonBg(context, arrayOf("#10B981", "#059669"), 12)
                    setOnClickListener {
                        val success = copyFileToAudioDir(file)
                        if (success) {
                            toast(context, "导入成功")
                            scanLocalAudio()
                            currentPage = 1
                            renderMainContent(context)
                        } else {
                            toast(context, "导入失败")
                        }
                    }
                }
                item.addView(importBtn)
            }
            browserList.addView(item)
        }
        container.addView(browserList)

        val pageBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(14, context), 0, dp(14, context))
            background = createGlassCardBg(context, 16, false)
            val pageBarLp = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, dp(16, context), 0, 0)
            }
            layoutParams = pageBarLp
        }

        val pageInfo = android.widget.TextView(context).apply {
            text = "$browserPage / $browserTotalPages 页"
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            gravity = android.view.Gravity.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f
            )
        }

        val pageBtnLp = LinearLayout.LayoutParams(
            0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f
        ).apply {
            setMargins(dp(6, context), 0, dp(6, context), 0)
        }

        val prevBtn = android.widget.Button(context).apply {
            text = "上一页"
            isAllCaps = false
            textSize = 12f
            setPadding(dp(16, context), dp(10, context), dp(16, context), dp(10, context))
            layoutParams = pageBtnLp

            if (browserPage > 1) {
                setTextColor(android.graphics.Color.WHITE)
                background = createGlassCardBg(context, 12, false)
                setOnClickListener {
                    browserPage--
                    renderBrowserContent(context)
                }
            } else {
                setTextColor(android.graphics.Color.argb(100, 255, 255, 255))
                background = createGlassCardBg(context, 12, false)
                alpha = 0.5f
                isEnabled = false
            }
        }

        val nextBtn = android.widget.Button(context).apply {
            text = "下一页"
            isAllCaps = false
            textSize = 12f
            setPadding(dp(16, context), dp(10, context), dp(16, context), dp(10, context))
            layoutParams = pageBtnLp

            if (browserPage < browserTotalPages) {
                setTextColor(android.graphics.Color.WHITE)
                background = createGlassCardBg(context, 12, false)
                setOnClickListener {
                    browserPage++
                    renderBrowserContent(context)
                }
            } else {
                setTextColor(android.graphics.Color.argb(100, 255, 255, 255))
                background = createGlassCardBg(context, 12, false)
                alpha = 0.5f
                isEnabled = false
            }
        }
        pageBar.addView(pageInfo)
        pageBar.addView(prevBtn)
        pageBar.addView(nextBtn)
        container.addView(pageBar)
    }

    private fun copyFileToAudioDir(sourceFile: File?): Boolean {
        if (sourceFile == null || !sourceFile.exists() || !sourceFile.canRead()) return false
        return try {
            val targetDir = File(getAudioDirPath())
            if (!targetDir.exists()) targetDir.mkdirs()
            val fileName = sourceFile.name
            var nameWithoutExt = fileName
            var fileExt = ""
            val dotIndex = fileName.lastIndexOf(".")
            if (dotIndex > 0) {
                nameWithoutExt = fileName.substring(0, dotIndex)
                fileExt = fileName.substring(dotIndex)
            }
            var targetFile = File(targetDir, fileName)
            var copyIndex = 1
            while (targetFile.exists()) {
                targetFile = File(targetDir, nameWithoutExt + "_" + copyIndex + fileExt)
                copyIndex++
            }
            sourceFile.copyTo(targetFile, overwrite = true)
            targetFile.exists() && targetFile.length() == sourceFile.length()
        } catch (e: Exception) {
            false
        }
    }

    private fun syncToQQPttCache(sourceFile: File): Boolean {
        return try {
            val cacheDir = File(getQQPttCachePath())
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val cacheFile = File(cacheDir, sourceFile.name)
            sourceFile.copyTo(cacheFile, overwrite = true)
            cacheFile.exists()
        } catch (e: Exception) {
            false
        }
    }

    // ===== Ptt音频发送核心逻辑 (NTQQ 格式封包) =====

    private fun sendAudio(context: android.content.Context) {
        val file = selectedFile
        if (file == null) {
            toast(context, "请先选择音频文件")
            return
        }
        if (!file.exists() || file.length() == 0L) {
            toast(context, "音频文件无效")
            return
        }
        try {
            val contact = Session.getContact()
            if (contact != null) {
                sendPtt(contact, file.absolutePath)
                syncToQQPttCache(file)
                toast(context, "发送成功")
                dismissDialog()
            } else {
                toast(context, "获取聊天会话失败")
            }
        } catch (e: Exception) {
            toast(context, "发送失败: " + e.message)
        }
    }

    private fun sendPtt(contact: Any, filePath: String) {
        val appRuntime = AppRuntimeHelper.getAppRuntime() ?: return
        val msgService = MsgServiceHelper.getKernelMsgService(appRuntime) ?: return
        try {
            val msgElementClass = Class.forName("com.tencent.qqnt.kernel.nativeinterface.MsgElement")
            val pttElementClass = Class.forName("com.tencent.qqnt.kernel.nativeinterface.PttElement")

            val msgElement = msgElementClass.getDeclaredConstructor().newInstance()
            val pttElement = pttElementClass.getDeclaredConstructor().newInstance()

            XposedHelpers.setObjectField(pttElement, "filePath", filePath)
            try {
                XposedHelpers.setIntField(pttElement, "duration", 1) // 默认持续时长 1秒
                XposedHelpers.setLongField(pttElement, "fileSize", File(filePath).length())
            } catch (ignored: Exception) {}

            XposedHelpers.setObjectField(msgElement, "pttElement", pttElement)
            XposedHelpers.setIntField(msgElement, "elementType", 4) // PTT的elementType在NT中为4

            val elements = ArrayList<Any>()
            elements.add(msgElement)

            val sendMsgMethod = msgService.javaClass.declaredMethods.find {
                it.name == "sendMsg" && it.parameterTypes.size >= 3
            }
            sendMsgMethod?.invoke(msgService, contact, elements, null)
        } catch (e: Exception) {
            Logger.e("SendPttError", e)
        }
    }
}
