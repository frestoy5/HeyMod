package moe.ono.hooks.item.chat

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.FieldUtils
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/聊天/显示具体消息数量", description = "主页聊天界面显示具体消息数量而非99+")
class ExactMsgCount : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.load("com.tencent.mobileqq.quibadge.QUIBadge") ?: return
            val m = MethodUtils.create(cls).methodName("updateNum").params(Int::class.javaPrimitiveType).first()
            hookAfter(m) { param ->
                val num = param.args[0].toString()
                FieldUtils.create(cls).fieldName("mText").setFirst(param.thisObject, num)
            }
        } catch (e: Exception) {
            Logger.e("ExactMsgCount", e)
        }
    }
}