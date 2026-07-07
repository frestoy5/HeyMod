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
import java.io.FileOutputStream
import java.net.URL

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/语音面板",
    description = "点击配置语音面板"
)
class VoicePanelEntry : BaseClickableFunctionHookItem(), OnMenuBuilder {
    private fun hookVoiceBtn() {
        try {
            val method = requireMethod(MethodCacheKey_ChatPanelBtn)

            hookAfter(method) { param: MethodHookParam ->
                val layout = param.thisObject as LinearLayout
                for (i in 0..<layout.size) {
                    val child = layout.getChildAt(i)
                    if (child is ImageView && child.getContentDescription() != null) {
                        val panelIcon = child
                        // 改为匹配语音按钮
                        if ("语音".contentEquals(panelIcon.getContentDescription()) || 
                            "录音".contentEquals(panelIcon.getContentDescription())) {
                            if (!ConfigManager.dGetBoolean(Constants.PrekCfgXXX + "replaceVoicePanelClickEvent")) {
                                panelIcon.setOnLongClickListener { view: View ->
                                    ICreator.createPanel(view.context)
                                    true
                                }
                            } else {
                                val listenerInfo = XposedHelpers.callMethod(panelIcon, "getListenerInfo")
                                if (listenerInfo != null) {
                                    val oldClick = XposedHelpers.getObjectField(listenerInfo, "mOnClickListener")
                                            as? View.OnClickListener

                                    oldClick?.let {
                                        panelIcon.setOnLongClickListener { v ->
                                            it.onClick(v)
                                            true
                                        }
                                    }

                                    panelIcon.setOnClickListener { v ->
                                        ICreator.createPanel(v.context)
                                    }
                                }
                            }
                        }
                    }
                }
                val imageView = param.result as ImageView
            }
        } catch (e: NoSuchMethodException) {
            Logger.e(this.itemName, e)
        }
    }

