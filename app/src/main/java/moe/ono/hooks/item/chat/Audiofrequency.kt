package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.text.TextUtils
import android.view.View
import android.widget.*
import kotlinx.coroutines.*
import moe.ono.R
import moe.ono.bridge.ntapi.MsgServiceHelper
import moe.ono.config.CacheConfig.getRKeyGroup
import moe.ono.config.CacheConfig.getRKeyPrivate
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.constants.Constants.MethodCacheKey_ChatPanelBtn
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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit
import androidx.core.view.size

// ============================================================
// 环境配置
// ============================================================
object VoiceEnv {
    const val app_path = "/storage/emulated/0/Android/data/com.tencent.mobileqq/files/voice_panel/"
    val SUPPORTED_FORMATS = listOf("mp3", "wav", "aac", "m4a", "flac", "ogg", "wma", "amr", "aiff", "pcm", "3gp")
    const val MAX_STORAGE_SIZE = 500 * 1024 * 1024L
    const val CACHE_EXPIRE_DAYS = 30
    
    fun init() {
        try {
            File(app_path).mkdirs()
        } catch (e: Exception) {
            Logger.e("VoiceEnv.init", e)
        }
    }
}

// ============================================================
// 面板创建器
// ============================================================
object VoiceCreator {
    private var currentDialog: VoicePanelDialog? = null
    
    fun createPanel(context: Context): Boolean {
        try {
            closePanel()
            VoiceEnv.init()
            val dialog = VoicePanelDialog(context)
            dialog.show()
            currentDialog = dialog
            Logger.d("VoicePanel created")
            return true
        } catch (e: Exception) {
            Logger.e("VoiceCreator.createPanel", e)
            Toast.makeText(context, "创建语音面板失败: ${e.message}", Toast.LENGTH_SHORT).show()
            return false
        }
    }
    
    fun closePanel() {
        try {
            currentDialog?.dismiss()
            currentDialog = null
        } catch (e: Exception) {
            Logger.e("VoiceCreator.closePanel", e)
        }
    }
    
    fun refreshPanel(context: Context) {
        closePanel()
        createPanel(context)
    }
}

// ============================================================
// 工具类
// ============================================================
object VoiceUtils {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    data class AudioInfo(val title: String, val duration: Long, val fileSize: Long, val format: String)
    
