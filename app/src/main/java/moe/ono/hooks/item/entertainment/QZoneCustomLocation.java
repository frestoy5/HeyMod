package moe.ono.hooks.item.entertainment;

import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import cooperation.qzone.LbsDataV2;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import java.lang.reflect.Method;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.internal.Intrinsics;
import moe.ono.hooks.HookUtilsKt;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.reflex.ClassUtils;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.ContextUtils;
import moe.ono.util.Logger;

/* JADX INFO: compiled from: QZoneCustomLocation.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "随便选个位置", path = "娱乐功能/QQ 空间自定义位置")
public final class QZoneCustomLocation extends BaseSwitchFunctionHookItem {
    private final ThreadLocal<Boolean> lock = new ThreadLocal<>();

    /* JADX INFO: renamed from: moe.ono.hooks.item.entertainment.QZoneCustomLocation$entry$1, reason: invalid class name */
    /* JADX INFO: compiled from: QZoneCustomLocation.kt */
    public final class AnonymousClass1 extends XC_MethodHook {
        private final ThreadLocal<Boolean> isConfirming = new ThreadLocal<>();

        public void beforeHookedMethod(final XC_MethodHook.MethodHookParam methodHookParam) {
            if (!QZoneCustomLocation.this.configIsEnable() || methodHookParam == null) {
                return;
            }
            Boolean bool = this.isConfirming.get();
            Boolean bool2 = Boolean.TRUE;
            if (Intrinsics.areEqual(bool, bool2)) {
                return;
            }
            final Intent intent = (Intent) methodHookParam.args[1];
            Bundle extras = intent.getExtras();
            final Object obj = extras != null ? extras.get("key_select_poi") : null;
            if (obj == null || !(obj instanceof LbsDataV2.PoiInfo)) {
                return;
            }
            methodHookParam.setResult((Object) null);
            Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity());
            QZoneCustomLocation.this.lock.set(bool2);
            MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(contextCreateAppCompatContext);
            materialAlertDialogBuilder.setTitle("自定义位置");
            LinearLayout linearLayout = new LinearLayout(contextCreateAppCompatContext);
            linearLayout.setOrientation(1);
            final EditText editText = new EditText(contextCreateAppCompatContext);
            editText.setHint("poiName");
            Bundle extras2 = intent.getExtras();
            editText.setText(extras2 != null ? extras2.getString("key_select_poi_name") : null);
            final EditText editText2 = new EditText(contextCreateAppCompatContext);
            editText2.setHint("address");
            Bundle extras3 = intent.getExtras();
            editText2.setText(extras3 != null ? extras3.getString("key_select_poi_address") : null);
            final EditText editText3 = new EditText(contextCreateAppCompatContext);
            editText3.setHint("poiId");
            Bundle extras4 = intent.getExtras();
            editText3.setText(extras4 != null ? extras4.getString("key_select_poi_id") : null);
            final EditText editText4 = new EditText(contextCreateAppCompatContext);
            editText4.setHint("gpsLat");
            Bundle extras5 = intent.getExtras();
            editText4.setText(String.valueOf(extras5 != null ? Integer.valueOf(extras5.getInt("key_select_poi_latitude")) : null));
            final EditText editText5 = new EditText(contextCreateAppCompatContext);
            editText5.setHint("gpsLon");
            Bundle extras6 = intent.getExtras();
            editText5.setText(String.valueOf(extras6 != null ? Integer.valueOf(extras6.getInt("key_select_poi_longitude")) : null));
            linearLayout.addView(editText);
            linearLayout.addView(editText2);
            linearLayout.addView(editText3);
            linearLayout.addView(editText4);
            linearLayout.addView(editText5);
            materialAlertDialogBuilder.setView((View) linearLayout);
            materialAlertDialogBuilder.setPositiveButton("确定", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.entertainment.QZoneCustomLocation$entry$1$$ExternalSyntheticLambda0
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    AnonymousClass1.this.beforeHookedMethod$lambda$8$lambda$7(obj, editText, editText2, editText3, editText4, editText5, intent, AnonymousClass1.this, methodHookParam, dialogInterface, i);
                }
            });
            materialAlertDialogBuilder.show();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static final void beforeHookedMethod$lambda$8$lambda$7(Object obj, EditText editText, EditText editText2, EditText editText3, EditText editText4, EditText editText5, Intent intent, AnonymousClass1 anonymousClass1, XC_MethodHook.MethodHookParam methodHookParam, DialogInterface dialogInterface, int i) {
            try {
                ((LbsDataV2.PoiInfo) obj).poiName = editText.getText().toString();
                ((LbsDataV2.PoiInfo) obj).address = editText2.getText().toString();
                ((LbsDataV2.PoiInfo) obj).poiId = editText3.getText().toString();
                ((LbsDataV2.PoiInfo) obj).gpsInfo.lat = Integer.parseInt(editText4.getText().toString());
                ((LbsDataV2.PoiInfo) obj).gpsInfo.lon = Integer.parseInt(editText5.getText().toString());
                intent.putExtra("key_select_poi_name", editText.getText().toString());
                intent.putExtra("key_select_poi_address", editText2.getText().toString());
                intent.putExtra("key_select_poi_id", editText3.getText().toString());
                intent.putExtra("key_select_poi_latitude", Integer.parseInt(editText4.getText().toString()));
                intent.putExtra("key_select_poi_longitude", Integer.parseInt(editText5.getText().toString()));
                anonymousClass1.isConfirming.set(Boolean.TRUE);
                Method method = HookUtilsKt.method(ClassUtils.findClass("com.qzone.common.activities.base.BaseFragment"), (Function1<? super Method, Boolean>) new Function1() { // from class: moe.ono.hooks.item.entertainment.QZoneCustomLocation$entry$1$$ExternalSyntheticLambda1
                    @Override // kotlin.jvm.functions.Function1
                    public final Object invoke(Object obj2) {
                        return Boolean.valueOf(QZoneCustomLocation.AnonymousClass1.beforeHookedMethod$lambda$8$lambda$7$lambda$6((Method) obj2));
                    }
                });
                if (method != null) {
                    method.invoke(methodHookParam.thisObject, -1, intent);
                }
                anonymousClass1.isConfirming.set(Boolean.FALSE);
            } catch (Exception e) {
                Logger.e(e);
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static final boolean beforeHookedMethod$lambda$8$lambda$7$lambda$6(Method method) {
            return Intrinsics.areEqual(method.getName(), "setResult") && method.getParameterTypes().length == 2;
        }
    }

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(ClassUtils.findClass("com.qzone.common.activities.base.BaseFragment"), "setResult", new Object[]{Integer.TYPE, Intent.class, new AnonymousClass1()});
            XposedHelpers.findAndHookMethod("com.qzone.business.lbsv2.ui.QZoneMoodSelectLocation", classLoader, "finish", new Object[]{new XC_MethodHook() { // from class: moe.ono.hooks.item.entertainment.QZoneCustomLocation.entry.2
                public void beforeHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) {
                    if (Intrinsics.areEqual(QZoneCustomLocation.this.lock.get(), Boolean.TRUE)) {
                        QZoneCustomLocation.this.lock.set(Boolean.FALSE);
                        if (methodHookParam != null) {
                            methodHookParam.setResult((Object) null);
                        }
                    }
                }

                public void afterHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) throws Throwable {
                    super.afterHookedMethod(methodHookParam);
                }
            }});
        } catch (Exception e) {
            Logger.e(e);
        }
    }
}
