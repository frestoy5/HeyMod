package moe.ono.hooks.item.profile;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import com.lxj.xpopup.XPopup;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import kotlin.TuplesKt;
import kotlin.collections.CollectionsKt;
import kotlin.collections.MapsKt;
import kotlin.collections.SetsKt;
import kotlin.jvm.internal.DefaultConstructorMarker;
import kotlin.text.CharsKt;
import kotlin.text.StringsKt;
import moe.ono.hooks._base.BaseHookItem;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.Initiator;
import moe.ono.util.Logger;
import moe.ono.util.SyncUtils;
import moe.ono.util.Utils;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/* JADX INFO: compiled from: ProfileCardMenu.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "长按别人资料卡主页上的设置按钮呼出菜单，来源于awa", path = "资料卡/我要更多的信息2")
@SuppressLint({"DiscouragedApi"})
public final class ProfileCardMenuPorted extends BaseSwitchFunctionHookItem {
    static String QQ;
    private static final Map<Integer, String> statusMap;
    public static final Companion Companion = new Companion(null);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final LinkedHashMap<Integer, String> displayMap = MapsKt.linkedMapOf(TuplesKt.to(Integer.valueOf(20002), "昵称"), TuplesKt.to(Integer.valueOf(20026), "注册时间"), TuplesKt.to(Integer.valueOf(27394), "QID"), TuplesKt.to(Integer.valueOf(105), "等级"), TuplesKt.to(Integer.valueOf(20009), "性别"), TuplesKt.to(Integer.valueOf(20031), "生日"), TuplesKt.to(Integer.valueOf(102), "签名"), TuplesKt.to(Integer.valueOf(27372), "在线状态"), TuplesKt.to(Integer.valueOf(27406), "自定义状态"), TuplesKt.to(Integer.valueOf(20011), "手机号(邮箱)"), TuplesKt.to(Integer.valueOf(20016), "手机号"), TuplesKt.to(Integer.valueOf(20021), "学校"), TuplesKt.to(Integer.valueOf(20003), "国家"), TuplesKt.to(Integer.valueOf(20004), "省份"), TuplesKt.to(Integer.valueOf(20006), "地区(可能是)"), TuplesKt.to(Integer.valueOf(20020), "城市"), TuplesKt.to(Integer.valueOf(20037), "年龄"), TuplesKt.to(Integer.valueOf(101), "头像(尺寸640)"));

    /**
     * 供长按菜单调用的静态入口。JADX 产物把该方法挂在 Companion 实例上，
     * 而 Kotlin 侧无法把 {@code ProfileCardMenuPorted.Companion} 解析成字段（会先命中同名嵌套类），
     * 因此这里转发一层。
     */
    public static String profileToStringStatic(String raw) throws JSONException {
        return Companion.profileToString(raw);
    }

    private final void hookTargetActivity(final Activity activity) {
        SyncUtils.postDelayed(new Runnable() { // from class: moe.ono.hooks.item.profile.ProfileCardMenuPorted$$ExternalSyntheticLambda3
            @Override // java.lang.Runnable
            public final void run() {
                ProfileCardMenuPorted.hookTargetActivity$lambda$2(activity);
            }
        }, 100L);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void hookTargetActivity$lambda$2(final Activity activity) {
        new Thread(new Runnable() { // from class: moe.ono.hooks.item.profile.ProfileCardMenuPorted$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                ProfileCardMenuPorted.hookTargetActivity$lambda$2$lambda$1(activity);
            }
        }).start();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void hookTargetActivity$lambda$2$lambda$1(Activity activity) {
        View foundViewByDesc = null;
        try {
            foundViewByDesc = Utils.getViewByDesc(activity, "设置", 2000);
        } catch (InterruptedException e) {
            Logger.e("查找设置按钮时出错: ", e);
        }
        final View viewByDesc = foundViewByDesc;
        if (viewByDesc != null) {
            mainHandler.post(new Runnable() { // from class: moe.ono.hooks.item.profile.ProfileCardMenuPorted$$ExternalSyntheticLambda2
                @Override // java.lang.Runnable
                public final void run() {
                    ProfileCardMenuPorted.hookTargetActivity$lambda$2$lambda$1$lambda$0(viewByDesc);
                }
            });
        } else {
            Logger.e("设置按钮未找到");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void hookTargetActivity$lambda$2$lambda$1$lambda$0(View view) {
        try {
            view.setOnLongClickListener(new onSettingLongClickListener());
        } catch (Exception unused) {
        }
    }

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        try {
            hookAfter(XposedHelpers.findMethodExact(Initiator.loadClass("com.tencent.mobileqq.profilecard.activity.FriendProfileCardActivity"), "doOnCreate", new Class[]{Bundle.class}), new BaseHookItem.HookAction() { // from class: moe.ono.hooks.item.profile.ProfileCardMenuPorted$$ExternalSyntheticLambda1
                @Override // moe.ono.hooks._base.BaseHookItem.HookAction
                public final void call(XC_MethodHook.MethodHookParam methodHookParam) {
                    ProfileCardMenuPorted.entry$lambda$3(ProfileCardMenuPorted.this, methodHookParam);
                }
            });
        } catch (ClassNotFoundException e) {
            Logger.e(getItemName(), e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void entry$lambda$3(ProfileCardMenuPorted profileCardMenu, XC_MethodHook.MethodHookParam methodHookParam) {
        Activity activity = (Activity) methodHookParam.thisObject;
        Intent intent = activity.getIntent();
        if (intent != null) {
            intent.getExtras();
            QQ = Companion.extractUinFromAllInOneString(String.valueOf(intent.getParcelableExtra("AllInOne")));
        } else {
            Logger.d("Intent is null");
        }
        profileCardMenu.hookTargetActivity(activity);
    }

    /* JADX INFO: compiled from: ProfileCardMenu.kt */
    public static final class onSettingLongClickListener implements View.OnLongClickListener {
        @Override // android.view.View.OnLongClickListener
        public boolean onLongClick(View view) {
            Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(view.getContext());
            new XPopup.Builder(contextCreateAppCompatContext).hasShadowBg(Boolean.FALSE).atView(view).asAttachList(new String[]{"查看等级", "尝试获取详细信息", "查找共同群", "查询模块信息"}, new int[0], new ProfileCardMenuPortedListener(view, contextCreateAppCompatContext)).show();
            return true;
        }
    }

    /* JADX INFO: compiled from: ProfileCardMenu.kt */
    public static final class Companion {
        public /* synthetic */ Companion(DefaultConstructorMarker defaultConstructorMarker) {
            this();
        }

        private Companion() {
        }

        public final String profileToString(String str) throws JSONException {
            Object jSONObject = new JSONObject(str);
            HashMap map = new HashMap();
            collectCodes(jSONObject, map);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry entry : ProfileCardMenuPorted.displayMap.entrySet()) {
                int iM201unboximpl = ((Integer) entry.getKey()).intValue();
                String str2 = (String) entry.getValue();
                String str3 = (String) map.get(Integer.valueOf(iM201unboximpl));
                if (str3 == null) {
                    str3 = "—";
                }
                sb.append("- " + str2 + "\n> `````````````````` " + str3 + " ``````````````````\n");
            }
            return StringsKt.trimEnd(sb.toString()).toString();
        }

        private final void collectCodes(Object obj, Map<Integer, String> map) throws JSONException {
            String str;
            if (obj instanceof JSONObject) {
                JSONObject jSONObject = (JSONObject) obj;
                if (jSONObject.has("1") && jSONObject.has("2")) {
                    long jOptLong = jSONObject.optLong("1", -1L);
                    if (jOptLong > 0) {
                        int iM197constructorimpl = (int) jOptLong;
                        if (ProfileCardMenuPorted.displayMap.containsKey(Integer.valueOf(iM197constructorimpl)) && !SetsKt.setOf((Object[]) new Integer[]{Integer.valueOf(45160), Integer.valueOf(45161)}).contains(Integer.valueOf(iM197constructorimpl))) {
                            if (iM197constructorimpl != 102) {
                                obj = jSONObject.get("2");
                            }
                            String strM711parseValueqim9Vi0 = m711parseValueqim9Vi0(iM197constructorimpl, obj);
                            if (!StringsKt.isBlank(strM711parseValueqim9Vi0) && ((str = map.get(Integer.valueOf(iM197constructorimpl))) == null || StringsKt.isBlank(str))) {
                                map.put(Integer.valueOf(iM197constructorimpl), strM711parseValueqim9Vi0);
                            }
                        }
                    }
                }
                Iterator<String> itKeys = jSONObject.keys();
                while (itKeys.hasNext()) {
                    collectCodes(jSONObject.get(itKeys.next()), map);
                }
                return;
            }
            if (obj instanceof JSONArray) {
                JSONArray jSONArray = (JSONArray) obj;
                int length = jSONArray.length();
                for (int i = 0; i < length; i++) {
                    collectCodes(jSONArray.get(i), map);
                }
            }
        }

        @SuppressLint({"SimpleDateFormat"})
        /* JADX INFO: renamed from: parseValue-qim9Vi0, reason: not valid java name */
        private final String m711parseValueqim9Vi0(int i, Object obj) {
            long jLongValue;
            String strOptString = null;
            String string;
            String strOptString2;
            JSONObject jSONObjectOptJSONObject;
            if (i == 20009) {
                Number number = obj instanceof Number ? (Number) obj : null;
                Integer numValueOf = number != null ? Integer.valueOf(number.intValue()) : StringsKt.toIntOrNull(obj.toString());
                if (numValueOf != null && numValueOf.intValue() == 0) {
                    return "女";
                }
                return (numValueOf != null && numValueOf.intValue() == 1) ? "男" : "";
            }
            if (i == 20026) {
                Number number2 = obj instanceof Number ? (Number) obj : null;
                if (number2 != null) {
                    jLongValue = number2.longValue();
                } else {
                    Long longOrNull = StringsKt.toLongOrNull(obj.toString());
                    if (longOrNull == null) {
                        return "";
                    }
                    jLongValue = longOrNull.longValue();
                }
                SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                simpleDateFormat.setTimeZone(TimeZone.getTimeZone("Asia/Shanghai"));
                return simpleDateFormat.format(new Date(jLongValue * ((long) 1000)));
            }
            if (i == 20031) {
                String string2 = obj.toString();
                if (!StringsKt.startsWith(string2, "hex->", false) || string2.length() < 13) {
                    return "";
                }
                String strSubstring = string2.substring(5);
                return String.format("%04d-%02d-%02d", Arrays.copyOf(new Object[]{Integer.valueOf(Integer.parseInt(strSubstring.substring(0, 4), CharsKt.checkRadix(16))), Integer.valueOf(Integer.parseInt(strSubstring.substring(4, 6), CharsKt.checkRadix(16))), Integer.valueOf(Integer.parseInt(strSubstring.substring(6, 8), CharsKt.checkRadix(16)))}, 3));
            }
            if (i == 27372) {
                Map map = ProfileCardMenuPorted.statusMap;
                Number number3 = obj instanceof Number ? (Number) obj : null;
                String str = (String) map.get(number3 != null ? Integer.valueOf(number3.intValue()) : StringsKt.toIntOrNull(obj.toString()));
                if (str != null) {
                    return str;
                }
                return "状态码(" + obj + ")";
            }
            if (i == 27406) {
                JSONObject jSONObject = obj instanceof JSONObject ? (JSONObject) obj : null;
                strOptString = jSONObject != null ? jSONObject.optString("2") : null;
                if (strOptString == null) {
                    return "";
                }
            } else {
                switch (i) {
                    case 101:
                    case 103:
                        JSONObject jSONObject2 = obj instanceof JSONObject ? (JSONObject) obj : null;
                        string = jSONObject2 != null ? jSONObject2.optString("5") : null;
                        if (string == null) {
                            string = "";
                        }
                        if (StringsKt.isBlank(string)) {
                            return "";
                        }
                        if (StringsKt.endsWith(string, "&s=", false)) {
                            return string + "640";
                        }
                        return string;
                    case 102:
                        if (obj instanceof JSONObject) {
                            JSONObject jSONObject3 = (JSONObject) obj;
                            strOptString2 = jSONObject3.optString("2");
                            if (StringsKt.isBlank(strOptString2)) {
                                strOptString2 = jSONObject3.optString("5");
                            }
                            if (StringsKt.isBlank(strOptString2)) {
                                string = jSONObject3.toString();
                                return string;
                            }
                            return strOptString2;
                        }
                        return obj.toString();
                    case 104:
                        try {
                            JSONObject jSONObject4 = obj instanceof JSONObject ? (JSONObject) obj : null;
                            strOptString2 = (jSONObject4 == null || (jSONObjectOptJSONObject = jSONObject4.optJSONObject("1")) == null) ? null : jSONObjectOptJSONObject.optString("4");
                            if (strOptString2 != null) {
                                if (strOptString2.length() == 0) {
                                }
                                return strOptString2;
                            }
                            strOptString = jSONObject4 != null ? jSONObject4.toString(4) : null;
                            if (strOptString == null) {
                                return "";
                            }
                        } catch (Exception unused) {
                            string = obj.toString();
                        }
                        break;
                    default:
                        return obj.toString();
                }
            }
            return strOptString;
        }

        public final String extractUinFromAllInOneString(String str) {
            Matcher matcher = Pattern.compile("uin='(\\d+)'").matcher(str);
            if (matcher.find()) {
                return matcher.group(1);
            }
            return null;
        }
    }

    static {
        Map mapCreateMapBuilder = MapsKt.createMapBuilder();
        mapCreateMapBuilder.put(0, "离线");
        mapCreateMapBuilder.put(1, "在线");
        Iterator it = CollectionsKt.listOf((Object[]) new Integer[]{3, 268435459}).iterator();
        while (it.hasNext()) {
            mapCreateMapBuilder.put(Integer.valueOf(((Number) it.next()).intValue()), "离开");
        }
        mapCreateMapBuilder.put(4, "隐身/离线");
        mapCreateMapBuilder.put(5, "忙碌");
        mapCreateMapBuilder.put(6, "Q我吧");
        mapCreateMapBuilder.put(7, "请勿打扰");
        Iterator it2 = CollectionsKt.listOf((Object[]) new Integer[]{1770497, 270205953}).iterator();
        while (it2.hasNext()) {
            mapCreateMapBuilder.put(Integer.valueOf(((Number) it2.next()).intValue()), "恋爱中");
        }
        statusMap = MapsKt.build(mapCreateMapBuilder);
    }
}
