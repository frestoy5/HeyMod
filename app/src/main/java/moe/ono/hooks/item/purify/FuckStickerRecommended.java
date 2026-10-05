package moe.ono.hooks.item.purify;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import kotlin.jvm.internal.Intrinsics;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.util.Logger;

/* JADX INFO: compiled from: FuckStickerRecommended.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "* 避免误触某些表情包", path = "聊天与消息/禁止弹出表情包联想栏")
public final class FuckStickerRecommended extends BaseSwitchFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(XposedHelpers.findClass("com.tencent.qqnt.emotion.stickerrecommended.view.EmotionKeywordLayout", classLoader), "setVisibility", new Object[]{Integer.TYPE, new XC_MethodHook() { // from class: moe.ono.hooks.item.purify.FuckStickerRecommended.entry.1
                public void beforeHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) {
                    if (Intrinsics.areEqual(methodHookParam.args[0], 0)) {
                        methodHookParam.args[0] = 8;
                    }
                }
            }});
        } catch (Throwable th) {
            Logger.e(th);
        }
    }
}
