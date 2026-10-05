package moe.ono.hooks.item.entertainment;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.EditText;
import android.widget.RelativeLayout;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import kotlin.jvm.internal.Intrinsics;
import kotlin.text.StringsKt;
import moe.ono.HostInfo;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.reflex.ClassUtils;
import moe.ono.reflex.FieldUtils;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.Logger;
import moe.ono.util.QQVersion;

/* JADX INFO: compiled from: GeQianCustomHuaTiName.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "添加话题 - 任意一个话题点加号", path = "娱乐功能/个签自定义话题名称")
public final class GeQianCustomHuaTiName extends BaseSwitchFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        try {
            XposedHelpers.findAndHookMethod(View.class, "performClick", new Object[]{new AnonymousClass1()});
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    /* JADX INFO: renamed from: moe.ono.hooks.item.entertainment.GeQianCustomHuaTiName$entry$1, reason: invalid class name */
    /* JADX INFO: compiled from: GeQianCustomHuaTiName.kt */
    public final class AnonymousClass1 extends XC_MethodHook {
        private final ThreadLocal<Boolean> isConfirming = new ThreadLocal<>();

        public void beforeHookedMethod(XC_MethodHook.MethodHookParam methodHookParam) {
            RelativeLayout relativeLayout;
            Object tag;
            if (GeQianCustomHuaTiName.this.configIsEnable()) {
                final Object obj = methodHookParam.thisObject;
                if (!(obj instanceof RelativeLayout) || (tag = (relativeLayout = (RelativeLayout) obj).getTag()) == null) {
                    return;
                }
                if (StringsKt.contains((CharSequence) tag.getClass().getName(), (CharSequence) "com.tencent.mobileqq.signature.topic.", false) || StringsKt.contains((CharSequence) tag.getClass().getName(), (CharSequence) "p45.a", false)) {
                    Boolean bool = this.isConfirming.get();
                    Boolean bool2 = Boolean.TRUE;
                    if (Intrinsics.areEqual(bool, bool2)) {
                        return;
                    }
                    Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(relativeLayout.getContext());
                    MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(contextCreateAppCompatContext);
                    materialAlertDialogBuilder.setTitle((CharSequence) "请输入名称");
                    final EditText editText = new EditText(contextCreateAppCompatContext);
                    editText.setHint("话题名称");
                    materialAlertDialogBuilder.setView((View) editText);
                    materialAlertDialogBuilder.setPositiveButton((CharSequence) "确定", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.entertainment.GeQianCustomHuaTiName$entry$1$$ExternalSyntheticLambda0
                        @Override // android.content.DialogInterface.OnClickListener
                        public final void onClick(DialogInterface dialogInterface, int i) {
                            AnonymousClass1.this.beforeHookedMethod$lambda$2$lambda$1(obj, editText, AnonymousClass1.this, dialogInterface, i);
                        }
                    });
                    materialAlertDialogBuilder.show();
                    methodHookParam.setResult(bool2);
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static final void beforeHookedMethod$lambda$2$lambda$1(Object obj, EditText editText, AnonymousClass1 anonymousClass1, DialogInterface dialogInterface, int i) {
            Object objectField = XposedHelpers.getObjectField(XposedHelpers.callMethod(obj, "getListenerInfo", new Object[0]), "mOnClickListener");
            View.OnClickListener onClickListener = objectField instanceof View.OnClickListener ? (View.OnClickListener) objectField : null;
            if (onClickListener != null) {
                FieldUtils.create(ClassUtils.findClass("com.tencent.mobileqq.vas.inject.ISignatureStatusManager$TopicInfo")).fieldName("topicStr").setFirst(FieldUtils.create(ClassUtils.findClass(onClickListener.getClass().getName())).fieldType(ClassUtils.findClass("com.tencent.mobileqq.vas.inject.ISignatureStatusManager$TopicInfo")).firstValue(onClickListener), editText.getText().toString());
                anonymousClass1.isConfirming.set(Boolean.TRUE);
                ((RelativeLayout) obj).performClick();
                anonymousClass1.isConfirming.set(Boolean.FALSE);
            }
        }
    }
}
