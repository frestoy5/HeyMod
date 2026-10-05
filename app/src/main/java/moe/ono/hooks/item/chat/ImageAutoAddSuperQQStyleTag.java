package moe.ono.hooks.item.chat;

import com.tencent.qqnt.kernel.nativeinterface.EmojiZPlan;
import com.tencent.qqnt.kernel.nativeinterface.MsgElement;
import de.robv.android.xposed.XC_MethodHook;
import java.util.ArrayList;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.QQSendMsgListener;

/* JADX INFO: compiled from: ImageAutoAddSuperQQStyleTag.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(path = "聊天与消息/图片自动加超级 QQ 秀 Tag")
public final class ImageAutoAddSuperQQStyleTag extends BaseSwitchFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        QQSendMsgListener.Companion.getListeners().add(new Function2() { // from class: moe.ono.hooks.item.chat.ImageAutoAddSuperQQStyleTag$$ExternalSyntheticLambda0
            @Override // kotlin.jvm.functions.Function2
            public final Object invoke(Object obj, Object obj2) {
                return ImageAutoAddSuperQQStyleTag.entry$lambda$0(ImageAutoAddSuperQQStyleTag.this, (XC_MethodHook.MethodHookParam) obj, (ArrayList) obj2);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final Unit entry$lambda$0(ImageAutoAddSuperQQStyleTag imageAutoAddSuperQQStyleTag, XC_MethodHook.MethodHookParam methodHookParam, ArrayList arrayList) {
        if (imageAutoAddSuperQQStyleTag.configIsEnable() && arrayList.size() == 1 && ((MsgElement) arrayList.get(0)).getPicElement() != null) {
            ((MsgElement) arrayList.get(0)).getPicElement().emojiZplan = new EmojiZPlan(6421, ((MsgElement) arrayList.get(0)).getPicElement().summary, 100, 1, 0L, "");
        }
        return Unit.INSTANCE;
    }
}
