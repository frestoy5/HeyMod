package moe.ono.dexkit;

import static moe.ono.config.ConfigManager.cGetBoolean;
import static moe.ono.config.ConfigManager.cGetString;
import static moe.ono.config.ConfigManager.cPutBoolean;
import static moe.ono.config.ConfigManager.cPutString;
import static moe.ono.constants.Constants.ClazzCacheKey_AbstractQQCustomMenuItem;
import static moe.ono.constants.Constants.MethodCacheKey_AIOParam;
import static moe.ono.constants.Constants.MethodCacheKey_ChatPanelBtn;
import static moe.ono.constants.Constants.MethodCacheKey_InputRoot;
import static moe.ono.constants.Constants.MethodCacheKey_JumpParser;
import static moe.ono.constants.Constants.MethodCacheKey_MarkdownAIO;
import static moe.ono.constants.Constants.MethodCacheKey_getBuddyName;
import static moe.ono.constants.Constants.MethodCacheKey_getDiscussionMemberShowName;
import static moe.ono.util.Initiator.loadClass;
import static moe.ono.util.Utils.findMethodByName;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.MethodData;

import java.lang.reflect.Method;

import moe.ono.config.ConfigManager;
import moe.ono.util.Logger;

public class TargetManager {

    /* =========================================================
     *  Config helpers
     * ========================================================= */

    public static boolean isNeedFindTarget() {
        return cGetBoolean("isNeedFindTarget", true);
    }

    public static void setIsNeedFindTarget(boolean b) {
        cPutBoolean("isNeedFindTarget", b);
    }

    public static String getLastQQVersion() {
        return cGetString("LastQQVersion", "");
    }

    public static void setLastQQVersion(String version) {
        cPutString("LastQQVersion", version);
    }

    /* =========================================================
     *  Core: batch search in one DexKit execute()
     * ========================================================= */

