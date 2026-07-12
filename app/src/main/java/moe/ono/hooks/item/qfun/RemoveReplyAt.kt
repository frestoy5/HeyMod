package moe.ono.hooks.item.qfun

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQSendMsgListener

@HookItem(path = "移植功能/聊天/去除回复自动艾特", description = "引用消息时不再自动添加艾特 (通过底层发送拦截快速实现)")
class RemoveReplyAt : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add { _, elems ->
            if (!configIsEnable()) return@add
            
            val hasReply = elems.any { it.replyElement != null }
            if (hasReply) {
                val textElem = elems.firstOrNull { it.textElement != null }?.textElement
                if (textElem != null) {
                    val content = textElem.content ?: ""
                    if (content.startsWith("@") && content.contains(" ")) {
                        textElem.content = content.substringAfter(" ")
                    }
                }
            }
        }
    }
}