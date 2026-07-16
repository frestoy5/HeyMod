package moe.ono.hooks.item.chat

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger
import moe.ono.bridge.kernelcompat.ContactCompat
import moe.ono.bridge.ntapi.MsgServiceHelper
import moe.ono.util.AppRuntimeHelper
import java.lang.reflect.Method

@HookItem(path = "移植功能/聊天/移除表情回应提示", description = "硬核拦截：彻底移除所有表情回应的灰字提示")
class RemoveEmoReplyTip : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.loadClass("com.tencent.mobileqq.aio.msglist.holder.component.graptips.common.CommonGrayTipsComponent")
            val handleUIState = MethodUtils.create(cls)
                .returnType(Void.TYPE)
                .params(Int::class.javaPrimitiveType, Initiator.load("com.tencent.mobileqq.aio.msg.AIOMsgItem"), List::class.java)
                .first()

            hookAfter(handleUIState) { param ->
                val aioMsgItem = param.args[1]
                val msgRecord = aioMsgItem.javaClass.getMethod("getMsgRecord").invoke(aioMsgItem) as com.tencent.qqnt.kernel.nativeinterface.MsgRecord
                val grayTip = msgRecord.elements?.firstOrNull()?.grayTipElement ?: return@hookAfter
                
                val xmlObj = grayTip.xmlElement
                val xmlStr = when (xmlObj) {
                    is ByteArray -> String(xmlObj, Charsets.UTF_8)
                    is Iterable<*> -> {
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
                        deleteMethod?.invoke(it, contact.toKernelObject(), arrayListOf(msgRecord.msgId), null)
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("RemoveEmoReplyTip", e)
        }
    }
}