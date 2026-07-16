package moe.ono.hooks.item.chat

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator

@HookItem(path = "移植功能/聊天/语音消息自动转文本", description = "收到语音消息时自动转换为文字显示")
class AutoSpeechToText : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        val cls = Initiator.load("com.tencent.mobileqq.aio.msglist.holder.component.ptt.AIOPttContentComponent")
        cls?.let {
            val m = MethodUtils.create(it)
                .returnType(Boolean::class.javaPrimitiveType)
                .params(Boolean::class.javaPrimitiveType).first()
            hookBefore(m) { param -> param.result = true }
        }
    }
}