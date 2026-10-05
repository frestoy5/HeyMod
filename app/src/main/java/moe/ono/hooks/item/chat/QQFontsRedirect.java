package moe.ono.hooks.item.chat;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.tencent.qqnt.kernel.nativeinterface.MsgAttributeInfo;
import com.tencent.qqnt.kernel.nativeinterface.VASMsgElement;
import com.tencent.qqnt.kernel.nativeinterface.VASMsgFont;
import de.robv.android.xposed.XC_MethodHook;
import java.util.ArrayList;
import java.util.HashMap;
import kotlin.Unit;
import kotlin.jvm.functions.Function2;
import kotlin.random.Random;
import moe.ono.config.ConfigManager;
import moe.ono.hooks._base.BaseClickableFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.QQSendMsgListener;
import moe.ono.hooks.base.util.Toasts;

/* JADX INFO: compiled from: QQFontsRedirect.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "* 重定向字体\n* 点击配置", path = "聊天与消息/字体重定向")
public final class QQFontsRedirect extends BaseClickableFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        QQSendMsgListener.Companion.getListeners().add(new Function2() { // from class: moe.ono.hooks.item.chat.QQFontsRedirect$$ExternalSyntheticLambda3
            @Override // kotlin.jvm.functions.Function2
            public final Object invoke(Object obj, Object obj2) {
                return QQFontsRedirect.entry$lambda$0(QQFontsRedirect.this, (XC_MethodHook.MethodHookParam) obj, (ArrayList) obj2);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final Unit entry$lambda$0(QQFontsRedirect qQFontsRedirect, XC_MethodHook.MethodHookParam methodHookParam, ArrayList arrayList) {
        MsgAttributeInfo msgAttributeInfo;
        VASMsgElement vASMsgElement;
        VASMsgFont vasFont;
        Integer numValueOf;
        // sendMsg(..., args[3]=HashMap<Integer, MsgAttributeInfo>, ...)
        Object attrArg = methodHookParam.args[3];
        HashMap map = attrArg instanceof HashMap ? (HashMap) attrArg : null;
        if (qQFontsRedirect.configIsEnable() && map != null && (msgAttributeInfo = (MsgAttributeInfo) map.get(0)) != null && (vASMsgElement = msgAttributeInfo.vasMsgInfo) != null && (vasFont = vASMsgElement.getVasFont()) != null) {
            if (qQFontsRedirect.isRandomFontMode()) {
                numValueOf = Integer.valueOf(Random.Default.nextInt(69000, 70001));
            } else {
                numValueOf = Integer.valueOf(ConfigManager.dGetInt("setting_cfg_value_fonts_redirect_id", 0));
            }
            vasFont.fontId = numValueOf;
            return Unit.INSTANCE;
        }
        return Unit.INSTANCE;
    }

    @Override // moe.ono.hooks._base.BaseClickableFunctionHookItem
    public void onClick(final Context context) {
        String strValueOf;
        if (context == null) {
            return;
        }
        MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(context);
        materialAlertDialogBuilder.setTitle((CharSequence) "字体重定向");
        MaterialCheckBox materialCheckBox = new MaterialCheckBox(context);
        materialCheckBox.setText("启用");
        materialCheckBox.setChecked(configIsEnable());
        materialCheckBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { // from class: moe.ono.hooks.item.chat.QQFontsRedirect$$ExternalSyntheticLambda0
            @Override // android.widget.CompoundButton.OnCheckedChangeListener
            public final void onCheckedChanged(CompoundButton compoundButton, boolean z) {
                QQFontsRedirect.onClick$lambda$8$lambda$2$lambda$1(QQFontsRedirect.this, compoundButton, z);
            }
        });
        final EditText editText = new EditText(context);
        editText.setHint("请输入字体 ID");
        if (ConfigManager.dGetInt("setting_cfg_value_fonts_redirect_id", 0) == 0) {
            strValueOf = "";
        } else {
            strValueOf = String.valueOf(ConfigManager.dGetInt("setting_cfg_value_fonts_redirect_id", 0));
        }
        editText.setText(strValueOf);
        MaterialCheckBox materialCheckBox2 = new MaterialCheckBox(context);
        materialCheckBox2.setText("随机字体模式");
        materialCheckBox2.setChecked(isRandomFontMode());
        materialCheckBox2.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { // from class: moe.ono.hooks.item.chat.QQFontsRedirect$$ExternalSyntheticLambda1
            @Override // android.widget.CompoundButton.OnCheckedChangeListener
            public final void onCheckedChanged(CompoundButton compoundButton, boolean z) {
                QQFontsRedirect.this.setRandomFontMode(z);
            }
        });
        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(1);
        linearLayout.addView(materialCheckBox);
        linearLayout.addView(materialCheckBox2);
        linearLayout.addView(editText);
        materialAlertDialogBuilder.setView((View) linearLayout);
        materialAlertDialogBuilder.setPositiveButton((CharSequence) "保存", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.QQFontsRedirect$$ExternalSyntheticLambda2
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                QQFontsRedirect.onClick$lambda$8$lambda$7(editText, context, dialogInterface, i);
            }
        });
        materialAlertDialogBuilder.show();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$8$lambda$2$lambda$1(QQFontsRedirect qQFontsRedirect, CompoundButton compoundButton, boolean z) {
        qQFontsRedirect.setEnabled(z);
        qQFontsRedirect.configSetEnable(z);
        if (z) {
            qQFontsRedirect.startLoad();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$8$lambda$7(EditText editText, Context context, DialogInterface dialogInterface, int i) {
        String string = editText.getText().toString();
        if (string.length() == 0) {
            Toasts.error(context, "ID 不能为空");
        } else {
            ConfigManager.dPutInt("setting_cfg_value_fonts_redirect_id", Integer.parseInt(string));
            Toasts.success(context, "保存成功");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public final void setRandomFontMode(boolean z) {
        ConfigManager.dPutBoolean("setting_cfg_value_fonts_redirect_random_mode", Boolean.valueOf(z));
    }

    private final boolean isRandomFontMode() {
        return ConfigManager.dGetBoolean("setting_cfg_value_fonts_redirect_random_mode");
    }
}
