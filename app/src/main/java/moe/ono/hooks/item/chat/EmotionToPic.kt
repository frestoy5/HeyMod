package moe.ono.hooks.item.chat

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/聊天/以图片方式打开表情", description = "将表情包作为普通图片打开，方便下载")
class EmotionToPic : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.load("com.tencent.qqnt.aio.adapter.api.impl.RichMediaBrowserApiImpl") ?: return
            val m = MethodUtils.create(cls).methodName("checkIsFavPicAndShowPreview").first()
            hookBefore(m) { param -> param.result = false }
        } catch (e: Exception) {
            Logger.e("EmotionToPic", e)
        }
    }
}