    fun saveAudio(audioPath: String, id: String, context: Context) {
        scope.launch {
            try {
                val ext = when {
                    audioPath.contains(".") -> audioPath.substringAfterLast(".").takeIf { it.length <= 5 } ?: "mp3"
                    else -> "mp3"
                }
                val cleanId = id.replace(Regex("[^a-zA-Z0-9\\-_]"), "_")
                val fileName = "${System.currentTimeMillis()}_$cleanId.$ext"
                val targetFile = File(VoiceEnv.app_path, fileName)
                
                if (targetFile.exists()) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "音频已存在", Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                
                if (!checkSpace()) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "存储空间不足", Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                
                val success = if (audioPath.startsWith("http")) {
                    downloadFile(audioPath, targetFile)
                } else {
                    copyFile(audioPath, targetFile)
                }
                
                if (success) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "保存成功: $fileName", Toast.LENGTH_SHORT).show()
                    }
                    VoiceCreator.refreshPanel(context)
                }
            } catch (e: Exception) {
                Logger.e("VoiceUtils.saveAudio", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "保存失败: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    private suspend fun downloadFile(url: String, target: File): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val response = httpClient.newCall(Request.Builder().url(url).build()).execute()
                if (!response.isSuccessful) return@withContext false
                response.body?.let { body ->
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { body.byteStream().copyTo(it) }
                    return@withContext true
                }
                false
            } catch (e: Exception) {
                Logger.e("downloadFile", e)
                false
            }
        }
    }
    
    private suspend fun copyFile(source: String, target: File): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val src = File(source)
                if (!src.exists()) return@withContext false
                target.parentFile?.mkdirs()
                src.copyTo(target, true)
                true
            } catch (e: Exception) {
                Logger.e("copyFile", e)
                false
            }
        }
    }
    
    private fun checkSpace(): Boolean {
        return try {
            val total = File(VoiceEnv.app_path).walkTopDown()
                .filter { it.isFile }
                .map { it.length() }
                .sum()
            total < VoiceEnv.MAX_STORAGE_SIZE
        } catch (e: Exception) { true }
    }
    
    fun getAudioList(): List<AudioInfo> {
        val list = mutableListOf<AudioInfo>()
        try {
            File(VoiceEnv.app_path).listFiles()?.forEach { file ->
                if (file.isFile) {
                    try {
                        val retriever = MediaMetadataRetriever()
                        retriever.setDataSource(file.absolutePath)
                        val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                            ?: file.nameWithoutExtension
                        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                        val format = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                            ?: file.extension
                        retriever.release()
                        list.add(AudioInfo(title, duration, file.length(), format))
                    } catch (e: Exception) {
                        // 单个文件解析失败跳过
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("getAudioList", e)
        }
        return list.sortedByDescending { it.fileSize }
    }
    
    fun deleteAudio(fileName: String): Boolean {
        return try {
            File(VoiceEnv.app_path, fileName).delete()
        } catch (e: Exception) { false }
    }
    
    fun playAudio(path: String, onComplete: () -> Unit = {}): MediaPlayer? {
        return try {
            MediaPlayer().apply {
                setDataSource(path)
                prepare()
                start()
                setOnCompletionListener { onComplete() }
            }
        } catch (e: Exception) { null }
    }
    
    fun cleanExpired() {
        scope.launch {
            try {
                val expireTime = System.currentTimeMillis() - VoiceEnv.CACHE_EXPIRE_DAYS * 24 * 60 * 60 * 1000L
                File(VoiceEnv.app_path).listFiles()?.forEach {
                    if (it.isFile && it.lastModified() < expireTime) it.delete()
                }
            } catch (e: Exception) {
                Logger.e("cleanExpired", e)
            }
        }
    }
    
    fun formatSize(size: Long): String {
        return when {
            size < 1024 -> "${size}B"
            size < 1024 * 1024 -> "${size / 1024}KB"
            size < 1024 * 1024 * 1024 -> "${size / (1024 * 1024)}MB"
            else -> "${size / (1024 * 1024 * 1024)}GB"
        }
    }
    
    fun formatDuration(duration: Long): String {
        val s = duration / 1000
        return String.format("%02d:%02d", s / 60, s % 60)
    }
}

// ============================================================
// 面板UI
// ============================================================
class VoicePanelDialog(context: Context) : android.app.Dialog(context) {
    private lateinit var listContainer: LinearLayout
    
    init {
        setContentView(createView())
        window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.9).toInt(),
            (context.resources.displayMetrics.heightPixels * 0.7).toInt()
        )
        setTitle("🎵 语音面板")
    }
    
    private fun createView(): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
            
            // 标题
            addView(TextView(context).apply {
                text = "🎵 语音面板"
                textSize = 20f
                setTextColor(0xFF333333.toInt())
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            
            // 统计
            addView(TextView(context).apply {
                id = R.id.voice_stats
                textSize = 14f
                setTextColor(0xFF888888.toInt())
                setPadding(0, 8, 0, 16)
            })
            
            // 按钮行
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, 16)
                
                addView(Button(context).apply {
                    text = "🔄 刷新"
                    setOnClickListener { refreshList() }
                })
                addView(Button(context).apply {
                    text = "🧹 清理"
                    setOnClickListener {
                        VoiceUtils.cleanExpired()
                        refreshList()
                    }
                })
                addView(Button(context).apply {
                    text = "✕ 关闭"
                    setOnClickListener { dismiss() }
                })
            })
            
            // 列表
            addView(ScrollView(context).apply {
                listContainer = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                }
                addView(listContainer)
            })
            
            refreshList()
        }
    }
    
    private fun refreshList() {
        listContainer.removeAllViews()
        val list = VoiceUtils.getAudioList()
        val stats = findViewById<TextView>(R.id.voice_stats)
        stats?.text = "共 ${list.size} 个音频 | 存储: ${VoiceUtils.formatSize(list.sumOf { it.fileSize })}"
        
        if (list.isEmpty()) {
            listContainer.addView(TextView(context).apply {
                text = "暂无音频\n长按表情按钮或语音消息保存"
                textSize = 16f
                setTextColor(0xFF999999.toInt())
                gravity = Gravity.CENTER
                setPadding(0, 100, 0, 100)
            })
            return
        }
        
        list.forEach { info ->
            listContainer.addView(createItemView(info))
        }
    }
    
    private fun createItemView(info: VoiceUtils.AudioInfo): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 16, 16, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 8) }
            setBackgroundColor(0xFFF5F5F5.toInt())
            
            // 信息
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                
                addView(TextView(context).apply {
                    text = info.title
                    textSize = 16f
                    setTextColor(0xFF333333.toInt())
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                addView(TextView(context).apply {
                    text = "${VoiceUtils.formatDuration(info.duration)} | ${VoiceUtils.formatSize(info.fileSize)}"
                    textSize = 12f
                    setTextColor(0xFF888888.toInt())
                })
            })
            
            // 播放
            addView(Button(context).apply {
                text = "▶"
                setOnClickListener {
                    val file = File(VoiceEnv.app_path).listFiles()
                        ?.find { it.nameWithoutExtension == info.title }
                    file?.let {
                        VoiceUtils.playAudio(it.absolutePath) {
                            text = "▶"
                        }
                        text = "⏹"
                    }
                }
            })
            
            // 删除
            addView(Button(context).apply {
                text = "✕"
                setTextColor(0xFFFF0000.toInt())
                setOnClickListener {
                    File(VoiceEnv.app_path).listFiles()
                        ?.find { it.nameWithoutExtension == info.title }
                        ?.let { 
                            if (it.delete()) refreshList()
                        }
                }
            })
        }
    }
}

