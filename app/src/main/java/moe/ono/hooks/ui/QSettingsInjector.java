package moe.ono.hooks.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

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

    // 安全防御虚拟 ID
    private static final int FAKE_ONO_ICON_ID = 1008611;

    // --- ⚙️ 模块个性化配置获取层 ---
    // 您可以将这些静态方法直接对接您的 SP 或 moe.ono.config 里的配置
    private static int getSettingIconStyle() { 
        // 0: 默认(launcher) 1: 隐藏/默认 2: 甘城猫猫(爱心) 3: 猫娘杂鱼 4: 本地自定义图片路径
        return 0; 
    }
    private static String getSettingIconPath() { 
        return ""; // 自定义图片本地绝对路径
    }
    private static int getAppIconStyle() { 
        return 0; // 内置图标样式默认值
    }
    private static String getSettingName() { 
        return "ONO"; 
    }
    private static boolean isShowVersion() { 
        return true; // 是否在右侧显示版本号
    }
    private static String getSettingRightText() { 
        return ""; // 右侧副标题自定义文本
    }
    private static boolean isShowArrow() { 
        return true; // 是否显示右侧箭头
    }
    private static boolean isShowRedDot() { 
        return false; // 是否显示红点
    }
    private static int getSettingEntryStyle() { 
        // 0: 隐藏 1: 独立分组卡片样式 2: 融合拼接入已有分组样式
        return 1; 
    }
    private static int getSettingGroupIndex() { 
        return 2; // 融合模式下的目标分组索引
    }
    private static int getSettingItemSize() { 
        return 2; // 融合模式下允许融合的目标分组最小 Item 数量
    }
    private static int getSettingItemIndex() { 
        return 2; // 融合模式下的目标插入 Item 索引位置
    }

    /**
     * 根据设置 rules，自适应返回要显示的菜单项 Icon
     */
    private static Drawable loadCustomIcon(Context context) {
        try {
            int style = getSettingIconStyle();

            // 1. 本地自定义路径图片
            if (style == 4) {
                String path = getSettingIconPath();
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
                finalStyle = getAppIconStyle();
            } else {
                switch (style) {
                    case 1: finalStyle = 0; break;
                    case 2: finalStyle = 2; break; // 爱心
                    case 3: finalStyle = 3; break; // 杂鱼
                    default: finalStyle = 0; break;
                }
            }

            // 跨包/宿主资源适配安全调取
            Context moduleContext = null;
            try {
                moduleContext = context.createPackageContext("moe.ono", Context.CONTEXT_IGNORE_SECURITY);
            } catch (Exception ignored) {}

            Context targetContext = moduleContext != null ? moduleContext : context;
            String pkgName = targetContext.getPackageName();
            android.content.res.Resources res = targetContext.getResources();

            int resId = 0;
            if (finalStyle == 2) {
                resId = res.getIdentifier("ic_launcher_cat_heart", "mipmap", pkgName);
            } else if (finalStyle == 3) {
                resId = res.getIdentifier("ic_launcher_cat_zayu", "mipmap", pkgName);
            }

            if (resId == 0) {
                resId = res.getIdentifier("ic_launcher", "mipmap", pkgName);
            }

            if (resId != 0) {
                return res.getDrawable(resId);
            }
        } catch (Exception e) {
            Logger.e("QSettingsInjector", "loadCustomIcon 异常: " + e.getMessage());
        }
        return null;
    }

    /**
     * 挂载全局 ImageView 资源拦截网
     */
    private void hookImageViewSetImageResource() {
        try {
            XposedHelpers.findAndHookMethod(android.widget.ImageView.class, "setImageResource", int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    int resId = (int) param.args[0];
                    if (resId == FAKE_ONO_ICON_ID) {
                        android.widget.ImageView view = (android.widget.ImageView) param.thisObject;
                        Context context = view.getContext();
                        Drawable drawable = loadCustomIcon(context);
                        if (drawable != null) {
                            view.setImageDrawable(drawable);
                        } else {
                            // 降级提取 ONO 应用自身图标
                            try {
                                view.setImageDrawable(context.getPackageManager().getApplicationIcon("moe.ono"));
                            } catch (Exception e) {
                                Logger.e("QSettingsInjector", "降级提取 ONO 图标失败: " + e.getMessage());
                            }
                        }
                        param.setResult(null); // 拦截成功，不再调用宿主默认逻辑
                    }
                }
            });
        } catch (Throwable e) {
            Logger.e("QSettingsInjector", "Hook ImageView.setImageResource 失败: " + e.getMessage());
        }
    }

    private void injectSettingEntryForMainSettingConfigProvider() throws ReflectiveOperationException {
        Class<?> kMainSettingFragment = Initiator.load("com.tencent.mobileqq.setting.main.MainSettingFragment");
        if (kMainSettingFragment != null) {
            Class<?> kMainSettingConfigProvider = Initiator.load("com.tencent.mobileqq.setting.main.MainSettingConfigProvider");
            Class<?> kNewSettingConfigProvider = Initiator.load("com.tencent.mobileqq.setting.main.NewSettingConfigProvider");

            String[] obfNames = new String[]{
                    "com.tencent.mobileqq.setting.main.b",  // 9.2.30
                    "com.tencent.mobileqq.setting.main.c",  // 9.3.10
                    "com.tencent.mobileqq.setting.main.d",  // 备选
                    "com.tencent.mobileqq.setting.main.a"   // 备选
            };

            Class<?> kNewSettingConfigProviderObf = null;
            for (String name : obfNames) {
                Class<?> klass = Initiator.load(name);
                if (klass != null) {
                    kNewSettingConfigProviderObf = klass;
                    Logger.d("QSettingsInjector", "找到混淆类: " + name);
                    break;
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

            Class<?> kAbstractItemProcessor = null;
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

            if (possibleSimpleItemProcessorCandidates.size() != 1) {
                if (possibleSimpleItemProcessorCandidates.size() > 1) {
                    Logger.w("QSettingsInjector", "找到多个 SimpleItemProcessor 候选，使用最后一个");
                    Class<?> target = possibleSimpleItemProcessorCandidates.get(possibleSimpleItemProcessorCandidates.size() - 1);
                    possibleSimpleItemProcessorCandidates = new ArrayList<>();
                    possibleSimpleItemProcessorCandidates.add(target);
                } else {
                    throw new IllegalStateException("SimpleItemProcessor not found");
                }
            }

            Class<?> kSimpleItemProcessor = possibleSimpleItemProcessorCandidates.get(0);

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

            XC_MethodHook callback = getXcMethodHook(kSimpleItemProcessor, setOnClickListener);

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
    }

    @NonNull
    private XC_MethodHook getXcMethodHook(Class<?> kSimpleItemProcessor, Method setOnClickListener) {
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
                Logger.d("QSettingsInjector", "使用 " + argc + " 参数构造函数");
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
                    Logger.d("QSettingsInjector", "使用 " + argc + " 参数构造函数 (自动发现)");
                    break;
                }
            }
        }

        if (c == null) {
            throw new IllegalStateException("SimpleItemProcessor constructor not found");
        }

        ctorSimpleItemProcessor = c;
        ctorArgCount = argc;

        return XHook.afterAlways(50, param -> {
            List<Object> result = (List<Object>) param.getResult();
            Context ctx = (Context) param.args[0];

            Parasitics.injectModuleResources(ctx.getResources());

            // 1. 创建 entryItem 处理器
            final Object entryItem;
            try {
                Object[] args = new Object[ctorArgCount];
                args[0] = ctx;
                args[1] = R.id.OnO_settingEntryItem;
                String finalName = getSettingName();
                args[2] = (finalName == null || finalName.trim().isEmpty()) ? "ONO" : finalName;
                args[3] = FAKE_ONO_ICON_ID; // 👈 代理传入虚拟 ID 避免资源加载问题

                if (ctorArgCount > 4) {
                    for (int i = 4; i < ctorArgCount; i++) {
                        args[i] = null;
                    }
                }
                entryItem = ctorSimpleItemProcessor.newInstance(args);
                Logger.d("QSettingsInjector", "创建 EntryItem 成功");
            } catch (Exception e) {
                Logger.e("QSettingsInjector", "创建 EntryItem 失败: " + e.getMessage());
                return;
            }

            // 2. 绑定点击触发监听器
            try {
                Class<?> thatFunction0 = setOnClickListener.getParameterTypes()[0];
                Object theUnit = thatFunction0.getClassLoader()
                        .loadClass("kotlin.Unit").getField("INSTANCE").get(null);
                ClassLoader hostClassLoader = Initiator.getHostClassLoader();

                Object func0 = Proxy.newProxyInstance(hostClassLoader, new Class<?>[]{thatFunction0}, (proxy, method, args) -> {
                    if (method.getName().equals("invoke") || method.getName().equals("onClick")) {
                        onSettingEntryClick(ctx);
                        return theUnit;
                    }
                    return method.invoke(this, args);
                });

                setOnClickListener.invoke(entryItem, func0);
            } catch (Exception e) {
                Logger.e("QSettingsInjector", "设置点击监听失败: " + e.getMessage());
                return;
            }

            // ========================================================
            // 🚀 [重构配置层] 动态拦截并穿透重构由 entryItem 返回的 Config 布局实例
            // ========================================================
            try {
                Class<?> configBaseClass = Initiator.load("com.tencent.mobileqq.widget.listitem.a");
                Class<?> rightTextClass = Initiator.load("com.tencent.mobileqq.widget.listitem.x$c$g");

                if (rightTextClass == null) {
                    // 自适应动态补足寻找备选混淆路径
                    rightTextClass = Initiator.load("com.tencent.mobileqq.widget.listitem.x$c$g");
                }

                // 递归查找父类中无参并返回 a (Config 根基类) 实例的方法
                Method getConfigMethod = null;
                Class<?> clazz = entryItem.getClass();
                while (clazz != null && clazz != Object.class) {
                    for (Method m : clazz.getDeclaredMethods()) {
                        if (m.getParameterTypes().length == 0 && configBaseClass != null && configBaseClass.isAssignableFrom(m.getReturnType())) {
                            getConfigMethod = m;
                            break;
                        }
                    }
                    if (getConfigMethod != null) break;
                    clazz = clazz.getSuperclass();
                }

                if (getConfigMethod != null && configBaseClass != null && rightTextClass != null) {
                    Logger.d("QSettingsInjector", "成功捕获配置生成函数: " + getConfigMethod.getName());

                    final Class<?> finalRightTextClass = rightTextClass;
                    XposedBridge.hookMethod(getConfigMethod, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam hookParam) throws Throwable {
                            if (hookParam.thisObject != entryItem) return;
                            Object configObj = hookParam.getResult();
                            if (configObj == null) return;

                            try {
                                // A. 提取原有 LeftConfig 属性信息
                                Object leftConfig = null;
                                try {
                                    leftConfig = XposedHelpers.callMethod(configObj, "I");
                                } catch (Throwable ignored) {
                                    try {
                                        leftConfig = XposedHelpers.callMethod(configObj, "getLeftConfig");
                                    } catch (Throwable t) {
                                        Logger.e("QSettingsInjector", "提取 LeftConfig 失败: " + t.getMessage());
                                    }
                                }

                                if (leftConfig == null) {
                                    return;
                                }

                                // B. 动态匹配决定右侧属性文字
                                String resolvedRightText = getSettingRightText();
                                if (isShowVersion()) {
                                    try {
                                        resolvedRightText = "v" + ctx.getPackageManager().getPackageInfo("moe.ono", 0).versionName;
                                    } catch (Exception e) {
                                        resolvedRightText = "v1.0.0";
                                    }
                                }

                                // C. 构建新的 RightTextConfig (x$c$g)
                                Object myRightConfig = XposedHelpers.newInstance(
                                        finalRightTextClass,
                                        resolvedRightText,
                                        isShowArrow(),
                                        isShowRedDot()
                                );

                                // D. 重构并克隆一个新的列表显示行配置实例 (x)
                                Object myX = XposedHelpers.newInstance(configObj.getClass(), leftConfig, myRightConfig);

                                // E. 递归查找原实例中绑定的点击事件 (View.OnClickListener)，移植并安全注入新实例
                                Object origClickValue = null;
                                Class<?> c = configObj.getClass();
                                while (c != null && c != Object.class) {
                                    for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                                        if (android.view.View.OnClickListener.class.isAssignableFrom(f.getType())) {
                                            f.setAccessible(true);
                                            origClickValue = f.get(configObj);
                                            break;
                                        }
                                    }
                                    if (origClickValue != null) break;
                                    c = c.getSuperclass();
                                }

                                if (origClickValue != null) {
                                    Method setClickMethod = null;
                                    for (Method m : myX.getClass().getMethods()) {
                                        if (m.getName().equals("x") && m.getParameterTypes().length == 1 &&
                                                android.view.View.OnClickListener.class.isAssignableFrom(m.getParameterTypes()[0])) {
                                            setClickMethod = m;
                                            break;
                                        }
                                    }
                                    if (setClickMethod != null) {
                                        setClickMethod.invoke(myX, origClickValue);
                                    } else {
                                        Class<?> writeClz = myX.getClass();
                                        while (writeClz != null && writeClz != Object.class) {
                                            java.lang.reflect.Field clickField = null;
                                            for (java.lang.reflect.Field f : writeClz.getDeclaredFields()) {
                                                if (android.view.View.OnClickListener.class.isAssignableFrom(f.getType())) {
                                                    clickField = f;
                                                    break;
                                                }
                                            }
                                            if (clickField != null) {
                                                clickField.setAccessible(true);
                                                clickField.set(myX, origClickValue);
                                                break;
                                            }
                                            writeClz = writeClz.getSuperclass();
                                        }
                                    }
                                }

                                // F. 同步复制原有列表项曝光埋点事件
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
                                        if (m.getName().equals("w") && m.getParameterTypes().length == 1 &&
                                                gInterfaceClass.isAssignableFrom(m.getParameterTypes()[0])) {
                                            setExposeMethod = m;
                                            break;
                                        }
                                    }
                                    if (setExposeMethod != null) {
                                        setExposeMethod.invoke(myX, origExposeValue);
                                    }
                                }

                                hookParam.setResult(myX); // 完成代理克隆重构
                            } catch (Exception e) {
                                Logger.e("QSettingsInjector", "动态重构列表项 Config 实例失败: " + e.getMessage());
                            }
                        }
                    });
                }
            } catch (Exception e) {
                Logger.e("QSettingsInjector", "拦截配置生成失败: " + e.getMessage());
            }

            // ========================================================
            // 🚀 组装设置列表项渲染器，支持 [独立卡片分组] 与 [已有卡片融合] 样式自适应
            // ========================================================
            int entryStyle = getSettingEntryStyle();
            if (entryStyle == 0) {
                return; // 用户开启隐藏
            }

            try {
                if (entryStyle == 1) {
                    // 1. 独立卡片分组样式
                    Class<?> kItemProcessorGroup = result.get(0).getClass();
                    Constructor<?> ctor = null;

                    try {
                        ctor = kItemProcessorGroup.getDeclaredConstructor(List.class, CharSequence.class, CharSequence.class);
                    } catch (NoSuchMethodException e) {
                        try {
                            ctor = kItemProcessorGroup.getDeclaredConstructor(List.class, CharSequence.class, CharSequence.class,
                                    int.class, Initiator.load("kotlin.jvm.internal.DefaultConstructorMarker"));
                        } catch (NoSuchMethodException ex) {
                            try {
                                ctor = kItemProcessorGroup.getDeclaredConstructor(List.class, CharSequence.class, CharSequence.class,
                                        int.class);
                            } catch (NoSuchMethodException ex2) {
                                for (Constructor<?> cons : kItemProcessorGroup.getDeclaredConstructors()) {
                                    Class<?>[] pt = cons.getParameterTypes();
                                    if (pt.length >= 3 && List.class.isAssignableFrom(pt[0])) {
                                        ctor = cons;
                                        break;
                                    }
                                }
                            }
                        }
                    }

                    if (ctor == null) {
                        Logger.e("QSettingsInjector", "未找到对应的卡片包装组构造器");
                        return;
                    }

                    ArrayList<Object> list = new ArrayList<>(1);
                    list.add(entryItem);
                    Object group;

                    int paramCount = ctor.getParameterTypes().length;
                    if (paramCount == 5) {
                        group = ctor.newInstance(list, "", "", 6, null);
                    } else if (paramCount == 4) {
                        group = ctor.newInstance(list, "", "", 6);
                    } else {
                        group = ctor.newInstance(list, "", "");
                    }

                    String className = param.thisObject.getClass().getName();
                    boolean isNew = className.contains("NewSettingConfigProvider") ||
                            className.contains(".b") ||
                            className.contains(".c");
                    int indexToInsert = isNew ? 2 : 1;

                    if (indexToInsert > result.size()) {
                        indexToInsert = result.size();
                    }

                    result.add(indexToInsert, group);
                    Logger.d("QSettingsInjector", "成功以独立卡片分组样式注入 ONO 菜单项，位置: " + indexToInsert);

                } else {
                    // 2. 融合模式 (混合拼接入内置分组样式)
                    int targetGroupIdx = (entryStyle == 2) ? 2 : getSettingGroupIndex();
                    int targetMinSize = (entryStyle == 2) ? 2 : getSettingItemSize();
                    int targetItemIdx = (entryStyle == 2) ? 2 : getSettingItemIndex();

                    if (targetGroupIdx >= 0 && targetGroupIdx < result.size()) {
                        Object targetGroup = result.get(targetGroupIdx);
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
                                    itemsList.add(safeIdx, entryItem);
                                } else {
                                    itemsList.add(entryItem);
                                }
                                Logger.d("QSettingsInjector", "成功将 ONO 以融合方式拼接入分组: " + targetGroupIdx);
                            }
                        } else {
                            Logger.e("QSettingsInjector", "未找到提取目标分组内 Item 列表的方法");
                        }
                    } else {
                        Logger.e("QSettingsInjector", "目标融合卡片分组索引溢出");
                    }
                }
            } catch (Exception e) {
                Logger.e("QSettingsInjector", "组装列表样式异常: " + e.getMessage());
            }
        });
    }

    private void onSettingEntryClick(@NonNull Context context) {
        Intent intent = new Intent(context, OUOSettingActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    @Override
    public void entry(@NonNull ClassLoader classLoader) throws Throwable {
        if (CacheConfig.isSetEntry()) {
            return;
        }
        try {
            // 注入全局 ImageView 虚拟资源解析路由
            hookImageViewSetImageResource();

            injectSettingEntryForMainSettingConfigProvider();
            CacheConfig.setIsSetEntry(true);
            Logger.d("QSettingsInjector", "QQ 设置入口布局重构方案初始化成功");
        } catch (ReflectiveOperationException e) {
            Logger.e("QSettingsInjector", "设置入口注入失败: " + e.getMessage());
        }
    }
}
