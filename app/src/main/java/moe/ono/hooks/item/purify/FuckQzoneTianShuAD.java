package moe.ono.hooks.item.purify;

import android.view.View;
import android.view.ViewGroup;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.util.Iterator;
import kotlin.collections.CollectionsKt;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.util.Logger;

/* JADX INFO: compiled from: FuckQzoneTianShuAD.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(path = "开发者选项/屏蔽 QQ 空间广告")
public final class FuckQzoneTianShuAD extends BaseSwitchFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        Iterator it = CollectionsKt.listOf((Object[]) new String[]{"com.qzone.cover.ui.QZoneTianShuADDecorator", "com.qzone.reborn.feedpro.itemview.ad.QZoneAdFeedProItemView", "com.qzone.reborn.feedpro.itemview.ad.card.QZoneCardAdFeedProItemView", "com.qzone.reborn.feedpro.itemview.ad.card.QZoneCardMultiPicAdFeedProItemView", "com.qzone.reborn.feedpro.itemview.ad.recommend.QZoneRecommendAdFeedProItemView"}).iterator();
        while (it.hasNext()) {
            entry$hideAdView((String) it.next(), classLoader);
        }
    }

    private static final void entry$hideAdView(String str, ClassLoader classLoader) {
        try {
            Class clsFindClass = XposedHelpers.findClass(str, classLoader);
            try {
                Class cls = Integer.TYPE;
                XposedHelpers.findAndHookMethod(clsFindClass, "onMeasure", new Object[]{cls, cls, new XC_MethodReplacement() { // from class: moe.ono.hooks.item.purify.FuckQzoneTianShuAD$entry$hideAdView$1
                    public Object replaceHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) {
                        XposedHelpers.callMethod(methodHookParam.thisObject, "setMeasuredDimension", new Object[]{0, 0});
                        return null;
                    }
                }});
            } catch (Throwable unused) {
            }
            try {
                XposedBridge.hookAllConstructors(clsFindClass, new XC_MethodHook() { // from class: moe.ono.hooks.item.purify.FuckQzoneTianShuAD$entry$hideAdView$2
                    public void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) {
                        Object obj = methodHookParam.thisObject;
                        View view = obj instanceof View ? (View) obj : null;
                        if (view != null) {
                            view.setVisibility(8);
                            ViewGroup.LayoutParams layoutParams = view.getLayoutParams();
                            if (layoutParams != null) {
                                layoutParams.width = 0;
                                layoutParams.height = 0;
                            }
                        }
                    }
                });
            } catch (Throwable th) {
                Logger.e("[AdBlock] hook 构造函数失败: " + str, th);
            }
            try {
                XposedHelpers.findAndHookMethod(clsFindClass, "setVisibility", new Object[]{Integer.TYPE, new XC_MethodHook() { // from class: moe.ono.hooks.item.purify.FuckQzoneTianShuAD$entry$hideAdView$3
                    public void beforeHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) {
                        methodHookParam.args[0] = 8;
                    }
                }});
            } catch (Throwable unused2) {
            }
            Logger.i("[AdBlock] 已挂载隐藏 Hook: " + str);
        } catch (Throwable th2) {
            Logger.e("[AdBlock] 找不到类: " + str, th2);
        }
    }
}
