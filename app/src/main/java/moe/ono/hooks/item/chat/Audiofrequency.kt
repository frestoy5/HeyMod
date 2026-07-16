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
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.constants.Constants.MethodCacheKey_ChatPanelBtn
import moe.ono.creator.voicePanel.Env
import moe.ono.creator.voicePanel.IVoiceCreator
import moe.ono.creator.voicePanel.VoicePanelUtils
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

    // 将目标修改为 QQ NT 的语音消息组件
    override val targetTypes = arrayOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.ptt.AIOPttContentComponent"
    )

    override fun onGetMenu(aioMsgItem: Any, targetType: String, param: MethodHookParam) {
        if (!getItem(this.javaClass).isEnabled) {
            return
        }
        
        // 创建长按菜单项：保存到语音面板
        val item: Any = CustomMenu.createItemIconNt(
            aioMsgItem,
            "添加至语音面板",
            R.drawable.ic_item_save_72dp, // 提示：你可以换成专门的语音图标 ID
            R.id.item_save_to_voice_panel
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
                                    // 提取语音消息节点
                                    if (element.pttElement != null) {
                                        val pttElement = element.pttElement
                                        val filePath = pttElement.filePath
                                        val md5 = pttElement.md5HexStr
                                        
                                        Logger.d("Voice Local Path: $filePath | MD5: $md5")
                                        
                                        // 调用语音面板的保存逻辑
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
                Logger.e("VoicePanelEntryHooker.msgLongClickSaveToLocal", e)
            }
            Unit
        }
        param.result = listOf(item) + param.result as List<*>
    }
}
