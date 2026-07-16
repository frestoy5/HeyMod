package moe.ono.creator.voicePanel

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.widget.Toast
import kotlinx.coroutines.*
import moe.ono.util.Logger
import moe.ono.util.PathUtils
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.concurrent.TimeUnit

// ============ Env 环境配置 ============
object Env {
    const val app_path = "/storage/emulated/0/Android/data/com.tencent.mobileqq/files/voice_panel/"
    val SUPPORTED_FORMATS = listOf("mp3", "wav", "aac", "m4a", "flac", "ogg", "wma", "amr", "aiff", "pcm", "3gp")
    const val MAX_STORAGE_SIZE = 500 * 1024 * 1024L  // 500MB
    const val CACHE_EXPIRE_DAYS = 30
    
    fun init() {
        PathUtils.createDir(app_path)
    }
}

// ============ ICreator 面板创建 ============
object ICreator {
    private var currentDialog: VoicePanelDialog? = null
    
    fun createPanel(context: Context): Boolean {
        try {
            closePanel()
            Env.init()
            val dialog = VoicePanelDialog(context)
            dialog.show()
            currentDialog = dialog
            Logger.d("VoicePanel created successfully")
            return true
        } catch (e: Exception) {
            Logger.e("ICreator.createPanel", e)
            Toast.makeText(context, "创建语音面板失败: ${e.message}", Toast.LENGTH_SHORT).show()
            return false
        }
    }
    
    fun closePanel() {
        try {
            currentDialog?.dismiss()
            currentDialog = null
        } catch (e: Exception) {
            Logger.e("ICreator.closePanel", e)
        }
    }
    
    fun isPanelShowing(): Boolean = currentDialog?.isShowing == true
    fun refreshPanel(context: Context) { closePanel(); createPanel(context) }
}

// ============ PanelUtils 工具类 ============
object PanelUtils {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    
    // 音频信息数据类
    data class AudioInfo(val title: String, val duration: Long, val fileSize: Long, val format: String)
    
