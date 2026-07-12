package moe.ono.hooks.item.qfun

import android.view.View
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord
import moe.ono.bridge.kernelcompat.ContactCompat
import moe.ono.bridge.ntapi.MsgServiceHelper
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQMessageViewListener
import moe.ono.util.AppRuntimeHelper
import moe.ono.util.Logger

@HookItem(path = "移植功能/净化/移除表情回应提示", description = "移除所有表情回应的灰字提示")
class RemoveEmoReplyTip : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        QQMessageViewListener.addMessageViewUpdateListener(this, object : QQMessageViewListener.OnChatViewUpdateListener {
            @Suppress("UNCHECKED_CAST")
            override fun onViewUpdateAfter(msgItemView: View, msgRecordObj: Any) {
                try {
                    val msgRecord = msgRecordObj as MsgRecord
                    val elements = msgRecord.elements ?: return
                    if (elements.isEmpty()) return
                    val grayTip = elements[0].grayTipElement ?: return
                    
                    // 获取 xmlElement 并安全转换为 String
                    val xmlObj = grayTip.xmlElement
                    val xmlStr = when (xmlObj) {
                        is ByteArray -> String(xmlObj, Charsets.UTF_8)
                        is Iterable<*> -> {
                            // 处理 ArrayList<Byte> 的情况
                            val bytes = (xmlObj as Iterable<Byte>).toList().toByteArray()
                            String(bytes, Charsets.UTF_8)
                        }
                        else -> xmlObj?.toString() ?: ""
                    }

                    if (xmlStr.contains("回应了你的")) {
                        val contact = ContactCompat(msgRecord.chatType, msgRecord.peerUid, "")
                        val rawSvc = MsgServiceHelper.getKernelMsgServiceRaw(AppRuntimeHelper.getQQAppInterface())
                        rawSvc?.let {
                            val deleteMethod = it.javaClass.methods.firstOrNull { m -> m.name == "deleteMsg" && m.parameterTypes.size == 3 }
                            val msgIds = arrayListOf(msgRecord.msgId)
                            deleteMethod?.invoke(it, contact.toKernelObject(), msgIds, null)
                        }
                    }
                } catch (e: Exception) {
                    Logger.e("RemoveEmoReplyTip", e)
                }
            }
        })
    }
}