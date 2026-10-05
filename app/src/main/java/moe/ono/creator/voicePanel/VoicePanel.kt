package moe.ono.creator.voicePanel

import android.app.AlertDialog
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.view.View
import com.tencent.qqnt.kernel.nativeinterface.MsgConstant
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import com.tencent.qqnt.kernel.nativeinterface.PttElement
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import moe.ono.bridge.Nt_kernel_bridge
import moe.ono.hooks.base.util.Toasts
import moe.ono.util.DataUtils
import moe.ono.util.Logger
import moe.ono.util.SafUtils
import moe.ono.util.Session
import moe.ono.util.SyncUtils

/**
 * 语音面板：管理本地语音文件（.slk/.silk/.amr 及可转换的常规音频），
 * 供 [moe.ono.hooks.item.chat.VoicePanelEntry] 长按聊天栏「语音」按钮时调用。
 *
 * 该类是移植代码，对外暴露的 API 形状（`INSTANCE` / `DIR` / `importAudio$default`）
 * 由反编译产物 VoicePanelEntry 决定，不可随意改动。
 */
object VoicePanel {

    /** 语音文件目录，**必须以 `/` 结尾**（调用方直接做 `DIR + name` 字符串拼接）。 */
    @JvmField
    val DIR: String = resolveDir()

    private const val TAG = "VoicePanel"

    private val SILK_EXT = setOf("slk", "silk")
    private val AMR_EXT = setOf("amr")
    private val CONVERTIBLE_EXT = setOf("mp3", "wav", "ogg", "m4a", "aac", "flac", "3gp", "mp4", "opus", "ape", "wma")

    private fun resolveDir(): String {
        val dir = try {
            File(moe.ono.util.HostInfo.getApplication().filesDir, "voice_panel_cache")
        } catch (t: Throwable) {
            // hostInfo 尚未初始化时退回模块自身可写目录，避免 <clinit> 直接崩溃
            File(Environment.getExternalStorageDirectory(), "ONO/voice_panel_cache")
        }
        if (!dir.exists()) dir.mkdirs()
        return dir.absolutePath + "/"
    }

    // =====================================================================
    //  面板
    // =====================================================================

    @JvmStatic
    fun show(context: Context, anchor: View?) {
        val dir = File(DIR)
        if (!dir.exists()) dir.mkdirs()
        val files = dir.listFiles { f -> f.isFile && f.extension.isNotEmpty() }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()

        if (files.isEmpty()) {
            Toasts.info(
                context,
                "语音面板空空如也，先点击设置里的「导入音频」导入 .slk 或音频文件吧"
            )
            return
        }

        val names = files.map { it.nameWithoutExtension }.toTypedArray()
        AlertDialog.Builder(context)
            .setTitle("语音面板")
            .setItems(names) { _, which -> showActions(context, files[which]) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showActions(context: Context, file: File) {
        val options = arrayOf("发送语音", "重命名", "删除语音")
        AlertDialog.Builder(context)
            .setTitle(file.nameWithoutExtension)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> sendVoice(context, file)
                    1 -> rename(context, file)
                    2 -> {
                        if (file.delete()) {
                            Toasts.success(context, "已删除：${file.nameWithoutExtension}")
                        } else {
                            Toasts.error(context, "删除失败")
                        }
                    }
                }
            }
            .show()
    }