    /**
     * 保存单个音频到面板
     */
    fun preSaveAudioToList(audioPath: String, id: String, context: Context) {
        scope.launch {
            try {
                val fileName = generateFileName(id, audioPath)
                val targetFile = File(Env.app_path, fileName)
                
                if (targetFile.exists()) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "音频已存在: $fileName", Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
                
                if (!checkStorageSpace()) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "存储空间不足，请清理后重试", Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }
                
                val success = if (audioPath.startsWith("http://") || audioPath.startsWith("https://")) {
                    downloadAudio(audioPath, targetFile)
                } else {
                    copyLocalAudio(audioPath, targetFile)
                }
                
                if (success) {
                    val audioInfo = extractAudioInfo(targetFile.absolutePath)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "音频保存成功: ${audioInfo?.title ?: fileName}", Toast.LENGTH_SHORT).show()
                    }
                    ICreator.refreshPanel(context)
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "音频保存失败", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                Logger.e("PanelUtils.preSaveAudioToList", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "保存音频失败: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    
    /**
     * 批量保存音频
     */
    fun preSaveMultiAudioToList(audioList: List<Pair<String, String>>, context: Context) {
        if (audioList.isEmpty()) {
            Toast.makeText(context, "没有可保存的音频", Toast.LENGTH_SHORT).show()
            return
        }
        
        scope.launch {
            var successCount = 0
            var failCount = 0
            
            for ((path, id) in audioList) {
                try {
                    val fileName = generateFileName(id, path)
                    val targetFile = File(Env.app_path, fileName)
                    
                    if (targetFile.exists()) {
                        successCount++
                        continue
                    }
                    
                    val success = if (path.startsWith("http://") || path.startsWith("https://")) {
                        downloadAudio(path, targetFile)
                    } else {
                        copyLocalAudio(path, targetFile)
                    }
                    
                    if (success) successCount++ else failCount++
                } catch (e: Exception) {
                    Logger.e("PanelUtils.preSaveMultiAudioToList", e)
                    failCount++
                }
            }
            
            withContext(Dispatchers.Main) {
                val msg = "批量保存完成: 成功 $successCount 个，失败 $failCount 个"
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                if (successCount > 0) ICreator.refreshPanel(context)
            }
        }
    }
    
    /**
     * 生成文件名
     */
    private fun generateFileName(id: String, path: String): String {
        val extension = when {
            path.contains(".") -> path.substringAfterLast(".")
            else -> "mp3"
        }
        // 清理非法字符
        val cleanId = id.replace(Regex("[^a-zA-Z0-9\\-_]"), "_")
        return "${System.currentTimeMillis()}_${cleanId}.$extension"
    }
    
    /**
     * 下载网络音频
     */
    private suspend fun downloadAudio(url: String, targetFile: File): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val request = Request.Builder().url(url).build()
                val response = httpClient.newCall(request).execute()
                
                if (!response.isSuccessful) {
                    Logger.e("downloadAudio", "Download failed: ${response.code}")
                    return@withContext false
                }
                
                response.body?.let { body ->
                    targetFile.parentFile?.mkdirs()
                    FileOutputStream(targetFile).use { output ->
                        body.byteStream().use { input ->
                            input.copyTo(output)
                        }
                    }
                    return@withContext true
                }
                false
            } catch (e: Exception) {
                Logger.e("downloadAudio", e)
                false
            }
        }
    }
    
    /**
     * 复制本地音频
     */
    private suspend fun copyLocalAudio(sourcePath: String, targetFile: File): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val source = File(sourcePath)
                if (!source.exists()) {
                    Logger.e("copyLocalAudio", "Source file not exists: $sourcePath")
                    return@withContext false
                }
                
                targetFile.parentFile?.mkdirs()
                source.copyTo(targetFile, overwrite = true)
                true
            } catch (e: Exception) {
                Logger.e("copyLocalAudio", e)
                false
            }
        }
    }
    
    /**
     * 提取音频信息
     */
    fun extractAudioInfo(filePath: String): AudioInfo? {
        return try {
            val file = File(filePath)
            if (!file.exists()) return null
            
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(filePath)
            
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?: file.nameWithoutExtension
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val format = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: file.extension.ifEmpty { "unknown" }
            
            retriever.release()
            AudioInfo(title, duration, file.length(), format)
        } catch (e: Exception) {
            Logger.e("extractAudioInfo", e)
            null
        }
    }
    
    /**
     * 检查存储空间
     */
    private fun checkStorageSpace(): Boolean {
        return try {
            val path = File(Env.app_path)
            if (!path.exists()) return true
            
            val totalSize = path.walkTopDown()
                .filter { it.isFile }
                .map { it.length() }
                .sum()
            
            totalSize < Env.MAX_STORAGE_SIZE
        } catch (e: Exception) {
            Logger.e("checkStorageSpace", e)
            true
        }
    }
    
    /**
     * 清理过期缓存
     */
    fun cleanExpiredCache() {
        scope.launch {
            try {
                val path = File(Env.app_path)
                if (!path.exists()) return@launch
                
                val expireTime = System.currentTimeMillis() - Env.CACHE_EXPIRE_DAYS * 24 * 60 * 60 * 1000L
                
                path.listFiles()?.forEach { file ->
                    if (file.isFile && file.lastModified() < expireTime) {
                        file.delete()
                        Logger.d("cleanExpiredCache", "Deleted expired audio: ${file.name}")
                    }
                }
            } catch (e: Exception) {
                Logger.e("cleanExpiredCache", e)
            }
        }
    }
    
    /**
     * 获取所有音频列表
     */
    fun getAudioList(): List<AudioInfo> {
        val list = mutableListOf<AudioInfo>()
        try {
            val path = File(Env.app_path)
            if (!path.exists()) return list
            
            path.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val info = extractAudioInfo(file.absolutePath)
                    if (info != null) list.add(info)
                }
            }
        } catch (e: Exception) {
            Logger.e("getAudioList", e)
        }
        return list.sortedByDescending { it.fileSize }
    }
    
    /**
     * 删除音频文件
     */
    fun deleteAudio(fileName: String): Boolean {
        return try {
            val file = File(Env.app_path, fileName)
            if (file.exists()) file.delete() else false
        } catch (e: Exception) {
            Logger.e("deleteAudio", e)
            false
        }
    }
    
    /**
     * 播放音频
     */
    fun playAudio(filePath: String, onComplete: () -> Unit = {}): MediaPlayer? {
        return try {
            val player = MediaPlayer()
            player.setDataSource(filePath)
            player.prepare()
            player.start()
            player.setOnCompletionListener { onComplete() }
            player
        } catch (e: Exception) {
            Logger.e("playAudio", e)
            null
        }
    }
}

// ============ VoicePanelDialog 面板UI ============
class VoicePanelDialog(context: Context) : android.app.Dialog(context) {
    private val TAG = "VoicePanelDialog"
    
    init {
        setContentView(createView(context))
        setTitle("语音面板")
        window?.setLayout(
            (context.resources.displayMetrics.widthPixels * 0.9).toInt(),
            (context.resources.displayMetrics.heightPixels * 0.7).toInt()
        )
    }
    
