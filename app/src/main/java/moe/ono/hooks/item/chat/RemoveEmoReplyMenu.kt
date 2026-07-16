package moe.ono.hooks.item.chat

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.HostInfo
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/聊天/移除表情回应", description = "移除长按出现的表情回应菜单以及消息下方表情回应")
class RemoveEmoReplyMenu : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls1 = Initiator.load("com.tencent.mobileqq.aio.msglist.holder.component.msgtail.AIOGeneralMsgTailContentComponent")
            cls1?.let {
                val m1 = MethodUtils.create(it)
                    .returnType(Void.TYPE)
                    .params(Int::class.javaPrimitiveType, Initiator.load("com.tencent.mobileqq.aio.msg.AIOMsgItem"), List::class.java)
                    .first()
                hookBefore(m1) { p -> p.result = null }
            }

            val cls2 = Initiator.load("com.tencent.qqnt.aio.api.impl.AIOEmoReplyMenuApiImpl")
            cls2?.let {
                val mName = if (HostInfo.getVersionCode32() >= 9898) "getSeparateEmoReplyMenuView" else "getEmoReplyMenuView"
                val m2 = MethodUtils.create(it).methodName(mName).first()
                hookBefore(m2) { p -> p.result = null }
            }
        } catch (e: Exception) {
            Logger.e("RemoveEmoReplyMenu", e)
        }
    }
}