package moe.ono.hooks.item.purify;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.tencent.qqnt.kernel.nativeinterface.ArkElement;
import com.tencent.qqnt.kernel.nativeinterface.MsgElement;
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord;
import de.robv.android.xposed.XC_MethodHook;
import java.util.ArrayList;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;
import kotlin.jvm.internal.DefaultConstructorMarker;
import kotlin.jvm.internal.Intrinsics;
import kotlin.text.StringsKt;
import moe.ono.config.ConfigManager;
import moe.ono.hooks._base.BaseClickableFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.ArkMsgViewOnClickListener;
import moe.ono.hooks.base.util.Toasts;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.ContextUtils;
import moe.ono.util.Logger;
import moe.ono.util.Utils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/* JADX INFO: compiled from: MiniAppCardDirectJumpAppPorted.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "在点击小程序卡后直接跳转对应的 APP 而不是小程序，来源于awa\n* 点击进行配置\n* 配置添加弹窗有一个哔哩哔哩预设", path = "聊天与消息/小程序卡直接跳转 APP2")
public final class MiniAppCardDirectJumpAppPorted extends BaseClickableFunctionHookItem {
    public static final Companion Companion = new Companion(null);
    private boolean isAdded;

    @Override // moe.ono.hooks._base.BaseClickableFunctionHookItem
    public boolean alwaysRun() {
        return true;
    }

    /* JADX INFO: compiled from: MiniAppCardDirectJumpAppPorted.kt */
    public static final class Companion {
        public /* synthetic */ Companion(DefaultConstructorMarker defaultConstructorMarker) {
            this();
        }

        private Companion() {
        }
    }

    public final boolean isAdded() {
        return this.isAdded;
    }

    public final void setAdded(boolean z) {
        this.isAdded = z;
    }

    @Override // moe.ono.hooks._base.BaseHookItem
    @SuppressLint({"QueryPermissionsNeeded"})
    public void entry(ClassLoader classLoader) {
        try {
            if (this.isAdded) {
                return;
            }
            ArkMsgViewOnClickListener.Companion.getListeners().add(new Function2() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda8
                @Override // kotlin.jvm.functions.Function2
                public final Object invoke(Object obj, Object obj2) {
                    try {
                        return MiniAppCardDirectJumpAppPorted.entry$lambda$2(MiniAppCardDirectJumpAppPorted.this, (XC_MethodHook.MethodHookParam) obj, (MsgRecord) obj2);
                    } catch (JSONException e) {
                        Logger.e(e);
                        return Unit.INSTANCE;
                    }
                }
            });
            this.isAdded = true;
        } catch (Exception e) {
            Logger.e(e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final Unit entry$lambda$2(MiniAppCardDirectJumpAppPorted miniAppCardDirectJumpApp, XC_MethodHook.MethodHookParam methodHookParam, MsgRecord msgRecord) throws JSONException {
        ArkElement arkElement;
        String bytesData;
        ArrayList elements = msgRecord.getElements();
        if (elements != null) {
            MsgElement msgElement = (MsgElement) elements.get(0);
            if (msgElement != null && (arkElement = msgElement.getArkElement()) != null && (bytesData = arkElement.getBytesData()) != null) {
                JSONObject jSONObject = new JSONObject(bytesData);
                String string = jSONObject.getString("app");
                if (string == null || !StringsKt.contains((CharSequence) string, (CharSequence) "com.tencent.miniapp", false)) {
                    return Unit.INSTANCE;
                }
                if (jSONObject.getString("view") == null || !StringsKt.contains((CharSequence) jSONObject.getString("view"), (CharSequence) "8C8E89B49BE609866298ADDFF2DBABA4", false)) {
                    return Unit.INSTANCE;
                }
                Object objDeepGet = Utils.deepGet(jSONObject, "meta.detail_1.appid", null);
                String str = objDeepGet instanceof String ? (String) objDeepGet : null;
                if (str == null) {
                    return Unit.INSTANCE;
                }
                Object objDeepGet2 = Utils.deepGet(jSONObject, "meta.detail_1.qqdocurl", null);
                String str2 = objDeepGet2 instanceof String ? (String) objDeepGet2 : null;
                if (str2 == null) {
                    return Unit.INSTANCE;
                }
                JSONArray config = miniAppCardDirectJumpApp.getConfig();
                int length = config.length();
                for (int i = 0; i < length; i++) {
                    JSONObject jSONObject2 = config.getJSONObject(i);
                    if (Intrinsics.areEqual(jSONObject2.getString("appid"), str)) {
                        methodHookParam.setResult((Object) null);
                        Intent intent = new Intent("android.intent.action.VIEW");
                        intent.setPackage(jSONObject2.getString("pkg_name"));
                        intent.setData(Uri.parse(str2));
                        intent.addFlags(268435456);
                        if (intent.resolveActivity(ContextUtils.getCurrentActivity().getPackageManager()) != null) {
                            ContextUtils.getCurrentActivity().startActivity(intent);
                        }
                    }
                }
                return Unit.INSTANCE;
            }
        }
        return Unit.INSTANCE;
    }

    public final JSONArray getConfig() {
        try {
            return new JSONArray(ConfigManager.dGetString("setting_cfg_value_mini_app_card_direct_jump_app", "[]"));
        } catch (JSONException e) {
            Logger.e(e);
            return new JSONArray();
        }
    }

    @Override // moe.ono.hooks._base.BaseClickableFunctionHookItem
    public void onClick(Context context) {
        if (context == null) {
            return;
        }
        final Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(context);
        MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(contextCreateAppCompatContext);
        materialAlertDialogBuilder.setTitle((CharSequence) "小程序卡直接跳转 APP");
        final JSONArray config = getConfig();
        int length = config.length();
        String[] strArr = new String[length];
        if (length != 0) {
            int length2 = config.length();
            for (int i = 0; i < length2; i++) {
                try {
                    strArr[i] = config.getJSONObject(i).getString("name");
                } catch (JSONException e) {
                    Logger.e(e);
                    strArr[i] = "";
                }
            }
            materialAlertDialogBuilder.setItems((CharSequence[]) strArr, new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda5
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i2) {
                    try {
                        MiniAppCardDirectJumpAppPorted.onClick$lambda$5(contextCreateAppCompatContext, config, dialogInterface, i2);
                    } catch (JSONException e) {
                        Logger.e(e);
                    }
                }
            });
        } else {
            materialAlertDialogBuilder.setMessage((CharSequence) "没有任何配置");
        }
        materialAlertDialogBuilder.setPositiveButton((CharSequence) "添加", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda6
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i2) {
                MiniAppCardDirectJumpAppPorted.onClick$lambda$15(contextCreateAppCompatContext, config, dialogInterface, i2);
            }
        });
        materialAlertDialogBuilder.show();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$5(Context context, final JSONArray jSONArray, final DialogInterface dialogInterface, final int i) throws JSONException {
        final MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(context);
        materialAlertDialogBuilder.setTitle((CharSequence) "配置信息");
        materialAlertDialogBuilder.setMessage((CharSequence) ("名称: " + jSONArray.getJSONObject(i).getString("name") + "\n跳转包名: " + jSONArray.getJSONObject(i).getString("pkg_name") + "\n小程序 AppId: " + jSONArray.getJSONObject(i).getString("appid")));
        materialAlertDialogBuilder.setPositiveButton((CharSequence) "关闭", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda0
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface2, int i2) {
                dialogInterface2.dismiss();
            }
        });
        materialAlertDialogBuilder.setNegativeButton((CharSequence) "删除", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda1
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface2, int i2) {
                MiniAppCardDirectJumpAppPorted.onClick$lambda$5$lambda$4(jSONArray, i, materialAlertDialogBuilder, dialogInterface, dialogInterface2, i2);
            }
        });
        materialAlertDialogBuilder.show();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$5$lambda$4(JSONArray jSONArray, int i, MaterialAlertDialogBuilder materialAlertDialogBuilder, DialogInterface dialogInterface, DialogInterface dialogInterface2, int i2) {
        JSONArray jSONArray2 = new JSONArray();
        int length = jSONArray.length();
        for (int i3 = 0; i3 < length; i3++) {
            if (i3 != i) {
                try {
                    jSONArray2.put(jSONArray.getJSONObject(i3));
                } catch (JSONException e) {
                    Logger.e(e);
                }
            }
        }
        ConfigManager.dPutString("setting_cfg_value_mini_app_card_direct_jump_app", jSONArray2.toString());
        Toasts.success(materialAlertDialogBuilder.getContext(), "删除成功");
        dialogInterface2.dismiss();
        dialogInterface.dismiss();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$15(Context context, final JSONArray jSONArray, final DialogInterface dialogInterface, int i) {
        final MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(context);
        materialAlertDialogBuilder.setTitle("添加配置");
        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(1);
        final EditText editText = new EditText(context);
        editText.setHint("配置名称");
        linearLayout.addView(editText);
        final EditText editText2 = new EditText(context);
        editText2.setHint("跳转包名");
        linearLayout.addView(editText2);
        final EditText editText3 = new EditText(context);
        editText3.setHint("小程序 AppId");
        linearLayout.addView(editText3);
        materialAlertDialogBuilder.setView((View) linearLayout);
        materialAlertDialogBuilder.setPositiveButton("添加", (DialogInterface.OnClickListener) null);
        materialAlertDialogBuilder.setNegativeButton("取消", (DialogInterface.OnClickListener) null);
        materialAlertDialogBuilder.setNeutralButton("哔哩哔哩预设", (DialogInterface.OnClickListener) null);
        final AlertDialog alertDialogCreate = materialAlertDialogBuilder.create();
        alertDialogCreate.setOnShowListener(new DialogInterface.OnShowListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda7
            @Override // android.content.DialogInterface.OnShowListener
            public final void onShow(DialogInterface dialogInterface2) {
                MiniAppCardDirectJumpAppPorted.onClick$lambda$15$lambda$14(alertDialogCreate, editText, editText2, editText3, materialAlertDialogBuilder, dialogInterface, jSONArray, dialogInterface2);
            }
        });
        alertDialogCreate.show();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$15$lambda$14(final AlertDialog alertDialog, final EditText editText, final EditText editText2, final EditText editText3, final MaterialAlertDialogBuilder materialAlertDialogBuilder, final DialogInterface dialogInterface, final JSONArray jSONArray, DialogInterface dialogInterface2) {
        alertDialog.getButton(-1).setOnClickListener(new View.OnClickListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda2
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                try {
                    MiniAppCardDirectJumpAppPorted.onClick$lambda$15$lambda$14$lambda$11(editText, editText2, editText3, materialAlertDialogBuilder, alertDialog, dialogInterface, jSONArray, view);
                } catch (JSONException e) {
                    Logger.e(e);
                }
            }
        });
        alertDialog.getButton(-2).setOnClickListener(new View.OnClickListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda3
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                alertDialog.dismiss();
            }
        });
        alertDialog.getButton(-3).setOnClickListener(new View.OnClickListener() { // from class: moe.ono.hooks.item.purify.MiniAppCardDirectJumpAppPorted$$ExternalSyntheticLambda4
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MiniAppCardDirectJumpAppPorted.onClick$lambda$15$lambda$14$lambda$13(editText, editText2, editText3, view);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$15$lambda$14$lambda$11(EditText editText, EditText editText2, EditText editText3, MaterialAlertDialogBuilder materialAlertDialogBuilder, AlertDialog alertDialog, DialogInterface dialogInterface, JSONArray jSONArray, View view) throws JSONException {
        if (editText.getText().toString().length() == 0 || editText2.getText().toString().length() == 0 || editText3.getText().toString().length() == 0) {
            Toasts.error(materialAlertDialogBuilder.getContext(), "配置不能为空");
            return;
        }
        JSONArray jSONArray2 = new JSONArray();
        int length = jSONArray.length();
        for (int i = 0; i < length; i++) {
            jSONArray2.put(jSONArray.getJSONObject(i));
        }
        JSONObject jSONObject = new JSONObject();
        jSONObject.put("name", editText.getText().toString());
        jSONObject.put("pkg_name", editText2.getText().toString());
        jSONObject.put("appid", editText3.getText().toString());
        jSONArray2.put(jSONObject);
        ConfigManager.dPutString("setting_cfg_value_mini_app_card_direct_jump_app", jSONArray2.toString());
        Toasts.success(materialAlertDialogBuilder.getContext(), "添加成功");
        alertDialog.dismiss();
        dialogInterface.dismiss();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$15$lambda$14$lambda$13(EditText editText, EditText editText2, EditText editText3, View view) {
        editText.setText("哔哩哔哩");
        editText2.setText("tv.danmaku.bili");
        editText3.setText("1109937557");
    }
}
