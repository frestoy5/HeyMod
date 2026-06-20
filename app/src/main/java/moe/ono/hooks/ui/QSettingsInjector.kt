package moe.ono.hooks.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import moe.ono.R;
import moe.ono.activity.OUOSettingActivity;
import moe.ono.config.CacheConfig;
import moe.ono.hooks.XHook;
import moe.ono.hooks._base.ApiHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.lifecycle.Parasitics;
import moe.ono.reflex.Reflex;
import moe.ono.util.Initiator;
import moe.ono.util.Logger;

@HookItem(path = "设置模块入口")
public class QSettingsInjector extends ApiHookItem {

    // 🛡️ ONO 专属虚拟 ID（与 Zzz 的 1008611 彻底隔离，防止宿主图片回调冲突）
    private static final int FAKE_ONO_ICON_ID = 1008612;

    // ========================================================
    // ⚙️ ONO 自适应配置面板 (对应 Zzz 的 AppConfig)
    // ========================================================
    private static class AppConfig {
        public static int qqSettingIconStyle = 0;          // 0: 默认(appIconStyle) 1: 默认 2: 甘城猫猫(爱心) 3: 猫娘杂鱼 4: 本地自定义路径
        public static String qqSettingIconPath = "";       // 自定义图片本地绝对路径
        public static int appIconStyle = 0;                // 内置图标样式默认值
        public static String qqSettingName = "ONO";        // 菜单项显示的名字
        
        // 🚀 控制右侧副标题小字是否呈现的开关
        public static boolean qqSettingShowRightText = true; // true: 显示右侧小字; false: 隐藏右侧小字
        public static boolean qqSettingShowVersion = true;   // 是否在右侧显示版本号 (在开启小字时生效)
        public static String qqSettingRightText = "";        // 右侧自定义文本 (在开启小字且关闭版本显示时生效)
        
        public static boolean qqSettingShowArrow = true;       // 是否显示右侧箭头
        public static boolean qqSettingShowRedDot = false;     // 是否显示红点
        public static int qqSettingEntryStyle = 1;         // 0: 隐藏 1: 独立分组卡片样式 2: 融合已有卡片样式
        public static int qqSettingGroupIndex = 2;         // 融合模式下的目标分组索引
        public static int qqSettingItemSize = 2;           // 融合模式下允许融合的目标分组最小 Item 数量
        public static int qqSettingItemIndex = 2;          // 融合模式下的目标插入 Item 索引位置
    }

