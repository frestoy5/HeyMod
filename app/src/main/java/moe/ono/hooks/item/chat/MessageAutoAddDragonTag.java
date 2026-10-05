package moe.ono.hooks.item.chat;

import com.tencent.qqnt.kernel.nativeinterface.AdelieMsgAttr;
import com.tencent.qqnt.kernel.nativeinterface.FeedBackStateInfo;
import com.tencent.qqnt.kernel.nativeinterface.GroupDragonLadderAttr;
import com.tencent.qqnt.kernel.nativeinterface.GroupHonor;
import com.tencent.qqnt.kernel.nativeinterface.KingHonor;
import com.tencent.qqnt.kernel.nativeinterface.LongMsgAttr;
import com.tencent.qqnt.kernel.nativeinterface.MemoryStateMsgInfo;
import com.tencent.qqnt.kernel.nativeinterface.MsgAttributeInfo;
import com.tencent.qqnt.kernel.nativeinterface.MsgElement;
import com.tencent.qqnt.kernel.nativeinterface.PublicAccountAttrs;
import com.tencent.qqnt.kernel.nativeinterface.QQConnectAttr;
import com.tencent.qqnt.kernel.nativeinterface.RobotMsgExt;
import com.tencent.qqnt.kernel.nativeinterface.SendMsgRspTransSvrInfoAttr;
import com.tencent.qqnt.kernel.nativeinterface.SharedMsgInfo;
import com.tencent.qqnt.kernel.nativeinterface.TempChatGameSession;
import com.tencent.qqnt.kernel.nativeinterface.UinInfoAttr;
import com.tencent.qqnt.kernel.nativeinterface.VASAIOPersonalElement;
import com.tencent.qqnt.kernel.nativeinterface.VASMsgElement;
import com.tencent.qqnt.kernel.nativeinterface.ZPlanMsgElement;
import de.robv.android.xposed.XC_MethodHook;
import java.util.ArrayList;
import java.util.HashMap;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.QQSendMsgListener;
import moe.ono.reflex.FieldUtils;

/* JADX INFO: compiled from: MessageAutoAddDragonTag.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(path = "聊天与消息/消息自动加接龙 TAG")
public final class MessageAutoAddDragonTag extends BaseSwitchFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        QQSendMsgListener.Companion.getListeners().add(new Function2() { // from class: moe.ono.hooks.item.chat.MessageAutoAddDragonTag$$ExternalSyntheticLambda0
            @Override // kotlin.jvm.functions.Function2
            public final Object invoke(Object obj, Object obj2) {
                return MessageAutoAddDragonTag.entry$lambda$0(MessageAutoAddDragonTag.this, (XC_MethodHook.MethodHookParam) obj, (ArrayList) obj2);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final Unit entry$lambda$0(MessageAutoAddDragonTag messageAutoAddDragonTag, XC_MethodHook.MethodHookParam methodHookParam, ArrayList arrayList) {
        if (!messageAutoAddDragonTag.configIsEnable()) {
            return Unit.INSTANCE;
        }
        if (arrayList.size() == 1 && ((MsgElement) arrayList.get(0)).getFaceElement() != null && ((MsgElement) arrayList.get(0)).getFaceElement().getFaceType() == 3) {
            return Unit.INSTANCE;
        }
        // sendMsg(..., args[2]=elements, args[3]=HashMap<Integer, MsgAttributeInfo>, ...)
        Object attrArg = methodHookParam.args[3];
        HashMap map = attrArg instanceof HashMap ? (HashMap) attrArg : new HashMap();
        if (!(attrArg instanceof HashMap)) {
            methodHookParam.args[3] = map;
        }
        MsgAttributeInfo msgAttributeInfo = new MsgAttributeInfo(21, 0L, (VASMsgElement) null, (VASAIOPersonalElement) null, (GroupHonor) null, (KingHonor) null, (PublicAccountAttrs) null, (SharedMsgInfo) null, (TempChatGameSession) null, (UinInfoAttr) null, (LongMsgAttr) null, (RobotMsgExt) null, (ZPlanMsgElement) null, (QQConnectAttr) null, (HashMap) null, (SendMsgRspTransSvrInfoAttr) null, (AdelieMsgAttr) null, (FeedBackStateInfo) null, (MemoryStateMsgInfo) null);
        GroupDragonLadderAttr groupDragonLadderAttr = new GroupDragonLadderAttr();
        FieldUtils.create(groupDragonLadderAttr).fieldName("dragonLadderId").setFirst(groupDragonLadderAttr, 114514L);
        FieldUtils.create(msgAttributeInfo).fieldName("groupDragonLadder").setFirst(msgAttributeInfo, groupDragonLadderAttr);
        map.put(21, msgAttributeInfo);
        return Unit.INSTANCE;
    }
}
