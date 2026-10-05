package moe.ono.hooks.item.chat;

import android.R;
import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.tencent.qqnt.kernel.nativeinterface.MsgElement;
import de.robv.android.xposed.XC_MethodHook;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import kotlin.Unit;
import kotlin.collections.CollectionsKt;
import kotlin.jvm.functions.Function2;
import kotlin.random.Random;
import kotlin.text.StringsKt;
import moe.ono.config.ConfigManager;
import moe.ono.constants.Constants;
import moe.ono.hooks._base.BaseClickableFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.QQSendMsgListener;
import moe.ono.hooks.base.util.Toasts;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.ContextUtils;
import moe.ono.util.Logger;
import moe.ono.util.Utils;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.ResponseBody;
import org.json.JSONObject;

/* JADX INFO: compiled from: ImageCustomPrompt.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "发送的图片自定义外显\n* 点击配置\n* 重启生效", path = "聊天与消息/图片自定义外显")
public final class ImageCustomPrompt extends BaseClickableFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        QQSendMsgListener.Companion.getListeners().add(new Function2() { // from class: moe.ono.hooks.item.chat.ImageCustomPrompt$$ExternalSyntheticLambda0
            @Override // kotlin.jvm.functions.Function2
            public final Object invoke(Object obj, Object obj2) {
                return ImageCustomPrompt.entry$lambda$1(ImageCustomPrompt.this, (XC_MethodHook.MethodHookParam) obj, (ArrayList) obj2);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final Unit entry$lambda$1(ImageCustomPrompt imageCustomPrompt, XC_MethodHook.MethodHookParam methodHookParam, ArrayList arrayList) {
        if (!imageCustomPrompt.configIsEnable()) {
            return Unit.INSTANCE;
        }
        String str = "setting_cfg_value_image_custom_prompt_content";
        if (ConfigManager.dGetString("setting_cfg_value_image_custom_prompt_content", "").length() == 0) {
            return Unit.INSTANCE;
        }
        Iterator it = arrayList.iterator();
        while (it.hasNext()) {
            MsgElement msgElement = (MsgElement) it.next();
            if (msgElement.getPicElement() != null) {
                if (ConfigManager.dGetInt("setting_cfg_value_image_custom_prompt_mode", 0) == 0) {
                    msgElement.getPicElement().summary = (String) CollectionsKt.random(StringsKt.split((CharSequence) ConfigManager.dGetString(str, ""), new String[]{"\n"}, false, 0), Random.Default);
                } else {
                    try {
                        String one = HitokotoCache.INSTANCE.getOne(ConfigManager.dGetString(str, ""), ConfigManager.dGetString("setting_cfg_value_image_custom_prompt_path", ""));
                        if (one != null && one.length() != 0) {
                            msgElement.getPicElement().summary = one;
                        }
                        Toasts.error(ContextUtils.getCurrentActivity(), "一言接口发生错误");
                        return Unit.INSTANCE;
                    } catch (Exception e) {
                        Logger.e(e);
                        Toasts.error(ContextUtils.getCurrentActivity(), "一言接口发生错误");
                    }
                }
            }
        }
        return Unit.INSTANCE;
    }

    @Override // moe.ono.hooks._base.BaseClickableFunctionHookItem
    public void onClick(Context context) {
        if (context == null) {
            return;
        }
        Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(context);
        final MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(contextCreateAppCompatContext);
        materialAlertDialogBuilder.setTitle((CharSequence) "图片自定义外显");
        final MaterialCheckBox materialCheckBox = new MaterialCheckBox(contextCreateAppCompatContext);
        materialCheckBox.setText("启用");
        materialCheckBox.setChecked(configIsEnable());
        final List listListOf = CollectionsKt.listOf((Object[]) new String[]{"请输入随机文本(一行一个)", "请输入每日一言 API"});
        int iDGetInt = ConfigManager.dGetInt("setting_cfg_value_image_custom_prompt_mode", 0);
        final EditText editText = new EditText(contextCreateAppCompatContext);
        editText.setHint((CharSequence) listListOf.get(iDGetInt));
        editText.setText(ConfigManager.dGetString("setting_cfg_value_image_custom_prompt_content", ""));
        final EditText editText2 = new EditText(contextCreateAppCompatContext);
        editText2.setHint("如果一言接口返回的是 JSON 在这里填路径 (如: 填 content 对应的是 {\"content\": \"内容\"} data.content 对应的是 {\"data\":{\"content\":\"内容\"}})");
        editText2.setText(ConfigManager.dGetString("setting_cfg_value_image_custom_prompt_path", ""));
        final AutoCompleteTextView autoCompleteTextView = new AutoCompleteTextView(contextCreateAppCompatContext);
        List listListOf2 = CollectionsKt.listOf((Object[]) new String[]{"本地随机文本", "每日一言 API"});
        autoCompleteTextView.setFocusable(false);
        autoCompleteTextView.setCursorVisible(false);
        autoCompleteTextView.setLongClickable(false);
        autoCompleteTextView.setKeyListener(null);
        autoCompleteTextView.setInputType(0);
        autoCompleteTextView.setTextIsSelectable(false);
        autoCompleteTextView.setCompoundDrawablesWithIntrinsicBounds(0, 0, com.google.android.material.R.drawable.mtrl_dropdown_arrow, 0);
        autoCompleteTextView.setCompoundDrawablePadding(16);
        autoCompleteTextView.setAdapter(new ArrayAdapter(contextCreateAppCompatContext, R.layout.simple_list_item_1, listListOf2));
        autoCompleteTextView.setText((CharSequence) listListOf2.get(iDGetInt), false);
        autoCompleteTextView.setOnClickListener(new View.OnClickListener() { // from class: moe.ono.hooks.item.chat.ImageCustomPrompt$$ExternalSyntheticLambda1
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                autoCompleteTextView.showDropDown();
            }
        });
        autoCompleteTextView.setOnItemClickListener(new AdapterView.OnItemClickListener() { // from class: moe.ono.hooks.item.chat.ImageCustomPrompt$$ExternalSyntheticLambda2
            @Override // android.widget.AdapterView.OnItemClickListener
            public final void onItemClick(AdapterView adapterView, View view, int i, long j) {
                ImageCustomPrompt.onClick$lambda$7$lambda$6(editText, listListOf, adapterView, view, i, j);
            }
        });
        TextView textView = new TextView(contextCreateAppCompatContext);
        textView.setText("选择外显内容获取模式");
        textView.setTextSize(15.0f);
        textView.setPadding(0, 24, 0, 8);
        LinearLayout linearLayout = new LinearLayout(contextCreateAppCompatContext);
        linearLayout.setOrientation(1);
        linearLayout.addView(materialCheckBox);
        linearLayout.addView(textView);
        linearLayout.addView(autoCompleteTextView);
        linearLayout.addView(editText);
        linearLayout.addView(editText2);
        materialAlertDialogBuilder.setView((View) linearLayout);
        materialAlertDialogBuilder.setPositiveButton((CharSequence) "确定", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ImageCustomPrompt$$ExternalSyntheticLambda3
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                ImageCustomPrompt.onClick$lambda$10(editText, materialAlertDialogBuilder, ImageCustomPrompt.this, materialCheckBox, editText2, dialogInterface, i);
            }
        });
        materialAlertDialogBuilder.setNeutralButton((CharSequence) "清空一言缓存", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ImageCustomPrompt$$ExternalSyntheticLambda4
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                ImageCustomPrompt.onClick$lambda$11(materialAlertDialogBuilder, dialogInterface, i);
            }
        });
        materialAlertDialogBuilder.setNegativeButton((CharSequence) "取消", (DialogInterface.OnClickListener) null);
        materialAlertDialogBuilder.show();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$7$lambda$6(EditText editText, List list, AdapterView adapterView, View view, int i, long j) {
        ConfigManager.dPutInt("setting_cfg_value_image_custom_prompt_mode", i);
        editText.setHint((CharSequence) list.get(i));
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$10(EditText editText, MaterialAlertDialogBuilder materialAlertDialogBuilder, ImageCustomPrompt imageCustomPrompt, MaterialCheckBox materialCheckBox, EditText editText2, DialogInterface dialogInterface, int i) {
        if (editText.getText().toString().length() == 0) {
            Toasts.error(materialAlertDialogBuilder.getContext(), "内容或接口不能为空");
            return;
        }
        ConfigManager.dPutBoolean(Constants.PrekClickableXXX + imageCustomPrompt.getPath(), Boolean.valueOf(materialCheckBox.isChecked()));
        ConfigManager.dPutString("setting_cfg_value_image_custom_prompt_content", editText.getText().toString());
        ConfigManager.dPutString("setting_cfg_value_image_custom_prompt_path", editText2.getText().toString());
        Toasts.success(materialAlertDialogBuilder.getContext(), "保存成功, 重启生效");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void onClick$lambda$11(MaterialAlertDialogBuilder materialAlertDialogBuilder, DialogInterface dialogInterface, int i) {
        HitokotoCache.INSTANCE.clear();
        Toasts.success(materialAlertDialogBuilder.getContext(), "缓存已清空");
    }

    /* JADX INFO: compiled from: ImageCustomPrompt.kt */
    public static final class HitokotoCache {
        private static final int FETCH_COUNT = 10;
        private static final int LOW_WATER_MARK = 5;
        private static final String PREF_KEY = "image_custom_prompt_hitokoto_cache";
        public static final HitokotoCache INSTANCE = new HitokotoCache();
        private static final Object lock = new Object();

        private HitokotoCache() {
        }

        public final String getOne(final String str, final String str2) {
            synchronized (lock) {
                try {
                    HitokotoCache hitokotoCache = INSTANCE;
                    List<String> mutableList = CollectionsKt.toMutableList((Collection) hitokotoCache.loadCache());
                    if (mutableList.size() <= 5) {
                        new Thread(new Runnable() { // from class: moe.ono.hooks.item.chat.ImageCustomPrompt$HitokotoCache$$ExternalSyntheticLambda0
                            @Override // java.lang.Runnable
                            public final void run() {
                                ImageCustomPrompt.HitokotoCache.getOne$lambda$1$lambda$0(str, str2);
                            }
                        }).start();
                    }
                    if (mutableList.isEmpty()) {
                        return hitokotoCache.fetchOnce(str, str2);
                    }
                    String strRemove = mutableList.remove(0);
                    hitokotoCache.saveCache(mutableList);
                    return strRemove;
                } catch (Throwable th) {
                    throw th;
                }
            }
        }

        /* JADX INFO: Access modifiers changed from: private */
        public static final void getOne$lambda$1$lambda$0(String str, String str2) {
            INSTANCE.fetchAndAppend(str, str2);
        }

        private final void fetchAndAppend(String str, String str2) {
            synchronized (lock) {
                try {
                    List<String> mutableList = CollectionsKt.toMutableList((Collection) INSTANCE.loadCache());
                    for (int i = 0; i < 10; i++) {
                        String strFetchOnce = INSTANCE.fetchOnce(str, str2);
                        if (strFetchOnce != null) {
                            mutableList.add(strFetchOnce);
                        }
                    }
                    INSTANCE.saveCache(mutableList);
                    Unit unit = Unit.INSTANCE;
                } catch (Throwable th) {
                    throw th;
                }
            }
        }

        private final String fetchOnce(String str, String str2) {
            String strString;
            try {
                ResponseBody responseBodyBody = new OkHttpClient().newCall(new Request.Builder().url(str).get().build()).execute().body();
                if (responseBodyBody != null && (strString = responseBodyBody.string()) != null) {
                    if (str2.length() != 0) {
                        Object objDeepGet = Utils.deepGet(new JSONObject(strString), str2, "");
                        if (!(objDeepGet instanceof String)) {
                            return null;
                        }
                        strString = (String) objDeepGet;
                    }
                    return strString;
                }
                return null;
            } catch (Exception e) {
                Logger.e(e);
                return null;
            }
        }

        private final List<String> loadCache() {
            String strDGetString = ConfigManager.dGetString(PREF_KEY, "");
            if (strDGetString.length() == 0) {
                return CollectionsKt.emptyList();
            }
            List listSplit = StringsKt.split((CharSequence) strDGetString, new String[]{"\n"}, false, 0);
            ArrayList arrayList = new ArrayList();
            for (Object obj : listSplit) {
                if (!StringsKt.isBlank((String) obj)) {
                    arrayList.add(obj);
                }
            }
            return arrayList;
        }

        private final void saveCache(List<String> list) {
            ConfigManager.dPutString(PREF_KEY, CollectionsKt.joinToString(list, "\n", "", "", -1, "...", null));
        }

        public final void clear() {
            ConfigManager.dPutString(PREF_KEY, "");
        }
    }
}
