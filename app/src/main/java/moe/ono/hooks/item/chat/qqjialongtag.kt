package moe.ono.hooks.item.chat.jialong

import com.tencent.qqnt.kernel.nativeinterface.AdelieMsgAttr
import com.tencent.qqnt.kernel.nativeinterface.FeedBackStateInfo
import com.tencent.qqnt.kernel.nativeinterface.GroupDragonLadderAttr
import com.tencent.qqnt.kernel.nativeinterface.GroupHonor
import com.tencent.qqnt.kernel.nativeinterface.KingHonor
import com.tencent.qqnt.kernel.nativeinterface.LongMsgAttr
import com.tencent.qqnt.kernel.nativeinterface.MemoryStateMsgInfo
import com.tencent.qqnt.kernel.nativeinterface.MsgAttributeInfo
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import com.tencent.qqnt.kernel.nativeinterface.PublicAccountAttrs
import com.tencent.qqnt.kernel.nativeinterface.QQConnectAttr
import com.tencent.qqnt.kernel.nativeinterface.RobotMsgExt
import com.tencent.qqnt.kernel.nativeinterface.SendMsgRspTransSvrInfoAttr
import com.tencent.qqnt.kernel.nativeinterface.SharedMsgInfo
import com.tencent.qqnt.kernel.nativeinterface.TempChatGameSession
import com.tencent.qqnt.kernel.nativeinterface.UinInfoAttr
import com.tencent.qqnt.kernel.nativeinterface.VASAIOPersonalElement
import com.tencent.qqnt.kernel.nativeinterface.VASMsgElement
import com.tencent.qqnt.kernel.nativeinterface.ZPlanMsgElement
import de.robv.android.xposed.XC_MethodHook
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQSendMsgListener
import moe.ono.reflex.FieldUtils

@HookItem(path = "聊天与消息/消息自动加接龙 TAG")
class MessageAutoAddDragonTag : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add { param: XC_MethodHook.MethodHookParam, elems: ArrayList<MsgElement>, map: HashMap<Int, Any?> ->
            if (!this.configIsEnable()) return@add

            if (elems.size == 1 && elems[0].faceElement != null && elems[0].faceElement.faceType == 3) {
                return@add
            }

            val msgAttributeInfo = MsgAttributeInfo(
                21, 0L, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null
            )

            val groupDragonLadderAttr = GroupDragonLadderAttr()

            FieldUtils.create(groupDragonLadderAttr)
                .fieldName("dragonLadderId")
                .setFirst(groupDragonLadderAttr, 98566L)

            FieldUtils.create(msgAttributeInfo)
                .fieldName("groupDragonLadder")
                .setFirst(msgAttributeInfo, groupDragonLadderAttr)

            map[21] = msgAttributeInfo
        }
    }
}