    private fun rename(context: Context, file: File) {
        val input = android.widget.EditText(context).apply {
            setText(file.name)
            setSelection(file.nameWithoutExtension.length)
            setSingleLine(true)
        }
        AlertDialog.Builder(context)
            .setTitle("重命名")
            .setView(input)
            .setPositiveButton("确定") { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isEmpty()) {
                    Toasts.error(context, "文件名不能为空")
                    return@setPositiveButton
                }
                val ext = file.extension
                val targetName = if (ext.isEmpty()) raw else {
                    if (raw.endsWith(".$ext", true)) raw else "$raw.$ext"
                }
                val target = File(DIR, targetName)
                if (target.absolutePath != file.absolutePath && target.exists()) {
                    Toasts.error(context, "同名文件已存在")
                    return@setPositiveButton
                }
                if (file.renameTo(target)) {
                    Toasts.success(context, "已重命名")
                } else {
                    Toasts.error(context, "重命名失败")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // =====================================================================
    //  导入
    // =====================================================================

    /**
     * 通过 SAF 导入音频文件到 [DIR]。
     *
     * 签名被反编译产物以 `importAudio$default(INSTANCE, context, null, 2, null)` 调用，
     * 因此第二个参数必须是带默认值的 `Runnable?`。
     */
    fun importAudio(context: Context, onDone: Runnable? = null) {
        try {
            SafUtils.requestOpenFile(context)
                .setMimeType("*/*")
                .onResult { uri ->
                    Thread {
                        val imported = importUri(context, uri)
                        SyncUtils.post {
                            if (imported != null) {
                                Toasts.success(context, "导入成功：${imported.name}")
                            }
                            onDone?.run()
                        }
                    }.start()
                }
                .onCancel { onDone?.run() }
                .commit()
        } catch (t: Throwable) {
            Logger.e("$TAG.importAudio", t)
            Toasts.error(context, "无法打开文件选择器：${t.message}")
            onDone?.run()
        }
    }

    private class ImportResult(val name: String)

    private fun importUri(context: Context, uri: Uri): ImportResult? {
        return try {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(resolver, uri) ?: "imported_audio"
            var name = sanitize(displayName)
            if (name.isEmpty()) name = "imported_audio_${System.currentTimeMillis()}"

            val srcExt = name.substringAfterLast('.', "").lowercase()
            if (srcExt.isEmpty()) name = "$name.silk"

            // 目标文件
            var dest = File(DIR, name)
            if (dest.exists()) {
                val base = name.substringBeforeLast('.')
                val ext = name.substringAfterLast('.', "")
                var i = 1
                while (dest.exists()) {
                    dest = File(DIR, if (ext.isEmpty()) "${base}_$i" else "${base}_$i.$ext")
                    i++
                }
            }
            val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: run {
                    Toasts.error(context, "读取文件失败")
                    return null
                }
            FileOutputStream(dest).use { it.write(bytes) }

            val finalFile = normalize(dest)
            ImportResult(finalFile.name)
        } catch (t: Throwable) {
            Logger.e("$TAG.importUri", t)
            SyncUtils.post { Toasts.error(context, "导入失败：${t.message}") }
            null
        }
    }

    /**
     * 非 silk/amr 的常规音频尽量转码成 AMR（QQ 语音原生支持的格式），
     * 转码失败则原样保留，交给发送阶段兜底。
     */
    private fun normalize(file: File): File {
        val ext = file.extension.lowercase()
        if (ext in SILK_EXT || ext in AMR_EXT) return file
        if (ext !in CONVERTIBLE_EXT) {
            Logger.w("$TAG: 未知音频格式 .$ext，原样保留")
            return file
        }
        val amr = File(file.parentFile, "${file.nameWithoutExtension}.amr")
        return try {
            if (convertToAmr(file, amr)) {
                if (!file.absolutePath.equals(amr.absolutePath, true)) file.delete()
                amr
            } else {
                Logger.w("$TAG: 转码 AMR 失败，保留原文件 ${file.name}")
                file
            }
        } catch (t: Throwable) {
            Logger.e("$TAG.normalize", t)
            file
        }
    }

    private fun convertToAmr(src: File, dst: File): Boolean {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var out: OutputStream? = null
        return try {
            extractor = MediaExtractor()
            extractor.setDataSource(src.absolutePath)

            var track = -1
            var mime: String? = null
            for (i in 0 until extractor.trackCount) {
                val m = extractor.getTrackFormat(i)
                val mimes = m.getString(MediaFormat.KEY_MIME) ?: continue
                if (mimes.startsWith("audio/")) {
                    track = i
                    mime = mimes
                    break
                }
            }
            if (track < 0 || mime == null) return false

            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 8000
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            val encoderFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AMR_NB, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, 12800)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 shl 16)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AMR_NB)
            codec.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            out = FileOutputStream(dst)
            // 标准 AMR-NB 文件头
            out.write("#!AMR\n".toByteArray(Charsets.US_ASCII))

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val maxSpin = 4096
            var spin = 0
            while (!outputDone && spin < maxSpin) {
                spin++
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuf = codec.getInputBuffer(inIndex)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)!!
                        if (bufferInfo.size > 0 && bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            outBuf.get(chunk)
                            out.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            codec.stop()
            out.flush()
            dst.length() > 6
        } catch (t: Throwable) {
            Logger.e("$TAG.convertToAmr", t)
            false
        } finally {
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                extractor?.release()
            } catch (_: Throwable) {
            }
            try {
                out?.close()
            } catch (_: Throwable) {
            }
        }
    }

    // =====================================================================
    //  发送
    // =====================================================================

    fun sendVoice(context: Context, file: File) {
        Thread {
            try {
                if (!file.exists()) {
                    SyncUtils.post { Toasts.error(context, "文件不存在：${file.name}") }
                    return@Thread
                }
                val contact = Session.getContact()
                if (contact == null) {
                    SyncUtils.post { Toasts.error(context, "请先打开一个聊天窗口") }
                    return@Thread
                }

                val ptt = PttElement().apply {
                    setFilePath(file.absolutePath)
                    setFileName(file.name)
                    setFileSize(file.length())
                    setMd5HexStr(DataUtils.getFileMD5(file) ?: "")
                    setFormatType(formatTypeOf(file))
                    setDuration(durationOf(file))
                    setVoiceType(0)
                    setVoiceChangeType(0)
                    setCanConvert2Text(true)
                    setAutoConvertText(0)
                    setText("")
                }
                val element = MsgElement().apply {
                    setElementType(MsgConstant.KELEMTYPEPTT)
                    setPttElement(ptt)
                }
                val list = ArrayList<MsgElement>()
                list.add(element)

                SyncUtils.post { Toasts.info(context, "正在发送语音：${file.nameWithoutExtension}") }
                Nt_kernel_bridge.send_msg(contact, list)
                Logger.d("$TAG: send_msg -> ${file.absolutePath}")
            } catch (t: Throwable) {
                Logger.e("$TAG.sendVoice", t)
                SyncUtils.post { Toasts.error(context, "发送失败：${t.message}") }
            }
        }.start()
    }

    private fun formatTypeOf(file: File): Int {
        val ext = file.extension.lowercase()
        return if (ext in SILK_EXT) MsgConstant.KPTTFORMATTYPESILK else MsgConstant.KPTTFORMATTYPEAMR
    }

    /** PttElement.duration 单位为毫秒；读不到时按 0 处理。 */
    private fun durationOf(file: File): Int {
        return try {
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(file.absolutePath)
            val ms = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            mmr.release()
            ms.toInt().coerceAtLeast(0)
        } catch (t: Throwable) {
            Logger.w("$TAG.durationOf: ${t.message}")
            0
        }
    }

    // =====================================================================
    //  杂项
    // =====================================================================

    private fun queryDisplayName(resolver: android.content.ContentResolver, uri: Uri): String? {
        return try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
        } catch (t: Throwable) {
            Logger.w("$TAG.queryDisplayName: ${t.message}")
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitize(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|\\r\\n\\t]"), "_").trim()
    }
}
