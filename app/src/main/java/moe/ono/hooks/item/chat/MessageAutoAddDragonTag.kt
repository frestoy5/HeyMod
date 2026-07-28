package moe.awa.hooks.item.chat

import com.tencent.qqnt.kernel.nativeinterface.GroupDragonLadderAttr
import com.tencent.qqnt.kernel.nativeinterface.MsgAttributeInfo
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQSendMsgListener
import moe.ono.reflex.FieldUtils

@HookItem(path = "聊天与消息/消息自动加接龙 TAG")
class MessageAutoAddDragonTag: BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.allListeners.add {_, elems, attributeInfos ->
            if (!this.configIsEnable()) return@add
            if (elems.size == 1 && elems[0].faceElement != null && elems[0].faceElement.faceType == 3) return@add
            val attributeInfo = MsgAttributeInfo(21, 0L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null)
            val groupDragonLadderAttr = GroupDragonLadderAttr()
            FieldUtils.create(groupDragonLadderAttr).fieldName("dragonLadderId").setFirst(groupDragonLadderAttr, 114514L)
            FieldUtils.create(attributeInfo).fieldName("groupDragonLadder").setFirst(attributeInfo, groupDragonLadderAttr)
            attributeInfos[21 as Integer] = attributeInfo
        }
    }
}