    override fun entry(classLoader: ClassLoader) {
        hookVoiceBtn()
    }

    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.pic.AIOPicContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.mix.AIOMixContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.marketface.AIOMarketFaceComponent",
        // 添加语音消息组件
        "com.tencent.mobileqq.aio.msglist.holder.component.voice.AIOVoiceContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.audio.AIOAudioContentComponent"
    )

    override fun onGetMenu(aioMsgItem: Any, targetType: String, param: MethodHookParam) {
        if (!getItem(this.javaClass).isEnabled) {
            return
        }
        
        // 检查是否为语音消息
        if (!isVoiceMessage(aioMsgItem)) {
            return
        }
        
        val item: Any = CustomMenu.createItemIconNt(
            aioMsgItem,
            "保存语音",
            R.drawable.ic_item_save_72dp,
            R.id.item_save_to_voice_panel
        ) {
            saveVoiceMessage(aioMsgItem)
            Unit
        }
        param.result = listOf(item) + param.result as List<*>
    }
    
    /**
     * 检查是否为语音消息
     */
    private fun isVoiceMessage(aioMsgItem: Any): Boolean {
        try {
            val msgID = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
            val contact = Session.getContact()
            val msgIDs = arrayListOf(msgID)
            
            var isVoice = false
            AppRuntimeHelper.getAppRuntime()?.let {
                MsgServiceHelper.getKernelMsgService(it)
            }?.getMsgsByMsgId(contact, msgIDs) { _, _, msgList ->
                for (msgRecord in msgList) {
                    for (element in msgRecord.elements) {
                        // 检查是否有语音元素
                        if (element.audioElement != null || 
                            element.voiceElement != null ||
                            element.pttElement != null) {
                            isVoice = true
                            break
                        }
                    }
                    if (isVoice) break
                }
            }
            return isVoice
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.isVoiceMessage", e)
            return false
        }
    }
    
    /**
     * 保存语音消息
     */
    private fun saveVoiceMessage(aioMsgItem: Any) {
        try {
            val msgID = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
            val contact = Session.getContact()
            val msgIDs = arrayListOf(msgID)
            
            AppRuntimeHelper.getAppRuntime()?.let {
                MsgServiceHelper.getKernelMsgService(it)
            }?.getMsgsByMsgId(contact, msgIDs) { _, _, msgList ->
                SyncUtils.runOnUiThread {
                    for (msgRecord in msgList) {
                        for (element in msgRecord.elements) {
                            // 提取语音信息并保存
                            when {
                                element.audioElement != null -> {
                                    saveAudioElement(element.audioElement, msgRecord)
                                }
                                element.voiceElement != null -> {
                                    saveVoiceElement(element.voiceElement, msgRecord)
                                }
                                element.pttElement != null -> {
                                    savePttElement(element.pttElement, msgRecord)
                                }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.saveVoiceMessage", e)
        }
    }
    
    /**
     * 保存音频元素
     */
    private fun saveAudioElement(audioElement: Any, msgRecord: Any) {
        try {
            val filePath = Reflex.invokeVirtual(audioElement, "getFilePath") as? String
            val fileName = Reflex.invokeVirtual(audioElement, "getFileName") as? String ?: "voice_${System.currentTimeMillis()}.amr"
            
            if (!filePath.isNullOrEmpty()) {
                val sourceFile = File(filePath)
                if (sourceFile.exists()) {
                    val destDir = File(Env.app_path, "Voice")
                    if (!destDir.exists()) {
                        destDir.mkdirs()
                    }
                    val destFile = File(destDir, fileName)
                    sourceFile.copyTo(destFile, overwrite = true)
                    Logger.d("Voice saved to: ${destFile.absolutePath}")
                    showSaveSuccessToast("语音已保存到: ${destFile.absolutePath}")
                } else {
                    // 如果本地文件不存在，尝试下载
                    downloadVoiceFile(audioElement, fileName)
                }
            } else {
                // 尝试从URL下载
                downloadVoiceFile(audioElement, fileName)
            }
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.saveAudioElement", e)
        }
    }
    
    /**
     * 保存语音元素
     */
    private fun saveVoiceElement(voiceElement: Any, msgRecord: Any) {
        try {
            val filePath = Reflex.invokeVirtual(voiceElement, "getFilePath") as? String
            val fileName = Reflex.invokeVirtual(voiceElement, "getFileName") as? String ?: "voice_${System.currentTimeMillis()}.amr"
            
            if (!filePath.isNullOrEmpty()) {
                val sourceFile = File(filePath)
                if (sourceFile.exists()) {
                    val destDir = File(Env.app_path, "Voice")
                    if (!destDir.exists()) {
                        destDir.mkdirs()
                    }
                    val destFile = File(destDir, fileName)
                    sourceFile.copyTo(destFile, overwrite = true)
                    Logger.d("Voice saved to: ${destFile.absolutePath}")
                    showSaveSuccessToast("语音已保存到: ${destFile.absolutePath}")
                } else {
                    downloadVoiceFile(voiceElement, fileName)
                }
            } else {
                downloadVoiceFile(voiceElement, fileName)
            }
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.saveVoiceElement", e)
        }
    }
    
    /**
     * 保存PTT元素
     */
    private fun savePttElement(pttElement: Any, msgRecord: Any) {
        try {
            val filePath = Reflex.invokeVirtual(pttElement, "getFilePath") as? String
            val fileName = Reflex.invokeVirtual(pttElement, "getFileName") as? String ?: "voice_${System.currentTimeMillis()}.amr"
            
            if (!filePath.isNullOrEmpty()) {
                val sourceFile = File(filePath)
                if (sourceFile.exists()) {
                    val destDir = File(Env.app_path, "Voice")
                    if (!destDir.exists()) {
                        destDir.mkdirs()
                    }
                    val destFile = File(destDir, fileName)
                    sourceFile.copyTo(destFile, overwrite = true)
                    Logger.d("Voice saved to: ${destFile.absolutePath}")
                    showSaveSuccessToast("语音已保存到: ${destFile.absolutePath}")
                } else {
                    downloadVoiceFile(pttElement, fileName)
                }
            } else {
                downloadVoiceFile(pttElement, fileName)
            }
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.savePttElement", e)
        }
    }
    
    /**
     * 下载语音文件
     */
    private fun downloadVoiceFile(element: Any, fileName: String) {
        try {
            // 尝试获取语音URL
            val voiceUrl = when {
                Reflex.hasMethod(element, "getUrl") -> Reflex.invokeVirtual(element, "getUrl") as? String
                Reflex.hasMethod(element, "getVoiceUrl") -> Reflex.invokeVirtual(element, "getVoiceUrl") as? String
                Reflex.hasMethod(element, "getDownloadUrl") -> Reflex.invokeVirtual(element, "getDownloadUrl") as? String
                else -> null
            }
            
            if (!voiceUrl.isNullOrEmpty()) {
                val destDir = File(Env.app_path, "Voice")
                if (!destDir.exists()) {
                    destDir.mkdirs()
                }
                val destFile = File(destDir, fileName)
                
                // 在后台线程下载
                Thread {
                    try {
                        val connection = URL(voiceUrl).openConnection()
                        connection.connect()
                        val inputStream = connection.getInputStream()
                        val outputStream = FileOutputStream(destFile)
                        val buffer = ByteArray(4096)
                        var bytesRead: Int
                        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                            outputStream.write(buffer, 0, bytesRead)
                        }
                        outputStream.close()
                        inputStream.close()
                        
                        SyncUtils.runOnUiThread {
                            Logger.d("Voice downloaded to: ${destFile.absolutePath}")
                            showSaveSuccessToast("语音已下载到: ${destFile.absolutePath}")
                        }
                    } catch (e: Exception) {
                        Logger.e("VoicePanelEntry.downloadVoiceFile", e)
                        SyncUtils.runOnUiThread {
                            showSaveErrorToast("下载语音失败: ${e.message}")
                        }
                    }
                }.start()
            } else {
                showSaveErrorToast("无法获取语音文件URL")
            }
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.downloadVoiceFile", e)
            showSaveErrorToast("保存语音失败: ${e.message}")
        }
    }
    
    /**
     * 显示保存成功提示
     */
    private fun showSaveSuccessToast(message: String) {
        try {
            val context = ContextUtils.getCurrentActivity() ?: return
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.showSaveSuccessToast", e)
        }
    }
    
    /**
     * 显示保存失败提示
     */
    private fun showSaveErrorToast(message: String) {
        try {
            val context = ContextUtils.getCurrentActivity() ?: return
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Logger.e("VoicePanelEntry.showSaveErrorToast", e)
        }
    }
}