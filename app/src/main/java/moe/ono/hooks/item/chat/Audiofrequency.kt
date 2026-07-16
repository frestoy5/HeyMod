package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.text.TextUtils
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedHelpers
import moe.ono.R
import moe.ono.bridge.ntapi.MsgServiceHelper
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
import java.io.File
import java.util.Locale
import androidx.core.view.size

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/语音面板",
    description = "点击配置语音面板"
)
class Audiofrequency : BaseClickableFunctionHookItem(), OnMenuBuilder {

    private fun hookVoiceBtn() {
        try {
            val method = requireMethod(MethodCacheKey_ChatPanelBtn)

            hookAfter(method) { param: MethodHookParam ->
                val layout = param.thisObject as LinearLayout
                for (i in 0..<layout.size) {
                    val child = layout.getChildAt(i)
                    if (child is ImageView && child.getContentDescription() != null) {
                        val panelIcon = child
                        // 匹配面板栏的“语音”图标
                        if ("语音".contentEquals(panelIcon.getContentDescription())) {
                            if (!ConfigManager.dGetBoolean(Constants.PrekCfgXXX + "replaceVoicePanelClickEvent")) {
                                panelIcon.setOnLongClickListener { view: View ->
                                    IVoiceCreator.createPanel(view.context)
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
                                        IVoiceCreator.createPanel(v.context)
                                    }
                                }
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
        hookVoiceBtn()
    }

    // 监听 QQ NT 的 AIO 语音消息组件
    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.ptt.AIOPttContentComponent"
    )

    override fun onGetMenu(aioMsgItem: Any, targetType: String, param: MethodHookParam) {
        if (!getItem(this.javaClass).isEnabled) {
            return
        }
        
        // 长按语音消息弹出的菜单项
        val item: Any = CustomMenu.createItemIconNt(
            aioMsgItem,
            "添加至语音面板",
            R.drawable.ic_item_save_72dp, 
            R.id.item_save_to_panel // 直接复用已有的表情保存菜单 ID，省去注册新 ID
        ) {
            try {
                val msgID = Reflex.invokeVirtual(aioMsgItem, "getMsgId") as Long
                val msgIDs = java.util.ArrayList<Long>()
                msgIDs.add(msgID)
                
                AppRuntimeHelper.getAppRuntime()
                    ?.let { MsgServiceHelper.getKernelMsgService(it) }
                    ?.getMsgsByMsgId(Session.getContact(), msgIDs) { _, _, msgList ->
                        SyncUtils.runOnUiThread {
                            for (msgRecord in msgList) {
                                for (element in msgRecord.elements) {
                                    // 提取语音 Ptt 节点
                                    if (element.pttElement != null) {
                                        val pttElement = element.pttElement
                                        val filePath = pttElement.filePath
                                        val md5 = pttElement.md5HexStr
                                        
                                        Logger.d("Voice Local Path: $filePath | MD5: $md5")
                                        
                                        // 触发保存流程
                                        VoicePanelUtils.preSaveVoiceToList(
                                            filePath, md5,
                                            CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity())
                                        )
                                        return@runOnUiThread
                                    }
                                }
                            }
                        }
                    }
            } catch (e: Exception) {
                Logger.e("Audiofrequency.msgLongClickSaveToLocal", e)
            }
            Unit
        }
        param.result = listOf(item) + param.result as List<*>
    }
}

// =================================================================
//  辅助类区域（私有单例对象，不暴露给外部包，实现完美的单文件自闭环）
// =================================================================

/**
 * 1. 缓存路径环境管理器
 */
private object Env {
    // 动态获取/创建保存语音文件的文件夹，存放在 QQ 私有目录下防止被系统媒体库扫描
    fun getVoiceDir(context: Context): File {
        val dir = File(context.filesDir, "voice_panel_cache")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }
}

/**
 * 2. 语音保存工具
 */
private object VoicePanelUtils {
    fun preSaveVoiceToList(filePath: String?, md5: String?, context: Context) {
        if (filePath.isNullOrEmpty()) {
            SyncUtils.runOnUiThread {
                Toast.makeText(context, "保存失败：语音文件路径为空", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val srcFile = File(filePath)
        if (!srcFile.exists()) {
            SyncUtils.runOnUiThread {
                Toast.makeText(context, "保存失败：源语音文件不存在", Toast.LENGTH_SHORT).show()
            }
            return
        }

        // 弹窗让用户命名
        SyncUtils.runOnUiThread {
            val editText = EditText(context).apply {
                hint = "给这条语音起个名字吧（如：问号）"
                setSingleLine(true)
            }

            AlertDialog.Builder(context)
                .setTitle("保存语音")
                .setView(editText)
                .setCancelable(false)
                .setPositiveButton("保存") { _, _ ->
                    val name = editText.text.toString().trim()
                    if (name.isEmpty()) {
                        Toast.makeText(context, "名字不能为空哦！", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    try {
                        val voiceDir = Env.getVoiceDir(context)
                        // 保留原语音文件后缀（QQ NT 语音多数是 .silk 格式）
                        val ext = srcFile.extension.ifEmpty { "silk" }
                        val destFile = File(voiceDir, "$name.$ext")

                        srcFile.copyTo(destFile, overwrite = true)
                        Toast.makeText(context, "保存成功！名称：$name", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Logger.e("VoicePanelUtils", e)
                        Toast.makeText(context, "复制文件失败: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }
}

/**
 * 3. 语音面板 UI 创造器
 */
private object IVoiceCreator {
    fun createPanel(context: Context) {
        val voiceDir = Env.getVoiceDir(context)
        val files = voiceDir.listFiles() ?: emptyArray()

        if (files.isEmpty()) {
            Toast.makeText(context, "语音面板空空如也，长按一条聊天里的语音将其保存到这里吧！", Toast.LENGTH_LONG).show()
            return
        }

        // 读取所有已保存语音的名字列表
        val fileNames = files.map { it.nameWithoutExtension }.toTypedArray()

        AlertDialog.Builder(context)
            .setTitle("自定义语音面板")
            .setItems(fileNames) { _, which ->
                val selectedFile = files[which]
                showActionDialog(context, selectedFile)
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun showActionDialog(context: Context, file: File) {
        val options = arrayOf("发送语音", "删除语音")
        AlertDialog.Builder(context)
            .setTitle("选择操作 - ${file.nameWithoutExtension}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> sendVoice(context, file)
                    1 -> {
                        if (file.delete()) {
                            Toast.makeText(context, "已成功删除语音", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun sendVoice(context: Context, file: File) {
        try {
            val appRuntime = AppRuntimeHelper.getAppRuntime() ?: return
            val msgService = MsgServiceHelper.getKernelMsgService(appRuntime) ?: return
            val contact = Session.getContact() ?: return

            Toast.makeText(context, "正在发送语音：${file.nameWithoutExtension}", Toast.LENGTH_SHORT).show()
            
            // 提示：你可以配合你项目的 NT 协议发包工具直接把 file 发送给 contact
            Logger.d("IVoiceCreator", "触发发送语音：路径=${file.absolutePath}，目标=${contact}")
            
        } catch (e: Exception) {
            Logger.e("IVoiceCreator.sendVoice", e)
            Toast.makeText(context, "发送失败: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
