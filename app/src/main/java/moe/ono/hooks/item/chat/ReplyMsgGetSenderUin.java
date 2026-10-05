package moe.ono.hooks.item.chat;

import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.tencent.qqnt.kernel.nativeinterface.MsgElement;
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord;
import de.robv.android.xposed.XC_MethodHook;
import java.util.Collection;
import kotlin.Unit;
import kotlin.collections.CollectionsKt;
import kotlin.jvm.functions.Function0;
import moe.ono.R;
import moe.ono.bridge.ntapi.RelationNTUinAndUidApi;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks._core.factory.HookItemFactory;
import moe.ono.hooks.base.util.Toasts;
import moe.ono.hooks.dispatcher.OnMenuBuilder;
import moe.ono.reflex.Reflex;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.ContextUtils;
import moe.ono.util.CustomMenu;
import moe.ono.util.Logger;
import moe.ono.util.SyncUtils;
import moe.ono.util.SystemServiceUtils;

/* JADX INFO: compiled from: ReplyMsgGetSenderUin.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "长按回复消息点击 Uin", path = "聊天与消息/回复消息获取 Uin")
public final class ReplyMsgGetSenderUin extends BaseSwitchFunctionHookItem implements OnMenuBuilder {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
    }

    @Override // moe.ono.hooks.dispatcher.OnMenuBuilder
    public void onGetMenu(final Object obj, String str, XC_MethodHook.MethodHookParam methodHookParam) {
        if (((ReplyMsgGetSenderUin) HookItemFactory.getItem(ReplyMsgGetSenderUin.class)).isEnabled()) {
            methodHookParam.setResult(CollectionsKt.plus((Collection) CollectionsKt.listOf(CustomMenu.createItemIconNt(obj, "Uin", R.drawable.ic_info, R.id.item_reply_msg_get_sender_uin, new Function0() { // from class: moe.ono.hooks.item.chat.ReplyMsgGetSenderUin$$ExternalSyntheticLambda2
                @Override // kotlin.jvm.functions.Function0
                public final Object invoke() {
                    return ReplyMsgGetSenderUin.onGetMenu$lambda$4(obj);
                }
            })), (Iterable) methodHookParam.getResult()));
        }
    }

    /* uid -> uin */
    private static long peerUidToUserUin(String peerUid) {
        try {
            String uin = RelationNTUinAndUidApi.getUinFromUid(peerUid);
            if (uin == null || uin.length() == 0) {
                return 0L;
            }
            return Long.parseLong(uin);
        } catch (Exception e) {
            Logger.e(e);
            return 0L;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final Unit onGetMenu$lambda$4(Object obj) {
        try {
            final MsgRecord msgRecord = (MsgRecord) Reflex.invokeVirtual(obj, "getMsgRecord", new Object[0]);
            SyncUtils.runOnUiThread(new Runnable() { // from class: moe.ono.hooks.item.chat.ReplyMsgGetSenderUin$$ExternalSyntheticLambda3
                @Override // java.lang.Runnable
                public final void run() {
                    ReplyMsgGetSenderUin.onGetMenu$lambda$4$lambda$3(msgRecord);
                }
            });
        } catch (Exception e) {
            Logger.e(e);
        }
        return Unit.INSTANCE;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onGetMenu$lambda$4$lambda$3(MsgRecord msgRecord) {
        for (MsgElement msgElement : msgRecord.getElements()) {
            if (msgElement.getReplyElement() != null) {
                final long jPeerUidToUserUin = peerUidToUserUin(msgElement.getReplyElement().getSenderUidStr());
                final MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity()));
                materialAlertDialogBuilder.setTitle((CharSequence) "被回复者 UIN");
                materialAlertDialogBuilder.setMessage((CharSequence) String.valueOf(jPeerUidToUserUin));
                materialAlertDialogBuilder.setPositiveButton((CharSequence) "复制", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ReplyMsgGetSenderUin$$ExternalSyntheticLambda0
                    @Override // android.content.DialogInterface.OnClickListener
                    public final void onClick(DialogInterface dialogInterface, int i) {
                        ReplyMsgGetSenderUin.onGetMenu$lambda$4$lambda$3$lambda$2$lambda$0(materialAlertDialogBuilder, jPeerUidToUserUin, dialogInterface, i);
                    }
                });
                materialAlertDialogBuilder.setNeutralButton((CharSequence) "跳转", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ReplyMsgGetSenderUin$$ExternalSyntheticLambda1
                    @Override // android.content.DialogInterface.OnClickListener
                    public final void onClick(DialogInterface dialogInterface, int i) {
                        ReplyMsgGetSenderUin.onGetMenu$lambda$4$lambda$3$lambda$2$lambda$1(jPeerUidToUserUin, materialAlertDialogBuilder, dialogInterface, i);
                    }
                });
                materialAlertDialogBuilder.show();
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onGetMenu$lambda$4$lambda$3$lambda$2$lambda$0(MaterialAlertDialogBuilder materialAlertDialogBuilder, long j, DialogInterface dialogInterface, int i) {
        SystemServiceUtils.copyToClipboard(materialAlertDialogBuilder.getContext(), String.valueOf(j));
        Toasts.success(materialAlertDialogBuilder.getContext(), "复制成功");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onGetMenu$lambda$4$lambda$3$lambda$2$lambda$1(long j, MaterialAlertDialogBuilder materialAlertDialogBuilder, DialogInterface dialogInterface, int i) {
        Intent intent = new Intent("android.intent.action.VIEW");
        intent.setData(Uri.parse("mqqapi://card/show_pslcard?src_type=internal&source=sharecard&version=1&uin=" + j));
        intent.addFlags(268435456);
        materialAlertDialogBuilder.getContext().startActivity(intent);
    }

    @Override // moe.ono.hooks.dispatcher.OnMenuBuilder
    public String[] getTargetTypes() {
        return new String[]{"com.tencent.mobileqq.aio.msglist.holder.component.reply.AIOReplyComponent"};
    }
}
