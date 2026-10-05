package moe.ono.hooks.item.chat;

import com.tencent.qqnt.kernel.nativeinterface.IAddJsonGrayTipMsgCallback;
import de.robv.android.xposed.XC_MethodHook;
import java.util.Iterator;
import java.util.List;
import kotlin.collections.ArraysKt;
import kotlin.collections.CollectionsKt;
import kotlin.jvm.internal.Intrinsics;
import moe.ono.bridge.kernelcompat.ContactCompat;
import moe.ono.bridge.ntapi.NtGrayTipHelper;
import moe.ono.bridge.ntapi.RelationNTUinAndUidApi;
import moe.ono.hooks._core.factory.HookItemFactory;
import moe.ono.util.AppRuntimeHelper;
import moe.ono.util.ContactUtils;
import moe.ono.util.Logger;
import moe.ono.util.SyncUtils;
import top.artmoe.inao.entries.InfoSyncPushOuterClass;
import top.artmoe.inao.entries.InfoSyncPushOuterClass.InfoSyncPush;
import top.artmoe.inao.entries.QQMessageOuterClass;
import top.artmoe.inao.entries.QQMessageOuterClass.QQMessage;

/* JADX INFO: compiled from: HoldRevokeMsg.kt */
/* JADX INFO: loaded from: classes2.dex */
public final class HoldRevokeMessageCorePorted {
    public static final HoldRevokeMessageCorePorted INSTANCE = new HoldRevokeMessageCorePorted();

    private HoldRevokeMessageCorePorted() {
    }

    public final void onInfoSyncPush(InfoSyncPushOuterClass.InfoSyncPush infoSyncPushOuterClass$InfoSyncPush, XC_MethodHook.MethodHookParam methodHookParam) {
        if (((HoldRevokeMsg) HookItemFactory.getItem(HoldRevokeMsg.class)).isEnabled() && infoSyncPushOuterClass$InfoSyncPush.hasSyncRecallContent()) {
            InfoSyncPushOuterClass.InfoSyncPush.SyncRecallOperateInfo syncRecallContent = infoSyncPushOuterClass$InfoSyncPush.getSyncRecallContent();
            InfoSyncPushOuterClass.InfoSyncPush.SyncRecallOperateInfo.Builder builder = (InfoSyncPushOuterClass.InfoSyncPush.SyncRecallOperateInfo.Builder) syncRecallContent.toBuilder();
            boolean z = false;
            int i = 0;
            for (Object obj : syncRecallContent.getSyncInfoBodyList()) {
                int i2 = i + 1;
                if (i < 0) {
                    CollectionsKt.throwIndexOverflow();
                }
                InfoSyncPushOuterClass.InfoSyncPush.SyncRecallOperateInfo.SyncInfoBody syncInfoBody = (InfoSyncPushOuterClass.InfoSyncPush.SyncRecallOperateInfo.SyncInfoBody) obj;
                List<QQMessageOuterClass.QQMessage> msgList = syncInfoBody.getMsgList();
                if (msgList == null || !msgList.isEmpty()) {
                    Iterator<QQMessageOuterClass.QQMessage> it = msgList.iterator();
                    while (it.hasNext()) {
                        QQMessageOuterClass.QQMessage.MessageContentInfo messageContentInfo = ((QQMessageOuterClass.QQMessage) it.next()).getMessageContentInfo();
                        if ((messageContentInfo.getMsgType() == 732 && messageContentInfo.getMsgSubType() == 17) || (messageContentInfo.getMsgType() == 528 && messageContentInfo.getMsgSubType() == 138)) {
                            builder.setSyncInfoBody(i, (InfoSyncPushOuterClass.InfoSyncPush.SyncRecallOperateInfo.SyncInfoBody) ((InfoSyncPushOuterClass.InfoSyncPush.SyncRecallOperateInfo.SyncInfoBody.Builder) syncInfoBody.toBuilder()).clearMsg().build());
                            z = true;
                            break;
                        }
                    }
                }
                i = i2;
            }
            if (z) {
                methodHookParam.args[1] = ((InfoSyncPushOuterClass.InfoSyncPush) ((InfoSyncPushOuterClass.InfoSyncPush.Builder) infoSyncPushOuterClass$InfoSyncPush.toBuilder()).setSyncRecallContent(builder).build()).toByteArray();
            }
        }
    }

    public final void onC2CRecallByMsgPush(byte[] bArr, XC_MethodHook.MethodHookParam methodHookParam) {
        if (((HoldRevokeMsg) HookItemFactory.getItem(HoldRevokeMsg.class)).isEnabled()) {
            try {
                QQMessageOuterClass.QQMessage.MessageBody.C2CRecallOperationInfo.Info info = QQMessageOuterClass.QQMessage.MessageBody.C2CRecallOperationInfo.parseFrom(bArr).getInfo();
                int msgSeq = info.getMsgSeq();
                String operatorUid = info.getOperatorUid();
                if (isTimeExpired(info.getMsgTime())) {
                    return;
                }
                HoldRevokeMsg holdRevokeMsg = (HoldRevokeMsg) HookItemFactory.getItem(HoldRevokeMsg.class);
                if (holdRevokeMsg.isAlreadyRevoked(operatorUid, msgSeq) || Intrinsics.areEqual(RelationNTUinAndUidApi.getUidFromUin(AppRuntimeHelper.getAccount()), operatorUid)) {
                    return;
                }
                holdRevokeMsg.writeAndRefresh(operatorUid, msgSeq, operatorUid);
                methodHookParam.args[1] = new byte[0];
                NtGrayTipHelper.NtGrayTipJsonBuilder ntGrayTipJsonBuilder = new NtGrayTipHelper.NtGrayTipJsonBuilder();
                ntGrayTipJsonBuilder.appendText("对方");
                ntGrayTipJsonBuilder.appendText(" 尝试撤回");
                ntGrayTipJsonBuilder.append(new NtGrayTipHelper.NtGrayTipJsonBuilder.MsgRefItem("一条消息", msgSeq));
                addLocalGrayTip(new ContactCompat(1, operatorUid, ""), ntGrayTipJsonBuilder, NtGrayTipHelper.AIO_AV_C2C_NOTICE);
            } catch (Exception e) {
                Logger.e(e);
            }
        }
    }