    private fun createView(context: Context): android.widget.LinearLayout {
        val layout = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        
        // 标题
        val title = android.widget.TextView(context).apply {
            text = "🎵 语音面板"
            textSize = 20f
            setTextColor(0xFF333333.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        layout.addView(title)
        
        // 统计信息
        val stats = android.widget.TextView(context).apply {
            val list = PanelUtils.getAudioList()
            text = "共 ${list.size} 个音频文件 | 存储: ${formatSize(list.sumOf { it.fileSize })}"
            textSize = 14f
            setTextColor(0xFF888888.toInt())
            setPadding(0, 8, 0, 16)
        }
        layout.addView(stats)
        
        // 操作按钮行
        val btnRow = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 16)
        }
        
        // 刷新按钮
        val refreshBtn = android.widget.Button(context).apply {
            text = "🔄 刷新"
            setOnClickListener {
                PanelUtils.getAudioList()
                updateList(layout)
            }
        }
        btnRow.addView(refreshBtn)
        
        // 清理缓存按钮
        val cleanBtn = android.widget.Button(context).apply {
            text = "🧹 清理"
            setOnClickListener {
                PanelUtils.cleanExpiredCache()
                updateList(layout)
            }
        }
        btnRow.addView(cleanBtn)
        
        // 关闭按钮
        val closeBtn = android.widget.Button(context).apply {
            text = "✕ 关闭"
            setOnClickListener { dismiss() }
        }
        btnRow.addView(closeBtn)
        
        layout.addView(btnRow)
        
        // 音频列表
        val scrollView = android.widget.ScrollView(context)
        val listContainer = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        
        updateList(layout, listContainer)
        
        scrollView.addView(listContainer)
        layout.addView(scrollView)
        
        return layout
    }
    
    private fun updateList(parent: android.widget.LinearLayout, container: android.widget.LinearLayout? = null) {
        val listContainer = container ?: run {
            // 获取或创建列表容器
            val scrollView = parent.getChildAt(3) as? android.widget.ScrollView
            val container = scrollView?.getChildAt(0) as? android.widget.LinearLayout
            if (container == null) {
                val newContainer = android.widget.LinearLayout(parent.context).apply {
                    orientation = android.widget.LinearLayout.VERTICAL
                }
                parent.addView(android.widget.ScrollView(parent.context).apply {
                    addView(newContainer)
                })
                return updateList(parent, newContainer)
            }
            container
        }
        
        listContainer.removeAllViews()
        
        val audioList = PanelUtils.getAudioList()
        if (audioList.isEmpty()) {
            val emptyView = android.widget.TextView(parent.context).apply {
                text = "暂无音频文件\n长按表情按钮或语音消息保存音频"
                textSize = 16f
                setTextColor(0xFF999999.toInt())
                gravity = android.view.Gravity.CENTER
                setPadding(0, 100, 0, 100)
            }
            listContainer.addView(emptyView)
            return
        }
        
        audioList.forEach { audioInfo ->
            val itemView = createAudioItemView(parent.context, audioInfo)
            listContainer.addView(itemView)
        }
    }
    
    private fun createAudioItemView(context: Context, audioInfo: PanelUtils.AudioInfo): android.widget.LinearLayout {
        return android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            setPadding(16, 16, 16, 16)
            val params = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 0, 0, 8)
            layoutParams = params
            setBackgroundColor(0xFFF5F5F5.toInt())
            
            // 音频信息
            val infoLayout = android.widget.LinearLayout(context).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    0,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
            
            infoLayout.addView(android.widget.TextView(context).apply {
                text = audioInfo.title
                textSize = 16f
                setTextColor(0xFF333333.toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            
            infoLayout.addView(android.widget.TextView(context).apply {
                text = "${formatDuration(audioInfo.duration)} | ${formatSize(audioInfo.fileSize)} | ${audioInfo.format}"
                textSize = 12f
                setTextColor(0xFF888888.toInt())
            })
            
            addView(infoLayout)
            
            // 播放按钮
            val playBtn = android.widget.Button(context).apply {
                text = "▶"
                setOnClickListener {
                    val filePath = File(Env.app_path, audioInfo.title + ".${audioInfo.format.split("/").lastOrNull() ?: "mp3"}").absolutePath
                    PanelUtils.playAudio(filePath) {
                        text = "▶"
                    }
                    text = "⏹"
                }
            }
            addView(playBtn)
            
            // 删除按钮
            val deleteBtn = android.widget.Button(context).apply {
                text = "✕"
                setTextColor(0xFFFF0000.toInt())
                setOnClickListener {
                    val fileName = audioInfo.title + ".${audioInfo.format.split("/").lastOrNull() ?: "mp3"}"
                    if (PanelUtils.deleteAudio(fileName)) {
                        updateList(parent as android.widget.LinearLayout)
                    }
                }
            }
            addView(deleteBtn)
        }
    }
    
    private fun formatSize(size: Long): String {
        return when {
            size < 1024 -> "${size}B"
            size < 1024 * 1024 -> "${size / 1024}KB"
            size < 1024 * 1024 * 1024 -> "${size / (1024 * 1024)}MB"
            else -> "${size / (1024 * 1024 * 1024)}GB"
        }
    }
    
    private fun formatDuration(duration: Long): String {
        val seconds = duration / 1000
        val minutes = seconds / 60
        val remainingSeconds = seconds % 60
        return String.format("%02d:%02d", minutes, remainingSeconds)
    }
}