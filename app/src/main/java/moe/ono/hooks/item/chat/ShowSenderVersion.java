package moe.ono.hooks.item.chat;

import android.content.Context;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import moe.ono.bridge.ntapi.ChatTypeConstants;
import moe.ono.config.ConfigManager;
import moe.ono.ext.KotlinxKt;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.QQMessageViewListener;
import moe.ono.hooks.base.api.QQMsgViewAdapter;
import moe.ono.hooks.base.util.Toasts;
import moe.ono.loader.hookapi.IShortcutMenu;
import moe.ono.reflex.FieldUtils;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.AppRuntimeHelper;
import moe.ono.util.FunProtoData;
import moe.ono.util.Logger;
import moe.ono.util.Session;
import moe.ono.util.SyncUtils;

/* JADX INFO: compiled from: ShowSenderVersion.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "在消息下方显示发送者的版本号", path = "聊天与消息/显示发送者版本号")
public final class ShowSenderVersion extends BaseSwitchFunctionHookItem {
    private static volatile boolean retrying;
    private final int ID_ADD_TEXTVIEW = 1131792;
    public static final Companion Companion = new Companion();
    private static JSONObject subid = new JSONObject();
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static final Runnable retryRunnable = new Runnable() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$$ExternalSyntheticLambda0
        @Override
        public void run() {
            try {
                loadLocalSubId();
            } catch (Exception e) {
                Logger.e(e);
            } finally {
                retrying = false;
                handler.removeCallbacks(retryRunnable);
            }
        }
    };

    private static void addSubIdEntry(JSONObject jsonObject, String key, long subId, String version) throws JSONException {
        JSONArray array = jsonObject.getJSONArray(key);
        JSONObject entry = new JSONObject();
        entry.put("subid", subId);
        entry.put("version", version);
        array.put(entry);
    }

    private static void addSupplementalSubIds(JSONObject jsonObject) throws JSONException {
        addSubIdEntry(jsonObject, "watch", 537065138L, "2.0.8");
        addSubIdEntry(jsonObject, "macos", 537128930L, "5.8.9");
        addSubIdEntry(jsonObject, "mobile_old", 537117052L, "iOS 8.8.88");
        addSubIdEntry(jsonObject, "mobile_old", 537151363L, "iPad 8.9.33");
        addSubIdEntry(jsonObject, "mobile_old", 537152242L, "Android Pad 8.9.35");
        addSubIdEntry(jsonObject, "mobile_old", 537153294L, "Android 8.9.35");
        addSubIdEntry(jsonObject, "mobile_old", 537164840L, "Android 8.9.63");
        addSubIdEntry(jsonObject, "mobile_old", 537118044L, "Android Pad 8.8.88");
    }

    public static void loadLocalSubId() throws JSONException {
        JSONObject jsonObject = new JSONObject("{\"mobile\":[{\"subid\":537378240,\"version\":\"9.3.30\"},{\"subid\":537375290,\"version\":\"9.3.25\"},{\"subid\":537372138,\"version\":\"9.3.20\"},{\"subid\":537369800,\"version\":\"9.3.15\"},{\"subid\":537367462,\"version\":\"9.3.10\"},{\"subid\":537365124,\"version\":\"9.3.5\"},{\"subid\":537360256,\"version\":\"9.3.0\"},{\"subid\":537357472,\"version\":\"9.2.95\"},{\"subid\":537353947,\"version\":\"9.2.90\"},{\"subid\":537351303,\"version\":\"9.2.85\"},{\"subid\":537348294,\"version\":\"9.2.80\"},{\"subid\":537344684,\"version\":\"9.2.75\"},{\"subid\":537341686,\"version\":\"9.2.70\"},{\"subid\":537339354,\"version\":\"9.2.66\"},{\"subid\":537339042,\"version\":\"9.2.65\"},{\"subid\":537335432,\"version\":\"9.2.60\"},{\"subid\":537333094,\"version\":\"9.2.55\"},{\"subid\":537330096,\"version\":\"9.2.50\"},{\"subid\":537327452,\"version\":\"9.2.35\"},{\"subid\":537324432,\"version\":\"9.2.30\"},{\"subid\":537323304,\"version\":\"9.2.27\"},{\"subid\":537315787,\"version\":\"9.2.20\"},{\"subid\":537312177,\"version\":\"9.2.15\"},{\"subid\":537309839,\"version\":\"9.2.10\"},{\"subid\":537306613,\"version\":\"9.2.5\"},{\"subid\":537303053,\"version\":\"9.2.0\"},{\"subid\":537301751,\"version\":\"9.1.97\"},{\"subid\":537297273,\"version\":\"9.1.95\"},{\"subid\":537294919,\"version\":\"9.1.91\"},{\"subid\":537294607,\"version\":\"9.1.90\"},{\"subid\":537288308,\"version\":\"9.1.75\"},{\"subid\":537285948,\"version\":\"9.1.70\"},{\"subid\":537278303,\"version\":\"9.1.65\"},{\"subid\":537275637,\"version\":\"9.1.60\"},{\"subid\":537272836,\"version\":\"9.1.55\"},{\"subid\":537270032,\"version\":\"9.1.50\"},{\"subid\":537262716,\"version\":\"9.1.31\"},{\"subid\":537262560,\"version\":\"9.1.30\"},{\"subid\":537260031,\"version\":\"9.1.25\"},{\"subid\":537257415,\"version\":\"9.1.20\"},{\"subid\":537254306,\"version\":\"9.1.16\"},{\"subid\":537254150,\"version\":\"9.1.15\"},{\"subid\":537251381,\"version\":\"9.1.10\"},{\"subid\":537247780,\"version\":\"9.1.5\"},{\"subid\":537244894,\"version\":\"9.1.0\"}],\"watch\":[{\"subid\":537258298,\"version\":\"9.0.5\"}],\"tim\":[{\"subid\":537298352,\"version\":\"4.1.0\"},{\"subid\":537298410,\"version\":\"4.1.0\"},{\"subid\":537063883,\"version\":\"2.5.4\"}],\"windows\":[{\"subid\":537291048,\"version\":\"9.9.19\"},{\"subid\":537138217,\"version\":\"9.9.2\"},{\"subid\":537246092,\"version\":\"9.9.15\"},{\"subid\":537249321,\"version\":\"9.9.15\"},{\"subid\":537249739,\"version\":\"9.9.16\"},{\"subid\":537249775,\"version\":\"9.9.16\"},{\"subid\":537249813,\"version\":\"9.9.16\"},{\"subid\":537249875,\"version\":\"9.9.16\"},{\"subid\":537255812,\"version\":\"9.9.16\"},{\"subid\":537258389,\"version\":\"9.9.17\"},{\"subid\":537258439,\"version\":\"9.9.17\"},{\"subid\":537263796,\"version\":\"9.9.17\"},{\"subid\":537266450,\"version\":\"9.9.17\"},{\"subid\":537266500,\"version\":\"9.9.17\"},{\"subid\":537271194,\"version\":\"9.9.18\"},{\"subid\":537271244,\"version\":\"9.9.18\"},{\"subid\":537271294,\"version\":\"9.9.18\"},{\"subid\":537273874,\"version\":\"9.9.18\"},{\"subid\":537273974,\"version\":\"9.9.18\"},{\"subid\":537279209,\"version\":\"9.9.19\"},{\"subid\":537279260,\"version\":\"9.9.19\"},{\"subid\":537282256,\"version\":\"9.9.19\"},{\"subid\":537282307,\"version\":\"9.9.19\"},{\"subid\":537290691,\"version\":\"9.9.19\"},{\"subid\":537290742,\"version\":\"9.9.19\"},{\"subid\":537291347,\"version\":\"9.9.19\"},{\"subid\":537291398,\"version\":\"9.9.19\"},{\"subid\":537295977,\"version\":\"9.9.20\"},{\"subid\":537298473,\"version\":\"9.9.20\"},{\"subid\":537304071,\"version\":\"9.9.20\"},{\"subid\":537304122,\"version\":\"9.9.20\"},{\"subid\":537304173,\"version\":\"9.9.20\"},{\"subid\":537304224,\"version\":\"9.9.20\"},{\"subid\":537307604,\"version\":\"9.9.21\"},{\"subid\":537307655,\"version\":\"9.9.21\"},{\"subid\":537313855,\"version\":\"9.9.21\"},{\"subid\":537313906,\"version\":\"9.9.21\"},{\"subid\":537314212,\"version\":\"9.9.22\"},{\"subid\":537319804,\"version\":\"9.9.22\"},{\"subid\":537319855,\"version\":\"9.9.22\"},{\"subid\":537320110,\"version\":\"9.9.23\"},{\"subid\":537320161,\"version\":\"9.9.23\"},{\"subid\":537320212,\"version\":\"9.9.23\"},{\"subid\":537328470,\"version\":\"9.9.25\"},{\"subid\":537328521,\"version\":\"9.9.25\"},{\"subid\":537328623,\"version\":\"9.9.25\"},{\"subid\":537336450,\"version\":\"9.9.26\"},{\"subid\":537336603,\"version\":\"9.9.26\"},{\"subid\":537337416,\"version\":\"9.9.26\"},{\"subid\":537337569,\"version\":\"9.9.26\"},{\"subid\":537340060,\"version\":\"9.9.27\"},{\"subid\":537340213,\"version\":\"9.9.27\"},{\"subid\":537345855,\"version\":\"9.9.28\"},{\"subid\":537345957,\"version\":\"9.9.28\"},{\"subid\":537346872,\"version\":\"9.9.29\"},{\"subid\":537352474,\"version\":\"9.9.30\"},{\"subid\":537352525,\"version\":\"9.9.30\"},{\"subid\":537355779,\"version\":\"9.9.31\"},{\"subid\":537355830,\"version\":\"9.9.31\"},{\"subid\":537358739,\"version\":\"9.9.32\"},{\"subid\":537376308,\"version\":\"9.9.32\"}],\"macos\":[{\"subid\":537200848,\"version\":\"6.9.23\"},{\"subid\":537246115,\"version\":\"6.9.55\"},{\"subid\":537249367,\"version\":\"6.9.56\"},{\"subid\":537249826,\"version\":\"6.9.58\"},{\"subid\":537249863,\"version\":\"6.9.59\"},{\"subid\":537249961,\"version\":\"6.9.59\"},{\"subid\":537255836,\"version\":\"6.9.61\"},{\"subid\":537258401,\"version\":\"6.9.62\"},{\"subid\":537258463,\"version\":\"6.9.62\"},{\"subid\":537263820,\"version\":\"6.9.63\"},{\"subid\":537266474,\"version\":\"6.9.63\"},{\"subid\":537266524,\"version\":\"6.9.65\"},{\"subid\":537271218,\"version\":\"6.9.66\"},{\"subid\":537319829,\"version\":\"6.9.82\"},{\"subid\":537319880,\"version\":\"6.9.82\"},{\"subid\":537320135,\"version\":\"6.9.83\"},{\"subid\":537320186,\"version\":\"6.9.83\"},{\"subid\":537320237,\"version\":\"6.9.85\"},{\"subid\":537328495,\"version\":\"6.9.86\"},{\"subid\":537328546,\"version\":\"6.9.86\"},{\"subid\":537328648,\"version\":\"6.9.86\"},{\"subid\":537337594,\"version\":\"6.9.88\"},{\"subid\":537345879,\"version\":\"6.9.90\"},{\"subid\":537346896,\"version\":\"6.9.93\"}],\"linux\":[{\"subid\":537345891,\"version\":\"3.2.26\"},{\"subid\":537258424,\"version\":\"3.2.15\"},{\"subid\":537246140,\"version\":\"3.2.12\"},{\"subid\":537249393,\"version\":\"3.2.12\"},{\"subid\":537249787,\"version\":\"3.2.13\"},{\"subid\":537249848,\"version\":\"3.2.13\"},{\"subid\":537249913,\"version\":\"3.2.13\"},{\"subid\":537249996,\"version\":\"3.2.13\"},{\"subid\":537255847,\"version\":\"3.2.13\"},{\"subid\":537258413,\"version\":\"3.2.15\"},{\"subid\":537258474,\"version\":\"3.2.15\"},{\"subid\":537263831,\"version\":\"3.2.15\"},{\"subid\":537266485,\"version\":\"3.2.15\"},{\"subid\":537266535,\"version\":\"3.2.15\"},{\"subid\":537271229,\"version\":\"3.2.16\"},{\"subid\":537271279,\"version\":\"3.2.16\"},{\"subid\":537271329,\"version\":\"3.2.16\"},{\"subid\":537273909,\"version\":\"3.2.16\"},{\"subid\":537274009,\"version\":\"3.2.16\"},{\"subid\":537279245,\"version\":\"3.2.17\"},{\"subid\":537279296,\"version\":\"3.2.17\"},{\"subid\":537282292,\"version\":\"3.2.17\"},{\"subid\":537282343,\"version\":\"3.2.17\"},{\"subid\":537290727,\"version\":\"3.2.17\"},{\"subid\":537291084,\"version\":\"3.2.17\"},{\"subid\":537291383,\"version\":\"3.2.17\"},{\"subid\":537296013,\"version\":\"3.2.18\"},{\"subid\":537298509,\"version\":\"3.2.18\"},{\"subid\":537304107,\"version\":\"3.2.18\"},{\"subid\":537304158,\"version\":\"3.2.18\"},{\"subid\":537304210,\"version\":\"3.2.18\"},{\"subid\":537304261,\"version\":\"3.2.18\"},{\"subid\":537307640,\"version\":\"3.2.19\"},{\"subid\":537307691,\"version\":\"3.2.19\"},{\"subid\":537313891,\"version\":\"3.2.19\"},{\"subid\":537313942,\"version\":\"3.2.19\"},{\"subid\":537319840,\"version\":\"3.2.20\"},{\"subid\":537319891,\"version\":\"3.2.20\"},{\"subid\":537320197,\"version\":\"3.2.21\"},{\"subid\":537320248,\"version\":\"3.2.21\"},{\"subid\":537328659,\"version\":\"3.2.22\"},{\"subid\":537336639,\"version\":\"3.2.23\"},{\"subid\":537340249,\"version\":\"3.2.25\"},{\"subid\":537345994,\"version\":\"3.2.26\"},{\"subid\":537346908,\"version\":\"3.2.27\"},{\"subid\":537352510,\"version\":\"3.2.28\"},{\"subid\":537355867,\"version\":\"3.2.29\"},{\"subid\":537358775,\"version\":\"3.2.30\"},{\"subid\":537376344,\"version\":\"3.2.30\"}],\"mobile_old\":[]}");
        subid = jsonObject;
        addSupplementalSubIds(jsonObject);
        ConfigManager.dPutString("setting_cfg_value_subid", "{\"mobile\":[{\"subid\":537378240,\"version\":\"9.3.30\"},{\"subid\":537375290,\"version\":\"9.3.25\"},{\"subid\":537372138,\"version\":\"9.3.20\"},{\"subid\":537369800,\"version\":\"9.3.15\"},{\"subid\":537367462,\"version\":\"9.3.10\"},{\"subid\":537365124,\"version\":\"9.3.5\"},{\"subid\":537360256,\"version\":\"9.3.0\"},{\"subid\":537357472,\"version\":\"9.2.95\"},{\"subid\":537353947,\"version\":\"9.2.90\"},{\"subid\":537351303,\"version\":\"9.2.85\"},{\"subid\":537348294,\"version\":\"9.2.80\"},{\"subid\":537344684,\"version\":\"9.2.75\"},{\"subid\":537341686,\"version\":\"9.2.70\"},{\"subid\":537339354,\"version\":\"9.2.66\"},{\"subid\":537339042,\"version\":\"9.2.65\"},{\"subid\":537335432,\"version\":\"9.2.60\"},{\"subid\":537333094,\"version\":\"9.2.55\"},{\"subid\":537330096,\"version\":\"9.2.50\"},{\"subid\":537327452,\"version\":\"9.2.35\"},{\"subid\":537324432,\"version\":\"9.2.30\"},{\"subid\":537323304,\"version\":\"9.2.27\"},{\"subid\":537315787,\"version\":\"9.2.20\"},{\"subid\":537312177,\"version\":\"9.2.15\"},{\"subid\":537309839,\"version\":\"9.2.10\"},{\"subid\":537306613,\"version\":\"9.2.5\"},{\"subid\":537303053,\"version\":\"9.2.0\"},{\"subid\":537301751,\"version\":\"9.1.97\"},{\"subid\":537297273,\"version\":\"9.1.95\"},{\"subid\":537294919,\"version\":\"9.1.91\"},{\"subid\":537294607,\"version\":\"9.1.90\"},{\"subid\":537288308,\"version\":\"9.1.75\"},{\"subid\":537285948,\"version\":\"9.1.70\"},{\"subid\":537278303,\"version\":\"9.1.65\"},{\"subid\":537275637,\"version\":\"9.1.60\"},{\"subid\":537272836,\"version\":\"9.1.55\"},{\"subid\":537270032,\"version\":\"9.1.50\"},{\"subid\":537262716,\"version\":\"9.1.31\"},{\"subid\":537262560,\"version\":\"9.1.30\"},{\"subid\":537260031,\"version\":\"9.1.25\"},{\"subid\":537257415,\"version\":\"9.1.20\"},{\"subid\":537254306,\"version\":\"9.1.16\"},{\"subid\":537254150,\"version\":\"9.1.15\"},{\"subid\":537251381,\"version\":\"9.1.10\"},{\"subid\":537247780,\"version\":\"9.1.5\"},{\"subid\":537244894,\"version\":\"9.1.0\"}],\"watch\":[{\"subid\":537258298,\"version\":\"9.0.5\"}],\"tim\":[{\"subid\":537298352,\"version\":\"4.1.0\"},{\"subid\":537298410,\"version\":\"4.1.0\"},{\"subid\":537063883,\"version\":\"2.5.4\"}],\"windows\":[{\"subid\":537291048,\"version\":\"9.9.19\"},{\"subid\":537138217,\"version\":\"9.9.2\"},{\"subid\":537246092,\"version\":\"9.9.15\"},{\"subid\":537249321,\"version\":\"9.9.15\"},{\"subid\":537249739,\"version\":\"9.9.16\"},{\"subid\":537249775,\"version\":\"9.9.16\"},{\"subid\":537249813,\"version\":\"9.9.16\"},{\"subid\":537249875,\"version\":\"9.9.16\"},{\"subid\":537255812,\"version\":\"9.9.16\"},{\"subid\":537258389,\"version\":\"9.9.17\"},{\"subid\":537258439,\"version\":\"9.9.17\"},{\"subid\":537263796,\"version\":\"9.9.17\"},{\"subid\":537266450,\"version\":\"9.9.17\"},{\"subid\":537266500,\"version\":\"9.9.17\"},{\"subid\":537271194,\"version\":\"9.9.18\"},{\"subid\":537271244,\"version\":\"9.9.18\"},{\"subid\":537271294,\"version\":\"9.9.18\"},{\"subid\":537273874,\"version\":\"9.9.18\"},{\"subid\":537273974,\"version\":\"9.9.18\"},{\"subid\":537279209,\"version\":\"9.9.19\"},{\"subid\":537279260,\"version\":\"9.9.19\"},{\"subid\":537282256,\"version\":\"9.9.19\"},{\"subid\":537282307,\"version\":\"9.9.19\"},{\"subid\":537290691,\"version\":\"9.9.19\"},{\"subid\":537290742,\"version\":\"9.9.19\"},{\"subid\":537291347,\"version\":\"9.9.19\"},{\"subid\":537291398,\"version\":\"9.9.19\"},{\"subid\":537295977,\"version\":\"9.9.20\"},{\"subid\":537298473,\"version\":\"9.9.20\"},{\"subid\":537304071,\"version\":\"9.9.20\"},{\"subid\":537304122,\"version\":\"9.9.20\"},{\"subid\":537304173,\"version\":\"9.9.20\"},{\"subid\":537304224,\"version\":\"9.9.20\"},{\"subid\":537307604,\"version\":\"9.9.21\"},{\"subid\":537307655,\"version\":\"9.9.21\"},{\"subid\":537313855,\"version\":\"9.9.21\"},{\"subid\":537313906,\"version\":\"9.9.21\"},{\"subid\":537314212,\"version\":\"9.9.22\"},{\"subid\":537319804,\"version\":\"9.9.22\"},{\"subid\":537319855,\"version\":\"9.9.22\"},{\"subid\":537320110,\"version\":\"9.9.23\"},{\"subid\":537320161,\"version\":\"9.9.23\"},{\"subid\":537320212,\"version\":\"9.9.23\"},{\"subid\":537328470,\"version\":\"9.9.25\"},{\"subid\":537328521,\"version\":\"9.9.25\"},{\"subid\":537328623,\"version\":\"9.9.25\"},{\"subid\":537336450,\"version\":\"9.9.26\"},{\"subid\":537336603,\"version\":\"9.9.26\"},{\"subid\":537337416,\"version\":\"9.9.26\"},{\"subid\":537337569,\"version\":\"9.9.26\"},{\"subid\":537340060,\"version\":\"9.9.27\"},{\"subid\":537340213,\"version\":\"9.9.27\"},{\"subid\":537345855,\"version\":\"9.9.28\"},{\"subid\":537345957,\"version\":\"9.9.28\"},{\"subid\":537346872,\"version\":\"9.9.29\"},{\"subid\":537352474,\"version\":\"9.9.30\"},{\"subid\":537352525,\"version\":\"9.9.30\"},{\"subid\":537355779,\"version\":\"9.9.31\"},{\"subid\":537355830,\"version\":\"9.9.31\"},{\"subid\":537358739,\"version\":\"9.9.32\"},{\"subid\":537376308,\"version\":\"9.9.32\"}],\"macos\":[{\"subid\":537200848,\"version\":\"6.9.23\"},{\"subid\":537246115,\"version\":\"6.9.55\"},{\"subid\":537249367,\"version\":\"6.9.56\"},{\"subid\":537249826,\"version\":\"6.9.58\"},{\"subid\":537249863,\"version\":\"6.9.59\"},{\"subid\":537249961,\"version\":\"6.9.59\"},{\"subid\":537255836,\"version\":\"6.9.61\"},{\"subid\":537258401,\"version\":\"6.9.62\"},{\"subid\":537258463,\"version\":\"6.9.62\"},{\"subid\":537263820,\"version\":\"6.9.63\"},{\"subid\":537266474,\"version\":\"6.9.63\"},{\"subid\":537266524,\"version\":\"6.9.65\"},{\"subid\":537271218,\"version\":\"6.9.66\"},{\"subid\":537319829,\"version\":\"6.9.82\"},{\"subid\":537319880,\"version\":\"6.9.82\"},{\"subid\":537320135,\"version\":\"6.9.83\"},{\"subid\":537320186,\"version\":\"6.9.83\"},{\"subid\":537320237,\"version\":\"6.9.85\"},{\"subid\":537328495,\"version\":\"6.9.86\"},{\"subid\":537328546,\"version\":\"6.9.86\"},{\"subid\":537328648,\"version\":\"6.9.86\"},{\"subid\":537337594,\"version\":\"6.9.88\"},{\"subid\":537345879,\"version\":\"6.9.90\"},{\"subid\":537346896,\"version\":\"6.9.93\"}],\"linux\":[{\"subid\":537345891,\"version\":\"3.2.26\"},{\"subid\":537258424,\"version\":\"3.2.15\"},{\"subid\":537246140,\"version\":\"3.2.12\"},{\"subid\":537249393,\"version\":\"3.2.12\"},{\"subid\":537249787,\"version\":\"3.2.13\"},{\"subid\":537249848,\"version\":\"3.2.13\"},{\"subid\":537249913,\"version\":\"3.2.13\"},{\"subid\":537249996,\"version\":\"3.2.13\"},{\"subid\":537255847,\"version\":\"3.2.13\"},{\"subid\":537258413,\"version\":\"3.2.15\"},{\"subid\":537258474,\"version\":\"3.2.15\"},{\"subid\":537263831,\"version\":\"3.2.15\"},{\"subid\":537266485,\"version\":\"3.2.15\"},{\"subid\":537266535,\"version\":\"3.2.15\"},{\"subid\":537271229,\"version\":\"3.2.16\"},{\"subid\":537271279,\"version\":\"3.2.16\"},{\"subid\":537271329,\"version\":\"3.2.16\"},{\"subid\":537273909,\"version\":\"3.2.16\"},{\"subid\":537274009,\"version\":\"3.2.16\"},{\"subid\":537279245,\"version\":\"3.2.17\"},{\"subid\":537279296,\"version\":\"3.2.17\"},{\"subid\":537282292,\"version\":\"3.2.17\"},{\"subid\":537282343,\"version\":\"3.2.17\"},{\"subid\":537290727,\"version\":\"3.2.17\"},{\"subid\":537291084,\"version\":\"3.2.17\"},{\"subid\":537291383,\"version\":\"3.2.17\"},{\"subid\":537296013,\"version\":\"3.2.18\"},{\"subid\":537298509,\"version\":\"3.2.18\"},{\"subid\":537304107,\"version\":\"3.2.18\"},{\"subid\":537304158,\"version\":\"3.2.18\"},{\"subid\":537304210,\"version\":\"3.2.18\"},{\"subid\":537304261,\"version\":\"3.2.18\"},{\"subid\":537307640,\"version\":\"3.2.19\"},{\"subid\":537307691,\"version\":\"3.2.19\"},{\"subid\":537313891,\"version\":\"3.2.19\"},{\"subid\":537313942,\"version\":\"3.2.19\"},{\"subid\":537319840,\"version\":\"3.2.20\"},{\"subid\":537319891,\"version\":\"3.2.20\"},{\"subid\":537320197,\"version\":\"3.2.21\"},{\"subid\":537320248,\"version\":\"3.2.21\"},{\"subid\":537328659,\"version\":\"3.2.22\"},{\"subid\":537336639,\"version\":\"3.2.23\"},{\"subid\":537340249,\"version\":\"3.2.25\"},{\"subid\":537345994,\"version\":\"3.2.26\"},{\"subid\":537346908,\"version\":\"3.2.27\"},{\"subid\":537352510,\"version\":\"3.2.28\"},{\"subid\":537355867,\"version\":\"3.2.29\"},{\"subid\":537358775,\"version\":\"3.2.30\"},{\"subid\":537376344,\"version\":\"3.2.30\"}],\"mobile_old\":[]}");
    }

    /* JADX INFO: compiled from: ShowSenderVersion.kt */
    public static final class Companion {
        private Companion() {
        }

        public JSONObject getSubid() {
            return ShowSenderVersion.subid;
        }

        public void setSubid(JSONObject jsonObject) {
            ShowSenderVersion.subid = jsonObject;
        }

        public void requestSubIdRetry(long delayMillis) {
            if (ShowSenderVersion.retrying) {
                return;
            }
            ShowSenderVersion.retrying = true;
            ShowSenderVersion.handler.postDelayed(ShowSenderVersion.retryRunnable, delayMillis);
        }
    }

    public String checkMyVersion(long subId) throws JSONException {
        char kind;
        if (!subid.has("mobile")) {
            return "";
        }
        String subIdStr = String.valueOf(subId);
        JSONObject found = checkMyVersion$findBySubstring(subIdStr, subid.getJSONArray("mobile"));
        boolean anyMatch = true;
        boolean matched = found != null;
        if (matched || (found = checkMyVersion$findBySubstring(subIdStr, subid.getJSONArray("watch"))) == null) {
            kind = 1;
        } else {
            kind = 2;
            matched = true;
        }
        if (!matched && (found = checkMyVersion$findBySubstring(subIdStr, subid.getJSONArray("tim"))) != null) {
            kind = 3;
            matched = true;
        }
        if (!matched && (found = checkMyVersion$findByEquals(subIdStr, subid.getJSONArray("windows"))) != null) {
            kind = 5;
            matched = true;
        }
        if (!matched && (found = checkMyVersion$findByEquals(subIdStr, subid.getJSONArray("macos"))) != null) {
            kind = 6;
            matched = true;
        }
        if (!matched && (found = checkMyVersion$findByEquals(subIdStr, subid.getJSONArray("linux"))) != null) {
            kind = 4;
            matched = true;
        }
        if (matched || (found = checkMyVersion$findBySubstring(subIdStr, subid.getJSONArray("mobile_old"))) == null) {
            anyMatch = matched;
        } else {
            kind = 1;
        }
        if (!anyMatch) {
            return "未知QQ客户端 · SubID " + subIdStr;
        }
        if (found == null) {
            return "";
        }
        String version = found.optString("version", "未知");
        switch (kind) {
            case 1:
                return "QQ " + version;
            case 2:
                return "Watch QQ " + version;
            case 3:
                return "Tim " + version;
            case 4:
                return "Linux QQ " + version;
            case 5:
                return "Windows QQ " + version;
            case 6:
                return "MacOS QQ " + version;
            default:
                return "";
        }
    }

    private static boolean checkMyVersion$matchBySub(String subIdStr, long candidateSubId) {
        String candidate = String.valueOf(candidateSubId);
        return subIdStr.length() >= 6 && candidate.length() >= 6
                && subIdStr.substring(2, 6).equals(candidate.substring(2, 6));
    }

    private static JSONObject checkMyVersion$findBySubstring(String subIdStr, JSONArray array) throws JSONException {
        int length = array.length();
        for (int i = 0; i < length; i++) {
            JSONObject entry = array.getJSONObject(i);
            long candidateSubId = entry.optLong("subid", -1L);
            if (candidateSubId != -1 && checkMyVersion$matchBySub(subIdStr, candidateSubId)) {
                return entry;
            }
        }
        return null;
    }

    private static JSONObject checkMyVersion$findByEquals(String subIdStr, JSONArray array) throws JSONException {
        int length = array.length();
        for (int i = 0; i < length; i++) {
            JSONObject entry = array.getJSONObject(i);
            if (String.valueOf(entry.optLong("subid", -1L)).equals(subIdStr)) {
                return entry;
            }
        }
        return null;
    }

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) throws JSONException {
        loadLocalSubId();
        BottomShortcutMenu.getMenus().add(new SettingsMenu());
        QQMessageViewListener.Companion.addMessageViewUpdateListener(this, new QQMessageViewListener.OnChatViewUpdateListener() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion.entry.2
            @Override // moe.ono.hooks.base.api.QQMessageViewListener.OnChatViewUpdateListener
            public void onViewUpdateAfter(View view, Object msgRecord) {
                if (Session.cChatType != ChatTypeConstants.GROUP) {
                    return;
                }
                ViewGroup viewGroup = (ViewGroup) view;
                if (!QQMsgViewAdapter.Companion.hasContentMessage(viewGroup)) {
                    return;
                }
                try {
                    Class<?> cls = Long.TYPE;
                    long msgSeq = ((Number) FieldUtils.create(msgRecord).fieldName("msgSeq").fieldType(cls).firstValue(msgRecord)).longValue();
                    long msgRandom = ((Number) FieldUtils.create(msgRecord).fieldName("msgRandom").fieldType(cls).firstValue(msgRecord)).longValue();
                    long senderUin = ((Number) FieldUtils.create(msgRecord).fieldName("senderUin").fieldType(cls).firstValue(msgRecord)).longValue();
                    String key = "msg_push_" + senderUin + ":" + msgSeq + ":" + msgRandom;
                    FunProtoData funProtoData = new FunProtoData();
                    funProtoData.fromBytes(FunProtoData.getUnpPackage(KotlinxKt.hexToBytes(ConfigManager.cGetString(key, ""))));
                    // HeyMod 的监听器不带 awa 第三参容器，改用消息内容 View 作为挂载点
                    View contentView = QQMsgViewAdapter.getContentView(view);
                    ShowSenderVersion.this.addViewToQQMessageView(
                            contentView instanceof ViewGroup ? (ViewGroup) contentView : viewGroup,
                            senderUin, funProtoData.toJSON());
                } catch (Exception e) {
                    Logger.e(e);
                }
            }
        });
    }

    public final class SettingsMenu implements IShortcutMenu {
        public SettingsMenu() {
        }

        @Override // moe.ono.loader.hookapi.IShortcutMenu
        public boolean isAdd() {
            return ShowSenderVersion.this.configIsEnable();
        }

        @Override // moe.ono.loader.hookapi.IShortcutMenu
        public String getMenuName() {
            return "显示发送者版本号设置";
        }

        @Override // moe.ono.loader.hookapi.IShortcutMenu
        public void clickHandle(final Context context) {
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(context));
            builder.setTitle((CharSequence) "显示发送者版本号设置");
            builder.setMessage((CharSequence) "请选择你要干什么?");
            builder.setPositiveButton((CharSequence) "加载本地版本库", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda2
                @Override // android.content.DialogInterface.OnClickListener
                public void onClick(DialogInterface dialogInterface, int i) {
                    Companion.requestSubIdRetry(0L);
                    Toasts.info(context, "已重新加载本地版本库");
                }
            });
            builder.setNeutralButton((CharSequence) "删除本地 PB", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda3
                @Override // android.content.DialogInterface.OnClickListener
                public void onClick(DialogInterface dialogInterface, int i) {
                    SettingsMenu.this.deleteLocalPb(context);
                }
            });
            builder.setNegativeButton((CharSequence) "关闭", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda4
                @Override // android.content.DialogInterface.OnClickListener
                public void onClick(DialogInterface dialogInterface, int i) {
                }
            });
            builder.show();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void deleteLocalPb(final Context context) {
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(context));
            builder.setTitle((CharSequence) "加载中");
            builder.setMessage((CharSequence) "正在读取数据...");
            builder.setCancelable(false);
            final AlertDialog loadingDialog = builder.show();
            new Thread(new Runnable() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda7
                @Override
                public void run() {
                    SettingsMenu.this.collectMsgPushKeys(loadingDialog, context);
                }
            }).start();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void collectMsgPushKeys(final AlertDialog loadingDialog, final Context context) {
            Set<String> keys = ConfigManager.getCache().getAll().keySet();
            final ArrayList<String> targets = new ArrayList<>();
            for (String key : keys) {
                int colons = 0;
                for (int i = 0; i < key.length(); i++) {
                    if (key.charAt(i) == ':') {
                        colons++;
                    }
                }
                if (colons == 2) {
                    targets.add(key);
                }
            }
            SyncUtils.runOnUiThread(new Runnable() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda1
                @Override
                public void run() {
                    SettingsMenu.this.confirmDelete(loadingDialog, targets, context);
                }
            });
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void confirmDelete(AlertDialog loadingDialog, List<String> list, final Context context) {
            loadingDialog.dismiss();
            final List<String> targets = new ArrayList<>(list);
            final int size = targets.size();
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(context));
            builder.setTitle((CharSequence) ("发现 " + size + " 个数据"));
            builder.setMessage((CharSequence) "是否全部删除?");
            builder.setPositiveButton((CharSequence) "是", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda8
                @Override // android.content.DialogInterface.OnClickListener
                public void onClick(DialogInterface dialogInterface, int i) {
                    SettingsMenu.this.deleteAll(context, size, targets);
                }
            });
            builder.setNegativeButton((CharSequence) "否", (DialogInterface.OnClickListener) null);
            builder.show();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void deleteAll(final Context context, final int size, final List<String> targets) {
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(context));
            builder.setTitle((CharSequence) "删除中");
            builder.setMessage((CharSequence) ("已删除 0 / " + size));
            builder.setCancelable(false);
            final AlertDialog progressDialog = builder.show();
            new Thread(new Runnable() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda0
                @Override
                public void run() {
                    SettingsMenu.this.doDelete(targets, size, progressDialog, context);
                }
            }).start();
        }

        /* JADX INFO: Access modifiers changed from: private */
        public void doDelete(List<String> targets, final int size, final AlertDialog progressDialog, final Context context) {
            ConfigManager cache = ConfigManager.getCache();
            int index = 0;
            for (String key : targets) {
                cache.remove(key);
                index++;
                if (index % 100 == 0 || index == size) {
                    final int progress = index;
                    SyncUtils.runOnUiThread(new Runnable() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda5
                        @Override
                        public void run() {
                            progressDialog.setMessage("已删除 " + progress + " / " + size);
                        }
                    });
                }
            }
            cache.commit();
            SyncUtils.runOnUiThread(new Runnable() { // from class: moe.ono.hooks.item.chat.ShowSenderVersion$entry$1$$ExternalSyntheticLambda6
                @Override
                public void run() {
                    progressDialog.dismiss();
                    Toasts.success(context, "删除成功");
                }
            });
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public final void addViewToQQMessageView(ViewGroup linearLayout, long uin, JSONObject jsonObject) throws JSONException {
        if (uin == AppRuntimeHelper.getLongAccountUin()) {
            return;
        }
        if (!jsonObject.has("1")) {
            if (linearLayout.findViewById(this.ID_ADD_TEXTVIEW) != null) {
                linearLayout.removeView(linearLayout.findViewById(this.ID_ADD_TEXTVIEW));
                return;
            }
            return;
        }
        JSONObject jsonObject2 = jsonObject.getJSONObject("1");
        if (!jsonObject2.has("1")) {
            if (linearLayout.findViewById(this.ID_ADD_TEXTVIEW) != null) {
                linearLayout.removeView(linearLayout.findViewById(this.ID_ADD_TEXTVIEW));
                return;
            }
            return;
        }
        if (linearLayout.findViewById(this.ID_ADD_TEXTVIEW) != null) {
            TextView textView = (TextView) linearLayout.findViewById(this.ID_ADD_TEXTVIEW);
            try {
                if (checkMyVersion(jsonObject2.getJSONObject("1").getLong("4")).length() > 0) {
                    textView.setText(checkMyVersion(jsonObject2.getJSONObject("1").getLong("4")));
                } else {
                    linearLayout.removeView(textView);
                }
                return;
            } catch (Exception unused) {
                linearLayout.removeView(textView);
                return;
            }
        }
        TextView textView2 = new TextView(linearLayout.getContext());
        textView2.setId(this.ID_ADD_TEXTVIEW);
        textView2.setTextSize(15.0f);
        textView2.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        textView2.setTextColor(-1);
        try {
            textView2.setText(checkMyVersion(jsonObject2.getJSONObject("1").getLong("4")));
        } catch (Exception unused2) {
        }
        if (textView2.getText().length() > 0) {
            linearLayout.addView(textView2);
        }
    }
}
