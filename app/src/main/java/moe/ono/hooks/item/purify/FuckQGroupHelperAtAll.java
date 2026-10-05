package moe.ono.hooks.item.purify;

import de.robv.android.xposed.XC_MethodHook;
import kotlin.jvm.internal.DefaultConstructorMarker;
import kotlin.jvm.internal.Intrinsics;
import kotlin.text.StringsKt;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks._core.factory.HookItemFactory;
import moe.ono.util.Logger;
import moe.ono.util.Utils;
import org.json.JSONArray;
import org.json.JSONObject;

/* JADX INFO: compiled from: FuckQGroupHelperAtAll.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "* 影响本地聊天记录", path = "开发者选项/屏蔽 Q 群管家艾特全体")
public final class FuckQGroupHelperAtAll extends BaseSwitchFunctionHookItem {
    public static final Companion Companion = new Companion(null);

    public static final void listener(JSONObject jSONObject, XC_MethodHook.MethodHookParam methodHookParam) {
        Companion.listener(jSONObject, methodHookParam);
    }

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
    }

    /* JADX INFO: compiled from: FuckQGroupHelperAtAll.kt */
    public static final class Companion {
        public /* synthetic */ Companion(DefaultConstructorMarker defaultConstructorMarker) {
            this();
        }

        private Companion() {
        }

        public final void listener(JSONObject jSONObject, XC_MethodHook.MethodHookParam methodHookParam) {
            try {
                if (((FuckQGroupHelperAtAll) HookItemFactory.getItem(FuckQGroupHelperAtAll.class)).configIsEnable()) {
                    Object objDeepGet = Utils.deepGet(jSONObject, "1.1.2", "");
                    if ((objDeepGet instanceof String) && ((CharSequence) objDeepGet).length() != 0 && Intrinsics.areEqual(objDeepGet, "u_PmxGsJErxkwN0ilC07NLWw")) {
                        Object objDeepGet2 = Utils.deepGet(jSONObject, "1.3.1.2", new JSONArray());
                        if (objDeepGet2 instanceof JSONArray) {
                            int length = ((JSONArray) objDeepGet2).length();
                            boolean z = false;
                            for (int i = 0; i < length; i++) {
                                Object objDeepGet3 = Utils.deepGet(((JSONArray) objDeepGet2).getJSONObject(i), "1.1", "");
                                if ((objDeepGet3 instanceof String) && StringsKt.contains((CharSequence) objDeepGet3, (CharSequence) "@全体成员", false)) {
                                    z = true;
                                }
                            }
                            if (!z || methodHookParam == null) {
                                return;
                            }
                            methodHookParam.setResult((Object) null);
                        }
                    }
                }
            } catch (Exception e) {
                Logger.e(e);
            }
        }
    }
}