    /**
     * 👑 [免 Hook 上下文获取]：在注入进程内动态、安全地提取当前 Application 实例以存取缓存文件
     */
    private static Context getApplicationContext() {
        try {
            Class<?> activityThreadClass = Class.forName("android.app.ActivityThread");
            Object application = activityThreadClass.getMethod("currentApplication").invoke(null);
            if (application != null) {
                return (Context) application;
            }
            Object activityThread = activityThreadClass.getMethod("currentActivityThread").invoke(null);
            if (activityThread != null) {
                return (Context) activityThreadClass.getMethod("getSystemContext").invoke(activityThread);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * 根据设置的自定义规则，自适应返回要显示的菜单项 Icon
     */
    private Drawable loadCustomIcon(Context context) {
        try {
            int style = AppConfig.qqSettingIconStyle;
            
            // 1. 如果选择了加载本地自定义路径图片
            if (style == 4) {
                String path = AppConfig.qqSettingIconPath;
                if (path != null && !path.isEmpty() && new File(path).exists()) {
                    Bitmap bitmap = BitmapFactory.decodeFile(path);
                    if (bitmap != null) {
                        return new BitmapDrawable(context.getResources(), bitmap);
                    }
                }
            }

            // 2. 确定最终使用的内置图标类型
            int finalStyle;
            if (style == 0) {
                finalStyle = AppConfig.appIconStyle;
            } else {
                switch (style) {
                    case 1: finalStyle = 0; break;    // 默认 ONO 图标
                    case 2: finalStyle = 2; break;    // 甘城猫猫 (爱心)
                    case 3: finalStyle = 3; break;    // 猫娘杂鱼
                    default: finalStyle = 0; break;   // 安全降级到默认 ONO
                }
            }

            // 跨包安全调取模块图标资源
            Context moduleContext = context.createPackageContext("moe.ono", Context.CONTEXT_IGNORE_SECURITY);
            android.content.res.Resources res = moduleContext.getResources();
            int resId = 0;
            if (finalStyle == 2) {
                resId = res.getIdentifier("ic_launcher_cat_heart", "mipmap", "moe.ono");
            } else if (finalStyle == 3) {
                resId = res.getIdentifier("ic_launcher_cat_zayu", "mipmap", "moe.ono");
            } else {
                resId = res.getIdentifier("ic_launcher", "mipmap", "moe.ono");
            }

            if (resId != 0) {
                return res.getDrawable(resId);
            }
        } catch (Exception e) {
            Logger.e("QSettingsInjector", "loadCustomIcon 异常: " + e.getMessage());
        }
        return null;
    }

    private void injectSettingEntryForMainSettingConfigProvider() throws ReflectiveOperationException {
        // 8.9.70+
        Class<?> kMainSettingFragment = Initiator.load("com.tencent.mobileqq.setting.main.MainSettingFragment");
        if (kMainSettingFragment == null) {
            return;
        }

        // ========================================================
        // 💾 【精髓对齐：本地文件缓存系统】
        // 优先从持久化文件中读取已解析好的类名，实现与 Zzz 相同的零负载秒开
        // ========================================================
        Context appContext = getApplicationContext();
        SharedPreferences sp = null;
        String cachedProvider = null;
        String cachedProcessor = null;
        String cachedRightText = null;

        if (appContext != null) {
            sp = appContext.getSharedPreferences("ono_setting_cache", Context.MODE_PRIVATE);
            cachedProvider = sp.getString("provider_class", null);
            cachedProcessor = sp.getString("processor_class", null);
            cachedRightText = sp.getString("right_text_class", null);
        }

        Class<?> kNewSettingConfigProviderObf = null;
        Class<?> kSimpleItemProcessor = null;
        Class<?> rightTextClass = null;

        // 尝试从持久化缓存中直接反解析类
        if (cachedProvider != null && cachedProcessor != null && cachedRightText != null) {
            kNewSettingConfigProviderObf = Initiator.load(cachedProvider);
            kSimpleItemProcessor = Initiator.load(cachedProcessor);
            rightTextClass = Initiator.load(cachedRightText);
            
            if (kNewSettingConfigProviderObf != null && kSimpleItemProcessor != null && rightTextClass != null) {
                Logger.d("QSettingsInjector", "🎯 [ONO-Cache] 成功从本地文件读取已缓存的混淆类，实现免扫描秒开！");
            } else {
                // 如果读取失败（例如 QQ 升级了），置空以触发重扫
                kNewSettingConfigProviderObf = null;
                kSimpleItemProcessor = null;
                rightTextClass = null;
                Logger.d("QSettingsInjector", "⚠️ [ONO-Cache] 本地缓存失效（可能由于 QQ 升级），即将自动触发重新扫描...");
            }
        }

        // ========================================================
        // 🔍 【容灾/首次启动：执行深度特征检索并回写文件】
        // ========================================================
        Class<?> kMainSettingConfigProvider = null;
        Class<?> kNewSettingConfigProvider = null;

        if (kNewSettingConfigProviderObf == null) {
            kMainSettingConfigProvider = Initiator.load("com.tencent.mobileqq.setting.main.MainSettingConfigProvider");
            kNewSettingConfigProvider = Initiator.load("com.tencent.mobileqq.setting.main.NewSettingConfigProvider");

            String[] obfNames = new String[]{
                    "com.tencent.mobileqq.setting.main.b",  // 9.2.30
                    "com.tencent.mobileqq.setting.main.c",  // 猜测 9.3.10
                    "com.tencent.mobileqq.setting.main.d",  // 备选
                    "com.tencent.mobileqq.setting.main.a"   // 备选
            };

            for (String name : obfNames) {
                Class<?> klass = Initiator.load(name);
                if (klass != null) {
                    kNewSettingConfigProviderObf = klass;
                    Logger.d("QSettingsInjector", "找到混淆类: " + name);
                    break;
                }
            }
        }

        Method getItemProcessListOld = null;
        if (kMainSettingConfigProvider != null) {
            getItemProcessListOld = Reflex.findSingleMethod(kMainSettingConfigProvider, List.class, false, Context.class);
        }
        Method getItemProcessListNew = null;
        if (kNewSettingConfigProvider != null) {
            getItemProcessListNew = Reflex.findSingleMethod(kNewSettingConfigProvider, List.class, false, Context.class);
        }
        Method getItemProcessListNewObf = null;
        if (kNewSettingConfigProviderObf != null) {
            getItemProcessListNewObf = Reflex.findSingleMethod(kNewSettingConfigProviderObf, List.class, false, Context.class);
        }

        if (getItemProcessListOld == null && getItemProcessListNew == null && getItemProcessListNewObf == null) {
            throw new IllegalStateException("getItemProcessList methods not found");
        }

        // 检索并反查 SimpleItemProcessor 与其基类
        Class<?> kAbstractItemProcessor = null;
        if (kSimpleItemProcessor == null || rightTextClass == null) {
            String[] processorCandidates = new String[]{
                    "com.tencent.mobileqq.setting.main.processor.AccountSecurityItemProcessor",
                    "com.tencent.mobileqq.setting.main.processor.AboutItemProcessor",
                    "com.tencent.mobileqq.setting.main.processor.BasicInfoItemProcessor",
                    "com.tencent.mobileqq.setting.main.processor.ChatRecordItemProcessor"
            };
            for (String possibleParent : processorCandidates) {
                Class<?> k = Initiator.load(possibleParent);
                if (k != null) {
                    kAbstractItemProcessor = k.getSuperclass();
                    Logger.d("QSettingsInjector", "找到 AbstractItemProcessor: " + kAbstractItemProcessor.getName());
                    break;
                }
            }

            if (kAbstractItemProcessor == null) {
                throw new IllegalStateException("kAbstractItemProcessor == null");
            }

            final String[] possibleSimpleItemProcessorNames = new String[]{
                    "com.tencent.mobileqq.setting.processor.g",
                    "com.tencent.mobileqq.setting.processor.h",
                    "com.tencent.mobileqq.setting.processor.i",
                    "com.tencent.mobileqq.setting.processor.j",
                    "as3.i",
                    "com.tencent.mobileqq.setting.processor.k",
                    "com.tencent.mobileqq.setting.processor.l",
                    "com.tencent.mobileqq.setting.processor.m",
                    "as3.j",
                    "as3.k"
            };

            List<Class<?>> possibleSimpleItemProcessorCandidates = new ArrayList<>();
            for (String name : possibleSimpleItemProcessorNames) {
                Class<?> klass = Initiator.load(name);
                if (klass != null && klass.getSuperclass() == kAbstractItemProcessor) {
                    possibleSimpleItemProcessorCandidates.add(klass);
                    Logger.d("QSettingsInjector", "找到 SimpleItemProcessor: " + name);
                }
            }

            if (possibleSimpleItemProcessorCandidates.size() > 0) {
                kSimpleItemProcessor = possibleSimpleItemProcessorCandidates.get(possibleSimpleItemProcessorCandidates.size() - 1);
            } else {
                throw new IllegalStateException("SimpleItemProcessor not found");
            }

            // 动态解析右侧配置类 (x$c$g)
            rightTextClass = Initiator.load("com.tencent.mobileqq.widget.listitem.x$c$g");
            if (rightTextClass == null) {
                rightTextClass = Initiator.load("com.tencent.mobileqq.widget.listitem.x$c$g");
            }
        }

        // ========================================================
        // 💾 【扫描完成：将解析成功的混淆类安全写入文件】
        // ========================================================
        if (sp != null && kNewSettingConfigProviderObf != null && kSimpleItemProcessor != null && rightTextClass != null) {
            sp.edit()
                    .putString("provider_class", kNewSettingConfigProviderObf.getName())
                    .putString("processor_class", kSimpleItemProcessor.getName())
                    .putString("right_text_class", rightTextClass.getName())
                    .apply();
            Logger.d("QSettingsInjector", "💾 [ONO-Cache] 已成功将最新解析的混淆类路径安全回写至 XML 持久化文件中。");
        }

        // 查找 setOnClickListener 方法
        Method setOnClickListener = null;
        for (Method m : kSimpleItemProcessor.getDeclaredMethods()) {
            Class<?>[] argt = m.getParameterTypes();
            if (m.getReturnType() == void.class && argt.length == 1) {
                String argTypeName = argt[0].getName();
                if (argTypeName.equals("kotlin.jvm.functions.Function0") ||
                        argTypeName.equals("android.view.View$OnClickListener") ||
                        argTypeName.equals("kotlin.jvm.functions.Function1")) {
                    setOnClickListener = m;
                    Logger.d("QSettingsInjector", "找到 setOnClickListener: " + m.getName());
                    break;
                }
            }
        }

        if (setOnClickListener == null) {
            for (Method m : kSimpleItemProcessor.getDeclaredMethods()) {
                Class<?>[] argt = m.getParameterTypes();
                if (m.getReturnType() == void.class && argt.length == 1) {
                    setOnClickListener = m;
                    Logger.d("QSettingsInjector", "使用宽松匹配: " + m.getName() + " -> " + argt[0].getName());
                    break;
                }
            }
        }

        if (setOnClickListener == null) {
            throw new IllegalStateException("无法找到 setOnClickListener 方法");
        }

        XC_MethodHook callback = getXcMethodHook(kSimpleItemProcessor, setOnClickListener, rightTextClass);

        if (getItemProcessListOld != null) {
            XposedBridge.hookMethod(getItemProcessListOld, callback);
        }
        if (getItemProcessListNew != null) {
            XposedBridge.hookMethod(getItemProcessListNew, callback);
        }
        if (getItemProcessListNewObf != null) {
            XposedBridge.hookMethod(getItemProcessListNewObf, callback);
        }
    }

    @NonNull
    private XC_MethodHook getXcMethodHook(Class<?> kSimpleItemProcessor, Method setOnClickListener, Class<?> rightTextClass) {
        final Constructor<?> ctorSimpleItemProcessor;
        final int ctorArgCount;

        Constructor<?> c = null;
        int argc = 4;

        Class<?>[][] constructorArgs = {
                {Context.class, int.class, CharSequence.class, int.class, String.class},
                {Context.class, int.class, CharSequence.class, int.class, int.class},
                {Context.class, int.class, CharSequence.class, int.class, int.class, String.class},
                {Context.class, int.class, CharSequence.class, int.class}
        };

        for (Class<?>[] args : constructorArgs) {
            try {
                c = kSimpleItemProcessor.getDeclaredConstructor(args);
                argc = args.length;
                break;
            } catch (NoSuchMethodException ignored) {
            }
        }

        if (c == null) {
            Constructor<?>[] allCtors = kSimpleItemProcessor.getDeclaredConstructors();
            for (Constructor<?> ctor : allCtors) {
                Class<?>[] paramTypes = ctor.getParameterTypes();
                if (paramTypes.length >= 4) {
                    c = ctor;
                    argc = paramTypes.length;
                    break;
                }
            }
        }

        if (c == null) {
            throw new IllegalStateException("SimpleItemProcessor constructor not found");
        }

        ctorSimpleItemProcessor = c;
        ctorArgCount = argc;

        final Class<?> finalRightTextClass = rightTextClass;

        return XHook.afterAlways(50, param -> {
            Context context = (Context) param.args[0];
            List<Object> resultList = (List<Object>) param.getResult();
            if (resultList == null || resultList.isEmpty()) return;

            try {
                Parasitics.injectModuleResources(context.getResources());

                Class<?> itemProcessorClass = kSimpleItemProcessor;
                Class<?> function0Class = Initiator.load("kotlin.jvm.functions.Function0");
                Class<?> unitClass = Initiator.load("kotlin.Unit");
                Object unitInstance = XposedHelpers.getStaticObjectField(unitClass, "INSTANCE");

                Method setClickMethod = null;
                for (Method m : itemProcessorClass.getMethods()) {
                    if (m.getParameterTypes().length == 1 && m.getParameterTypes()[0] == function0Class) {
                        setClickMethod = m;
                        break;
                    }
                }
                if (setClickMethod == null) return;

                // 1. 反射实例化单项 ItemProcessor
                Object zzzEntry = null;
                for (Constructor<?> constructor : itemProcessorClass.getConstructors()) {
                    try {
                        Class<?>[] params = constructor.getParameterTypes();
                        Object[] args = new Object[params.length];
                        if (params.length >= 4) {
                            args[0] = context;
                            // 🛡️ 专属 Item ID (R.id.OnO_settingEntryItem)，不与 Zzz (10) 重合冲突
                            args[1] = R.id.OnO_settingEntryItem;
                            String settingName = AppConfig.qqSettingName;
                            args[2] = (settingName == null || settingName.trim().isEmpty()) ? "ONO" : settingName;
                            // 🛡️ ONO 专属虚拟 ID (1008612)，避免加载 Zzz 图标时的系统级冲突
                            args[3] = FAKE_ONO_ICON_ID;     
                            for (int i = 4; i < params.length; i++) {
                                if (params[i] == boolean.class) args[i] = false;
                                else if (params[i] == int.class) args[i] = 0;
                                else args[i] = null;
                            }
                            zzzEntry = constructor.newInstance(args);
                            if (zzzEntry != null) break;
                        }
                    } catch (Exception ignored) {
                    }
                }

                if (zzzEntry == null) return;

                final Object finalZzzEntry = zzzEntry;
                Object onClickProxy = Proxy.newProxyInstance(Initiator.getHostClassLoader(), new Class<?>[]{function0Class}, (proxy, method, args) -> {
                    if (method.getName().equals("invoke")) {
                        try {
                            Intent intent = new Intent(context, OUOSettingActivity.class);
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            context.startActivity(intent);
                        } catch (Exception e) {
                            Logger.e("QSettingsInjector", "启动模块失败: " + e.getMessage());
                        }
                    }
                    return unitInstance;
                });

                setClickMethod.invoke(zzzEntry, onClickProxy);

                // ========================================================
                // 🚀 终极解法：直接穿透重构我们 zzzEntry 返回的那个 x 实例
                // ========================================================
                try {
                    Class<?> configBaseClass = Initiator.load("com.tencent.mobileqq.widget.listitem.a");

                    // 🔍 向上递归遍历父类获取配置生成器
                    Method getConfigMethod = null;
                    Class<?> clazz = zzzEntry.getClass();
                    while (clazz != null && clazz != Object.class) {
                        for (Method m : clazz.getDeclaredMethods()) {
                            if (m.getParameterTypes().length == 0 && configBaseClass != null && configBaseClass.isAssignableFrom(m.getReturnType())) {
                                getConfigMethod = m;
                                break;
                            }
                        }
                        if (getConfigMethod != null) break;
                        clazz = clazz.getSuperclass(); // 👈 getSuperclass()
                    }

                    if (getConfigMethod != null && configBaseClass != null && finalRightTextClass != null) {
                        Logger.d("QSettingsInjector", "🎯 成功捕获并定位到配置生成函数: " + getConfigMethod.getName());

                        XposedBridge.hookMethod(getConfigMethod, new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                                // 🛡️ 本地隔离强校验：防冲突核心，绝不影响 Zzz 生成的布局实例
                                if (param.thisObject != finalZzzEntry) return;
                                Object configObj = param.getResult();
                                if (configObj == null) return;

                                Logger.d("QSettingsInjector", "👉 命中单项 Config 生成！正在动态注入右侧属性...");

                                try {
                                    // A. 提取原有左侧配置
                                    Object leftConfig = null;
                                    try {
                                        leftConfig = XposedHelpers.callMethod(configObj, "I");
                                    } catch (Throwable t) {
                                        try {
                                            leftConfig = XposedHelpers.callMethod(configObj, "getLeftConfig");
                                        } catch (Throwable tx) {
                                            Logger.e("QSettingsInjector", "提取原有 LeftConfig 失败");
                                        }
                                    }

                                    if (leftConfig == null) {
                                        return;
                                    }

                                    // 🚀 右侧小字选择性开关
                                    String resolvedRightText = "";
                                    if (AppConfig.qqSettingShowRightText) {
                                        if (AppConfig.qqSettingShowVersion) {
                                            try {
                                                resolvedRightText = "v" + context.getPackageManager().getPackageInfo("moe.ono", 0).versionName;
                                            } catch (Exception e) {
                                                resolvedRightText = "v1.0.0";
                                            }
                                        } else {
                                            resolvedRightText = AppConfig.qqSettingRightText;
                                        }
                                    }

                                    // B. 重新实例化右侧配置类 (x$c$g)
                                    Object myRightConfig = XposedHelpers.newInstance(
                                            finalRightTextClass,
                                            resolvedRightText, // 👈 动态已读/版本号状态文本
                                            AppConfig.qqSettingShowArrow,
                                            AppConfig.qqSettingShowRedDot
                                    );

                                    // C. 重构一个新的 x 实例
                                    Object myX = XposedHelpers.newInstance(configObj.getClass(), leftConfig, myRightConfig);

                                    // 1. 向上递归：查找并提取旧实例中绑定的点击事件 (View.OnClickListener)
                                    Object origClickValue = null;
                                    Class<?> clz = configObj.getClass();
                                    while (clz != null && clz != Object.class) {
                                        for (java.lang.reflect.Field f : clz.getDeclaredFields()) {
                                            if (android.view.View.OnClickListener.class.isAssignableFrom(f.getType())) {
                                                f.setAccessible(true);
                                                origClickValue = f.get(configObj);
                                                break;
                                            }
                                        }
                                        if (origClickValue != null) break;
                                        clz = clz.getSuperclass();
                                    }

                                    if (origClickValue != null) {
                                        Method setClickMethodEx = null;
                                        for (Method m : myX.getClass().getMethods()) {
                                            if (m.getName().equals("x") && m.getParameterTypes().length == 1 && android.view.View.OnClickListener.class.isAssignableFrom(m.getParameterTypes()[0])) {
                                                setClickMethodEx = m;
                                                break;
                                            }
                                        }
                                        if (setClickMethodEx != null) {
                                            setClickMethodEx.invoke(myX, origClickValue);
                                            Logger.d("QSettingsInjector", "  ├─ 通过调用 x() 方法成功移植点击事件");
                                        } else {
                                            Logger.d("QSettingsInjector", "  ⚠️ 未能找到 x() 绑定方法，降级尝试反射写入...");
                                            Class<?> writeClz = myX.getClass();
                                            java.lang.reflect.Field clickField = null;
                                            while (writeClz != null && writeClz != Object.class) {
                                                for (java.lang.reflect.Field f : writeClz.getDeclaredFields()) {
                                                    if (android.view.View.OnClickListener.class.isAssignableFrom(f.getType())) {
                                                        clickField = f;
                                                        break;
                                                    }
                                                }
                                                if (clickField != null) break;
                                                writeClz = writeClz.getSuperclass();
                                            }
                                            if (clickField != null) {
                                                clickField.setAccessible(true);
                                                clickField.set(myX, origClickValue);
                                                Logger.d("QSettingsInjector", "  ├─ 通过反射字段强写成功移植点击事件");
                                            }
                                        }
                                    }

                                    // 2. 向上递归：同步复制原先的曝光埋点事件 (g)
                                    Class<?> gInterfaceClass = Initiator.load("com.tencent.mobileqq.widget.listitem.g");
                                    Object origExposeValue = null;
                                    if (gInterfaceClass != null) {
                                        Class<?> exposeClz = configObj.getClass();
                                        while (exposeClz != null && exposeClz != Object.class) {
                                            for (java.lang.reflect.Field f : exposeClz.getDeclaredFields()) {
                                                if (gInterfaceClass.isAssignableFrom(f.getType())) {
                                                    f.setAccessible(true);
                                                    origExposeValue = f.get(configObj);
                                                    break;
                                                }
                                            }
                                            if (origExposeValue != null) break;
                                            exposeClz = exposeClz.getSuperclass();
                                        }
                                    }

                                    if (origExposeValue != null && gInterfaceClass != null) {
                                        Method setExposeMethod = null;
                                        for (Method m : myX.getClass().getMethods()) {
                                            if (m.getName().equals("w") && m.getParameterTypes().length == 1 && gInterfaceClass.isAssignableFrom(m.getParameterTypes()[0])) {
                                                setExposeMethod = m;
                                                break;
                                            }
                                        }
                                        if (setExposeMethod != null) {
                                            setExposeMethod.invoke(myX, origExposeValue);
                                            Logger.d("QSettingsInjector", "  ├─ 通过调用 w() 方法成功移植曝光事件");
                                        }
                                    }

                                    param.setResult(myX);

                                    Logger.d("QSettingsInjector", "  ├─ 右侧文字设为: " + resolvedRightText);
                                    Logger.d("QSettingsInjector", "  ├─ 右侧箭头设为: " + AppConfig.qqSettingShowArrow);
                                    Logger.d("QSettingsInjector", "  └─ 右侧红点设为: " + AppConfig.qqSettingShowRedDot);
                                } catch (Exception e) {
                                    Logger.e("QSettingsInjector", "❌ 动态重构 x 实例发生异常: " + e.getMessage());
                                }
                            }
                        });
                        Logger.d("QSettingsInjector", "✅ 成功挂载 Config 生成器拦截网！等待 UI 渲染自动注入属性。");
                    } else {
                        Logger.e("QSettingsInjector", "❌ 递归检索失败：未能在 zzzEntry 的类继承树中找到匹配的 Config 产生器");
                    }
                } catch (Exception e) {
                    Logger.e("QSettingsInjector", "❌ 注册拦截器发生异常: " + e.getMessage());
                }

                int style = AppConfig.qqSettingEntryStyle;
                if (style == 0) return;

                if (style == 1) {
                    Class<?> groupClass = resultList.get(0).getClass();
                    Constructor<?> ctor = null;

                    for (Constructor<?> constructor : groupClass.getConstructors()) {
                        try {
                            Class<?>[] params = constructor.getParameterTypes();
                            if (params.length == 3 && params[0] == List.class) {
                                ctor = constructor;
                                break;
                            } else if (params.length == 5 && params[0] == List.class && params[3] == int.class) {
                                ctor = constructor;
                                break;
                            }
                        } catch (Exception ignored) {
                        }
                    }

                    if (ctor != null) {
                        ArrayList<Object> list = new ArrayList<>(1);
                        list.add(finalZzzEntry);
                        Object newGroup = null;
                        int paramCount = ctor.getParameterTypes().length;
                        if (paramCount == 5) {
                            newGroup = ctor.newInstance(list, "", "", 6, null);
                        } else {
                            newGroup = ctor.newInstance(list, "", "");
                        }

                        if (newGroup != null) {
                            int insertIndex = (resultList.size() >= 1) ? 1 : 0;
                            resultList.add(insertIndex, newGroup);
                            Logger.d("QSettingsInjector", "✅ ONO 模块设置成功以 [独立分组卡片] 样式插入！");
                        }
                    }
                } else {
                    int targetGroupIdx = (style == 2) ? 2 : AppConfig.qqSettingGroupIndex;
                    int targetMinSize = (style == 2) ? 2 : AppConfig.qqSettingItemSize;
                    int targetItemIdx = (style == 2) ? 2 : AppConfig.qqSettingItemIndex;

                    if (targetGroupIdx >= 0 && targetGroupIdx < resultList.size()) {
                        Object targetGroup = resultList.get(targetGroupIdx); // 👈 完美修正为标准的 .get()

                        Method getGroupItemsMethod = null;
                        for (Method m : targetGroup.getClass().getDeclaredMethods()) {
                            if (m.getParameterTypes().length == 0 && List.class.isAssignableFrom(m.getReturnType())) {
                                getGroupItemsMethod = m;
                                break;
                            }
                        }

                        if (getGroupItemsMethod != null) {
                            getGroupItemsMethod.setAccessible(true);
                            List<Object> itemsList = (List<Object>) getGroupItemsMethod.invoke(targetGroup);

                            if (itemsList != null) {
                                if (itemsList.size() >= targetMinSize) {
                                    int safeIdx = Math.max(0, Math.min(targetItemIdx, itemsList.size()));
                                    itemsList.add(safeIdx, finalZzzEntry);
                                } else {
                                    itemsList.add(finalZzzEntry);
                                }
                                Logger.d("QSettingsInjector", "✅ 成功以 [融合] 样式拼接入第 " + targetGroupIdx + " 分组！");
                            }
                        }
                    }
                }
            } catch (Throwable e) {
                Logger.e("QSettingsInjector", "❌ applyHooks 发生未捕获异常: " + e.getMessage());
            }
        });
    }

    private void hookImageViewSetImageResource() {
        try {
            XposedHelpers.findAndHookMethod(ImageView.class, "setImageResource", int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    int resId = (int) param.args[0];
                    if (resId == FAKE_ONO_ICON_ID) {
                        ImageView view = (ImageView) param.thisObject;
                        Context context = view.getContext();
                        Drawable drawable = loadCustomIcon(context);
                        if (drawable != null) {
                            view.setImageDrawable(drawable);
                        } else {
                            try {
                                view.setImageDrawable(context.getPackageManager().getApplicationIcon("moe.ono"));
                            } catch (Exception e) {
                                Logger.e("QSettingsInjector", "降级提取 ONO 图标失败: " + e.getMessage());
                            }
                        }
                        param.setResult(null);
                    }
                }
            });
        } catch (Throwable e) {
            Logger.e("QSettingsInjector", "Hook ImageView.setImageResource 异常: " + e.getMessage());
        }
    }

    @Override
    public void entry(@NonNull ClassLoader classLoader) throws Throwable {
        if (CacheConfig.isSetEntry()) {
            return;
        }
        try {
            hookImageViewSetImageResource();
            injectSettingEntryForMainSettingConfigProvider();
            CacheConfig.setIsSetEntry(true);
            Logger.d("QSettingsInjector", "QQ 设置入口注入成功");
        } catch (ReflectiveOperationException e) {
            Logger.e("QSettingsInjector", "设置入口注入失败: " + e.getMessage());
        }
    }
}