    public final void onGroupRecallByMsgPush(byte[] bArr, XC_MethodHook.MethodHookParam methodHookParam) {
        if (((HoldRevokeMsg) HookItemFactory.getItem(HoldRevokeMsg.class)).isEnabled()) {
            try {
                if (bArr.length > 7) {
                    bArr = ArraysKt.copyOfRange(bArr, 7, bArr.length);
                }
                QQMessageOuterClass.QQMessage.MessageBody.GroupRecallOperationInfo from = QQMessageOuterClass.QQMessage.MessageBody.GroupRecallOperationInfo.parseFrom(bArr);
                QQMessageOuterClass.QQMessage.MessageBody.GroupRecallOperationInfo.Info.MsgInfo msgInfo = from.getInfo().getMsgInfo();
                final int msgSeq = msgInfo.getMsgSeq();
                final String strValueOf = String.valueOf(from.getPeerId());
                final String operatorUid = from.getInfo().getOperatorUid();
                final String senderUid = msgInfo.getSenderUid();
                if (isTimeExpired(msgInfo.getMsgTime())) {
                    return;
                }
                HoldRevokeMsg holdRevokeMsg = (HoldRevokeMsg) HookItemFactory.getItem(HoldRevokeMsg.class);
                if (holdRevokeMsg.isAlreadyRevoked(strValueOf, msgSeq) || Intrinsics.areEqual(operatorUid, RelationNTUinAndUidApi.getUidFromUin(AppRuntimeHelper.getAccount()))) {
                    return;
                }
                holdRevokeMsg.writeAndRefresh(strValueOf, msgSeq, operatorUid);
                methodHookParam.args[1] = new byte[0];
                SyncUtils.async(new Runnable() { // from class: moe.ono.hooks.item.chat.HoldRevokeMessageCorePorted$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        HoldRevokeMessageCorePorted.onGroupRecallByMsgPush$lambda$2(operatorUid, strValueOf, senderUid, msgSeq);
                    }
                });
            } catch (Exception e) {
                Logger.e(e);
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onGroupRecallByMsgPush$lambda$2(String str, String str2, String str3, int i) {
        try {
            NtGrayTipHelper.NtGrayTipJsonBuilder ntGrayTipJsonBuilder = new NtGrayTipHelper.NtGrayTipJsonBuilder();
            ntGrayTipJsonBuilder.append(new NtGrayTipHelper.NtGrayTipJsonBuilder.UserItem(RelationNTUinAndUidApi.getUinFromUid(str), str, ContactUtils.getDisplayNameForUid(str, str2)));
            ntGrayTipJsonBuilder.appendText(" 尝试撤回");
            if (!Intrinsics.areEqual(str, str3)) {
                ntGrayTipJsonBuilder.append(new NtGrayTipHelper.NtGrayTipJsonBuilder.UserItem(RelationNTUinAndUidApi.getUinFromUid(str3), str3, ContactUtils.getDisplayNameForUid(str3, str2)));
                ntGrayTipJsonBuilder.appendText(" 的");
            }
            ntGrayTipJsonBuilder.append(new NtGrayTipHelper.NtGrayTipJsonBuilder.MsgRefItem("一条消息", i));
            INSTANCE.addLocalGrayTip(new ContactCompat(2, str2, ""), ntGrayTipJsonBuilder, NtGrayTipHelper.AIO_AV_GROUP_NOTICE);
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    private final boolean isTimeExpired(long j) {
        return (System.currentTimeMillis() / ((long) 1000)) - j > 3600;
    }

    private final void addLocalGrayTip(ContactCompat contactCompat, NtGrayTipHelper.NtGrayTipJsonBuilder ntGrayTipJsonBuilder, int i) {
        try {
            NtGrayTipHelper.addLocalJsonGrayTipMsg(AppRuntimeHelper.getAppRuntime(), contactCompat, NtGrayTipHelper.createLocalJsonElement(i, ntGrayTipJsonBuilder.build().toString(), ""), true, true, new IAddJsonGrayTipMsgCallback() { // from class: moe.ono.hooks.item.chat.HoldRevokeMessageCorePorted$$ExternalSyntheticLambda1
                public final void onResult(int i2, long j) {
                    HoldRevokeMessageCorePorted.addLocalGrayTip$lambda$3(i2, j);
                }
            });
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void addLocalGrayTip$lambda$3(int i, long j) {
        if (i != 0) {
            Logger.e("HoldRevokeMsg error: addLocalJsonGrayTipMsg failed, result=" + i + ", uin=" + j);
        }
    }
}
