package moe.ono.hooks.item.chat;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.tencent.qqnt.kernel.nativeinterface.MsgElement;
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord;
import com.tencent.qqnt.kernel.nativeinterface.PttElement;
import de.robv.android.xposed.XC_MethodHook;
import java.io.File;
import java.util.Collection;
import kotlin.Unit;
import kotlin.collections.CollectionsKt;
import kotlin.jvm.functions.Function0;
import moe.ono.R;
import moe.ono.config.ConfigManager;
import moe.ono.constants.Constants;
import moe.ono.creator.voicePanel.VoicePanel;
import moe.ono.dexkit.TargetManager;
import moe.ono.hooks._base.BaseClickableFunctionHookItem;
import moe.ono.hooks._base.BaseHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.util.Toasts;
import moe.ono.hooks.dispatcher.OnMenuBuilder;
import moe.ono.reflex.Reflex;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.AppRuntimeHelper;
import moe.ono.util.ContextUtils;
import moe.ono.util.CustomMenu;
import moe.ono.util.FileUtils;
import moe.ono.util.Logger;
import moe.ono.util.SyncUtils;

/* JADX INFO: compiled from: VoicePanelEntry.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "长按输入栏「语音」按钮，发送本地 .slk 或音频文件（MP3/WAV/OGG 等自动转换）awa", path = "聊天与消息/语音面板")
@SuppressLint({"DiscouragedApi"})
public final class VoicePanelEntry extends BaseClickableFunctionHookItem implements OnMenuBuilder {
    private final String[] targetTypes = {"com.tencent.mobileqq.aio.msglist.holder.component.ptt.AIOPttContentComponent"};

    private final String getSaveVoiceConfigKey() {
        return "setting_cfg_value_save_voice";
    }

    private final void hookVoiceBtn() {
        try {
            hookAfter(TargetManager.requireMethod(Constants.MethodCacheKey_ChatPanelBtn), new BaseHookItem.HookAction() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda9
                @Override // moe.ono.hooks._base.BaseHookItem.HookAction
                public final void call(XC_MethodHook.MethodHookParam methodHookParam) {
                    VoicePanelEntry.hookVoiceBtn$lambda$1(VoicePanelEntry.this, methodHookParam);
                }
            });
        } catch (Exception e) {
            Logger.e(getItemName(), e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void hookVoiceBtn$lambda$1(final VoicePanelEntry voicePanelEntry, XC_MethodHook.MethodHookParam methodHookParam) {
        LinearLayout linearLayout = (LinearLayout) methodHookParam.thisObject;
        int childCount = linearLayout.getChildCount();
        for (int i = 0; i < childCount; i++) {
            View childAt = linearLayout.getChildAt(i);
            if (childAt instanceof ImageView) {
                ImageView imageView = (ImageView) childAt;
                if (imageView.getContentDescription() != null && "语音".contentEquals(imageView.getContentDescription())) {
                    imageView.setOnLongClickListener(new View.OnLongClickListener() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda8
                        @Override // android.view.View.OnLongClickListener
                        public final boolean onLongClick(View view) {
                            return VoicePanelEntry.hookVoiceBtn$lambda$1$lambda$0(voicePanelEntry, view);
                        }
                    });
                }
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final boolean hookVoiceBtn$lambda$1$lambda$0(VoicePanelEntry voicePanelEntry, View view) {
        if (!voicePanelEntry.configIsEnable()) {
            return true;
        }
        VoicePanel.INSTANCE.show(view.getContext(), view);
        return true;
    }

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        hookVoiceBtn();
    }

    @Override // moe.ono.hooks._base.BaseClickableFunctionHookItem
    public void onClick(final Context context) {
        MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(context);
        materialAlertDialogBuilder.setTitle("语音面板");
        LinearLayout linearLayout = new LinearLayout(context);
        linearLayout.setOrientation(1);
        linearLayout.setPadding(16, 16, 16, 16);
        MaterialCheckBox materialCheckBox = new MaterialCheckBox(context);
        materialCheckBox.setText("启用");
        materialCheckBox.setChecked(isEnabled());
        MaterialCheckBox materialCheckBox2 = new MaterialCheckBox(context);
        materialCheckBox2.setText("保存语音");
        materialCheckBox2.setChecked(ConfigManager.dGetBoolean(getSaveVoiceConfigKey()));
        TextView textView = new TextView(context);
        textView.setText("保存语音功能需长按语音消息点击保存按钮");
        TextView textView2 = new TextView(context);
        textView2.setText("长按聊天栏「语音」按钮弹出面板，列出本地 .slk 或音频文件点击发送。\n\n音频目录：\n" + VoicePanel.DIR);
        MaterialButton materialButton = new MaterialButton(context);
        materialButton.setText("导入音频");
        materialButton.setOnClickListener(new View.OnClickListener() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda4
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                VoicePanelEntry.onClick$lambda$2(context, view);
            }
        });
        linearLayout.addView(materialCheckBox);
        linearLayout.addView(materialCheckBox2);
        linearLayout.addView(textView);
        linearLayout.addView(textView2);
        linearLayout.addView(materialButton);
        materialAlertDialogBuilder.setView((View) linearLayout);
        materialAlertDialogBuilder.setNegativeButton("关闭", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda5
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                dialogInterface.cancel();
            }
        });
        materialCheckBox.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda6
            @Override // android.widget.CompoundButton.OnCheckedChangeListener
            public final void onCheckedChanged(CompoundButton compoundButton, boolean z) {
                VoicePanelEntry.onClick$lambda$4(VoicePanelEntry.this, compoundButton, z);
            }
        });
        materialCheckBox2.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda7
            @Override // android.widget.CompoundButton.OnCheckedChangeListener
            public final void onCheckedChanged(CompoundButton compoundButton, boolean z) {
                VoicePanelEntry.onClick$lambda$5(VoicePanelEntry.this, compoundButton, z);
            }
        });
        materialAlertDialogBuilder.show();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$2(Context context, View view) {
        VoicePanel.INSTANCE.importAudio(context, null);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$4(VoicePanelEntry voicePanelEntry, CompoundButton compoundButton, boolean z) {
        ConfigManager.dPutBoolean(Constants.PrekClickableXXX + voicePanelEntry.getPath(), Boolean.valueOf(z));
        voicePanelEntry.setEnabled(z);
        if (z) {
            voicePanelEntry.startLoad();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$5(VoicePanelEntry voicePanelEntry, CompoundButton compoundButton, boolean z) {
        ConfigManager.dPutBoolean(voicePanelEntry.getSaveVoiceConfigKey(), Boolean.valueOf(z));
    }

    @Override // moe.ono.hooks.dispatcher.OnMenuBuilder
    public void onGetMenu(Object obj, String str, XC_MethodHook.MethodHookParam methodHookParam) {
        if (ConfigManager.dGetBoolean(getSaveVoiceConfigKey())) {
            Logger.d("asa");
            final MsgRecord msgRecord;
            try {
                msgRecord = (MsgRecord) Reflex.invokeVirtual(obj, "getMsgRecord", new Object[0]);
            } catch (Throwable t) {
                Logger.e(getItemName(), t);
                return;
            }
            methodHookParam.setResult(CollectionsKt.plus((Collection) CollectionsKt.listOf(CustomMenu.createItemIconNt(obj, "保存", R.drawable.ic_baseline_save_24, R.id.item_save_ptt, new Function0() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda1
                @Override // kotlin.jvm.functions.Function0
                public final Object invoke() {
                    return VoicePanelEntry.onGetMenu$lambda$11(msgRecord);
                }
            })), (Iterable) methodHookParam.getResult()));
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final Unit onGetMenu$lambda$11(MsgRecord msgRecord) {
        PttElement pttElement;
        String fileName;
        File parentFile;
        final Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(ContextUtils.getCurrentActivity());
        File externalFilesDir = contextCreateAppCompatContext.getExternalFilesDir(null);
        String absolutePath = (externalFilesDir == null || (parentFile = externalFilesDir.getParentFile()) == null) ? null : parentFile.getAbsolutePath();
        MsgElement msgElement = (MsgElement) msgRecord.getElements().get(0);
        if (msgElement == null || (pttElement = msgElement.getPttElement()) == null || (fileName = pttElement.getFileName()) == null) {
            return Unit.INSTANCE;
        }
        final String str = absolutePath + "/Tencent/MobileQQ/" + AppRuntimeHelper.getAccount() + "/ptt/" + fileName;
        MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(contextCreateAppCompatContext);
        materialAlertDialogBuilder.setTitle((CharSequence) "保存语音");
        final EditText editText = new EditText(contextCreateAppCompatContext);
        editText.setHint("请输入保存的语音文件名称(带后缀)");
        editText.setText(fileName);
        materialAlertDialogBuilder.setView((View) editText);
        materialAlertDialogBuilder.setPositiveButton((CharSequence) "保存", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda3
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                VoicePanelEntry.onGetMenu$lambda$11$lambda$10$lambda$9(contextCreateAppCompatContext, editText, str, dialogInterface, i);
            }
        });
        materialAlertDialogBuilder.setNegativeButton((CharSequence) "取消", (DialogInterface.OnClickListener) null);
        materialAlertDialogBuilder.show();
        return Unit.INSTANCE;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onGetMenu$lambda$11$lambda$10$lambda$9(final Context context, final EditText editText, final String str, DialogInterface dialogInterface, int i) {
        Toasts.info(context, "开始保存");
        new Thread(new Runnable() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                VoicePanelEntry.onGetMenu$lambda$11$lambda$10$lambda$9$lambda$8(editText, str, context);
            }
        }).start();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onGetMenu$lambda$11$lambda$10$lambda$9$lambda$8(EditText editText, String str, final Context context) {
        String string = editText.getText().toString();
        FileUtils.copy(str, VoicePanel.DIR + string);
        SyncUtils.post(new Runnable() { // from class: moe.ono.hooks.item.chat.VoicePanelEntry$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
                Toasts.info(context, "保存成功");
            }
        });
    }

    @Override // moe.ono.hooks.dispatcher.OnMenuBuilder
    public String[] getTargetTypes() {
        return this.targetTypes;
    }
}
