package moe.ono.hooks.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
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
    
    private void injectSettingEntryForMainSettingConfigProvider() throws ReflectiveOperationException {
        // 8.9.70+
        Class<?> kMainSettingFragment = Initiator.load("com.tencent.mobileqq.setting.main.MainSettingFragment");
        if (kMainSettingFragment != null) {
            // MainSettingConfigProvider was removed in 9.1.65.24690(9516) gray release
            Class<?> kMainSettingConfigProvider = Initiator.load("com.tencent.mobileqq.setting.main.MainSettingConfigProvider");
            // 9.1.20+, NewSettingConfigProvider, A/B test on 9.1.20
            Class<?> kNewSettingConfigProvider = Initiator.load("com.tencent.mobileqq.setting.main.NewSettingConfigProvider");
            
            // QQ 9.3.10 混淆名搜索
            String[] obfNames = new String[]{
                    "com.tencent.mobileqq.setting.main.b",  // 9.2.30
                    "com.tencent.mobileqq.setting.main.c",  // 猜测 9.3.10
                    "com.tencent.mobileqq.setting.main.d",  // 备选
                    "com.tencent.mobileqq.setting.main.a",  // 备选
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
            
            // 查找 AbstractItemProcessor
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
            
            // QQ 9.3.10 SimpleItemProcessor 混淆名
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
                    "as3.k",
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
                    possibleSimpleItemProcessorCandidates = new ArrayList<>();
                    possibleSimpleItemProcessorCandidates.add(
                            possibleSimpleItemProcessorCandidates.get(possibleSimpleItemProcessorCandidates.size() - 1)
                    );
                } else {
                    throw new IllegalStateException("SimpleItemProcessor not found");
                }
            }
            
            Class<?> kSimpleItemProcessor = possibleSimpleItemProcessorCandidates.get(0);
            
            // 查找 setOnClickListener 方法 - 纯 Java 实现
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
            
            // 如果还没找到，尝试更宽松的匹配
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

        // 尝试各种构造函数
        Class<?>[][] constructorArgs = {
                {Context.class, int.class, CharSequence.class, int.class, String.class},
                {Context.class, int.class, CharSequence.class, int.class, int.class},
                {Context.class, int.class, CharSequence.class, int.class, int.class, String.class},
                {Context.class, int.class, CharSequence.class, int.class},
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
            // 尝试所有构造函数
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
            @SuppressLint("DiscouragedApi")
            int resId = ctx.getResources().getIdentifier("qui_tuning", "drawable", ctx.getPackageName());

            // 创建 entryItem
            Object entryItem;
            try {
                Object[] args = new Object[ctorArgCount];
                args[0] = ctx;
                args[1] = R.id.OnO_settingEntryItem;
                args[2] = "ONO";
                args[3] = resId;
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

            // 设置点击监听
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

            // 插入到设置列表
            try {
                Class<?> kItemProcessorGroup = result.get(0).getClass();
                Constructor<?> ctor = null;
                
                // 尝试各种构造函数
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
                            // 尝试任何合适的构造函数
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
                    Logger.e("QSettingsInjector", "找不到 ItemProcessorGroup 构造函数");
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
                Logger.d("QSettingsInjector", "成功注入 ONO 设置入口，位置: " + indexToInsert);
                
            } catch (Exception e) {
                Logger.e("QSettingsInjector", "插入设置项失败: " + e.getMessage());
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
        if (CacheConfig.isSetEntry()){
            return;
        }
        try {
            injectSettingEntryForMainSettingConfigProvider();
            CacheConfig.setIsSetEntry(true);
            Logger.d("QSettingsInjector", "QQ 9.3.10 设置入口注入成功");
        } catch (ReflectiveOperationException e) {
            Logger.e("QSettingsInjector", "设置入口注入失败: " + e.getMessage());
        }
    }
}