    public static void runMethodFinder(ApplicationInfo ai, ClassLoader cl, Activity activity, OnTaskCompleteListener cb) {
        new Thread(() -> {
            DexKitExecutor executor = new DexKitExecutor(ai.sourceDir, cl);
            StringBuilder out = new StringBuilder();

            executor.execute((bridge, loader) -> {
                // Methods
//                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("rootVMBuild"), MethodCacheKey_AIOParam, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("recursiveBuildVM"), MethodCacheKey_AIOParam, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("findViewById(...)").usingStrings("inputRoot", "getContext(...)", "sendBtn", "binding"), MethodCacheKey_InputRoot, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("inputRoot.findViewById(R.id.send_btn)"), MethodCacheKey_InputRoot, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("AIOMarkdownContentComponent").usingStrings("bind status=").paramCount(2), MethodCacheKey_MarkdownAIO, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("getBuddyName()"), MethodCacheKey_getBuddyName, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("getDiscussionMemberShowName uin is null"), MethodCacheKey_getDiscussionMemberShowName, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("peerUid").usingStrings("panelCallback"), MethodCacheKey_ChatPanelBtn, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("JumpParser parser Exception =", "keyJumpParserUtilSceneErrorKey"), MethodCacheKey_JumpParser, out);
                // === 移植功能 DexKit 搜索支持 ===
                // 1. 找 屏蔽群待办 (troopToDo) 
                // 特征字符串足够唯一，直接全局搜索即可
                findAndCache(bridge, cl, MethodMatcher.create()
                        .usingStrings("TianShuOfflineMsgCenter", "deal0x135Msg online:"), 
                        moe.ono.constants.Constants.MethodCacheKey_qfun_troopToDo, out);

                // 2. 找 移除转发数量限制的配置类 (ChatSelectorConfig)
                findAndCacheClass(bridge, cl, ClassMatcher.create()
                        .usingStrings("ChatSelectorConfig"),
                        "", // 全局搜索
                        moe.ono.constants.Constants.ClazzCacheKey_qfun_ChatSelectorConfig, out);

                // 3. 找 移除回复自动艾特 (Reply Intent)
                findAndCacheClass(bridge, cl, ClassMatcher.create()
                        .addMethod(MethodMatcher.create().name("onDestroy"))
                        .addMethod(MethodMatcher.create().returnType("java.util.Set")),
                        "com.tencent.mobileqq.aio.input.reply",
                        moe.ono.constants.Constants.ClazzCacheKey_qfun_ReplyIntentClass, out);

                // 4. 找 液态玻璃导航栏 需要的两个方法
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("needShowTabHostDivider"),
                        "com.tencent.mobileqq.utils",
                        moe.ono.constants.Constants.MethodCacheKey_qfun_needShowTabHostDivider, out);
                findAndCache(bridge, cl, MethodMatcher.create().usingStrings("initTabLayoutSwitch"),
                        "com.tencent.mobileqq.util",
                        moe.ono.constants.Constants.MethodCacheKey_qfun_initTabLayoutSwitch, out);

                // Class
                findAndCacheClass(bridge, cl,
                        ClassMatcher.create().usingStrings("QQCustomMenuItem{title="),
                        "com.tencent.qqnt.aio.menu.ui",
                        ClazzCacheKey_AbstractQQCustomMenuItem,
                        out);
            });

            out.append("\n\n\n... 搜索结果已缓存");
            String result = out.toString();
            activity.runOnUiThread(() -> {
                if (cb != null) cb.onTaskComplete(result);
            });
        }).start();
    }

    private static void findAndCache(DexKitBridge bridge, ClassLoader cl, MethodMatcher matcher, String key, StringBuilder log) {
        try {
            MethodData md = bridge.findMethod(FindMethod.create().matcher(matcher)).single();
            Method m = md.getMethodInstance(cl);
            String sig = m.getDeclaringClass().getName() + "#" + m.getName();
            cPutString(key, sig);
            log.append("\n").append(key).append("-> ").append(sig);
        } catch (Throwable t) {
            Logger.e(key, t);
        }
    }

    private static void findAndCache(DexKitBridge bridge, ClassLoader cl, MethodMatcher matcher, String pkg, String key, StringBuilder log) {
        try {
            MethodData md = bridge.findMethod(FindMethod.create().searchPackages(pkg).matcher(matcher)).firstOrNull();
            if (md == null) {
                Logger.e(key + " -> not found in " + pkg);
                return;
            }
            Method m = md.getMethodInstance(cl);
            String sig = m.getDeclaringClass().getName() + "#" + m.getName();
            cPutString(key, sig);
            log.append("\n").append(key).append("-> ").append(sig);
        } catch (Throwable t) {
            Logger.e(key, t);
        }
    }

    private static void findAndCacheClass(DexKitBridge bridge, ClassLoader cl, ClassMatcher matcher, String pkg, String key, StringBuilder log) {
        try {
            FindClass fc = FindClass.create().searchPackages(pkg).matcher(matcher);
            ClassData cd = bridge.findClass(fc).singleOrThrow(() -> new IllegalStateException("Non‑unique class"));
            Class<?> clazz = cd.getInstance(cl);
            cPutString(key, clazz.getName());
            log.append("\n").append(key).append("-> ").append(clazz.getName());
        } catch (Throwable t) {
            Logger.e(key, t);
        }
    }


    public static void removeAllMethodSignature() {
        ConfigManager cfg = ConfigManager.getCache();
        SharedPreferences.Editor e = cfg.edit();
        for (String k : cfg.getAll().keySet()) if (k.startsWith("method_")) e.remove(k);
        e.apply();
    }

    public static Method requireMethod(String key) {
        try {
            String[] p = cGetString(key, null).split("#");
            return findMethodByName(loadClass(p[0]), p[1]);
        } catch (Throwable t) {
            Logger.e(key, t);
            return null;
        }
    }

    public static Class<?> requireClazz(String key) {
        try {
            return loadClass(cGetString(key, null));
        } catch (Throwable t) {
            Logger.e(key, t);
            return null;
        }
    }

    public interface OnTaskCompleteListener {
        void onTaskComplete(String result);
    }
}