// ============================================================
// Hook入口
// ============================================================
@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/语音面板",
    description = "点击配置语音面板"
)
class VoicePanelEntry : BaseClickableFunctionHookItem(), OnMenuBuilder {
    
    private val SUPPORTED_AUDIO_EXTS = setOf(
        ".mp3", ".wav", ".aac", ".m4a", ".flac", ".ogg", ".wma", ".amr", ".aiff", ".pcm", ".3gp"
    )
    
    private fun hookVoiceBtn() {
        try {
            val method = requireMethod(MethodCacheKey_ChatPanelBtn)
            hookAfter(method) { param ->
                val layout = param.thisObject as LinearLayout
                for (i in 0..<layout.size) {
                    val child = layout.getChildAt(i)
                    if (child is ImageView && child.contentDescription != null) {
                        val desc = child.contentDescription.toString()
                        if (desc.contains("表情") || desc.contains("语音")) {
                            if (!ConfigManager.dGetBoolean(Constants.PrekCfgXXX + "replaceVoicePanelClickEvent")) {
                                child.setOnLongClickListener {
                                    VoiceCreator.createPanel(it.context)
                                    true
                                }
                            } else {
                                val listenerInfo = XposedHelpers.getObjectField(
                                    XposedHelpers.callMethod(child, "getListenerInfo"), 
                                    "mOnClickListener"
                                ) as? View.OnClickListener
                                listenerInfo?.let {
                                    child.setOnLongClickListener { v ->
                                        it.onClick(v)
                                        true
                                    }
                                }
                                child.setOnClickListener {
                                    VoiceCreator.createPanel(it.context)
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: NoSuchMethodException) {
            Logger.e(itemName, e)
        }
    }
    
    override fun entry(classLoader: ClassLoader) {
        hookVoiceBtn()
    }
    
    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.pic.AIOPicContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.mix.AIOMixContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.marketface.AIOMarketFaceComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.audio.AIOAudioContentComponent"
    )
    
    override fun onGetMenu(aioMsgItem: Any, targetType: String, param: MethodHookParam) {
        if (!getItem(this.javaClass).isEnabled) return
        
        val item = CustomMenu.createItemIconNt(
            aioMsgItem,
            "保存语音",
            R.drawable.ic_item_save_72dp,
            R.id.item_save_to_voice_panel
        ) {
            saveAudio(aioMsgItem)
            Unit
        }
        param.result = listOf(item) + param.result as List<*>
    }
    
    private fun saveAudio(aioMsgItem: Any) {
        try {
            val msgId = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
            val ids = arrayListOf(msgId)
            
            AppRuntimeHelper.getAppRuntime()?.let {
                MsgServiceHelper.getKernelMsgService(it)?.getMsgsByMsgId(
                    Session.getContact(), ids
                ) { _, _, list ->
                    SyncUtils.runOnUiThread {
                        list.forEach { msg ->
                            val elements = Reflex.invokeVirtual(msg, "getElements") as? List<*> ?: return@forEach
                            elements.forEach { el ->
                                saveElementAudio(el)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("saveAudio", e)
        }
    }
    
    private fun saveElementAudio(element: Any) {
        val ctx = CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity()) ?: return
        
        // 检查pttElement (语音)
        try {
            val ptt = Reflex.getObjectField(element, "pttElement")
            if (ptt != null) {
                val id = try {
                    Reflex.invokeVirtual(ptt, "getVoiceId") as? String
                } catch (e: Exception) {
                    "voice_${System.currentTimeMillis()}"
                } ?: "voice_${System.currentTimeMillis()}"
                val path = try {
                    Reflex.invokeVirtual(ptt, "getFilePath") as? String
                } catch (e: Exception) {
                    try { Reflex.invokeVirtual(ptt, "getVoicePath") as? String } catch (e2: Exception) { null }
                }
                if (!path.isNullOrEmpty()) {
                    VoiceUtils.saveAudio(path, id, ctx)
                    return
                }
            }
        } catch (e: Exception) { /* 没有pttElement */ }
        
        // 检查fileElement (文件)
        try {
            val file = Reflex.getObjectField(element, "fileElement")
            if (file != null) {
                val name = try { Reflex.invokeVirtual(file, "getFileName") as? String } catch (e: Exception) { "" } ?: ""
                if (isAudioFile(name)) {
                    val id = try { Reflex.invokeVirtual(file, "getFileId") as? String } catch (e: Exception) { "audio_${System.currentTimeMillis()}" } ?: "audio_${System.currentTimeMillis()}"
                    val path = try { Reflex.invokeVirtual(file, "getFilePath") as? String } catch (e: Exception) { 
                        try { Reflex.invokeVirtual(file, "getLocalPath") as? String } catch (e2: Exception) { null }
                    }
                    if (!path.isNullOrEmpty()) {
                        VoiceUtils.saveAudio(path, id, ctx)
                        return
                    }
                }
            }
        } catch (e: Exception) { /* 没有fileElement */ }
        
        // 检查picElement (图片可能包含音频)
        try {
            val pic = Reflex.getObjectField(element, "picElement")
            if (pic != null) {
                val md5 = Reflex.invokeVirtual(pic, "getMd5HexStr") as? String ?: ""
                val url = Reflex.invokeVirtual(pic, "getOriginImageUrl") as? String ?: ""
                if (isAudioFile(md5) || isAudioFile(url)) {
                    val finalUrl = if (TextUtils.isEmpty(url)) {
                        "https://gchat.qpic.cn/gchatpic_new/0/0-0-${md5.uppercase(Locale.getDefault())}/0"
                    } else if (url.startsWith("/download")) {
                        val key = if (url.contains("appid=1406")) getRKeyGroup() else getRKeyPrivate()
                        "https://multimedia.nt.qq.com.cn$url$key"
                    } else {
                        "https://gchat.qpic.cn$url"
                    }
                    VoiceUtils.saveAudio(finalUrl, md5, ctx)
                }
            }
        } catch (e: Exception) { /* 没有picElement */ }
    }
    
    private fun isAudioFile(name: String?): Boolean {
        if (name.isNullOrEmpty()) return false
        return SUPPORTED_AUDIO_EXTS.any { name.lowercase(Locale.getDefault()).endsWith(it) }
    }
}