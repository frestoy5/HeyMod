package moe.ono.hooks.item.chat

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQSendMsgListener

@HookItem(path = "聊天与消息/图片自动加 Ai Tag", description = "发送单图时自动添加 AI 标签")
class ImageAutoAddAiTag : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add { _, elems ->
            if (this.configIsEnable()) {
                if (elems.size == 1 && elems[0].picElement != null) {
                    val picElement = elems[0].picElement
                    picElement?.picSubType = 14
                    picElement?.templateID = 11
                }
            }
        }
    }
}
