package moe.ono.hooks.base.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.lxj.xpopup.R
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import moe.ono.config.CacheConfig
import moe.ono.hooks._base.ApiHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.lifecycle.Parasitics
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

/**
 * QQ 设置页入口注入管理器。
 *
 * 用法:
 * ```kotlin
 * // 默认分组 "BSM工具"
 * QSettingsManager.register("我的功能") { ctx -> ... }
 *
 * // 自定义分组
 * QSettingsManager.register("脚本管理", groupTitle = "开发工具") { ctx -> ... }
 * ```
 *
 * 在宿主 QQ 的设置页面（MainSettingFragment）中注入自定义入口。
 * 相同 groupTitle 的入口会被合并到同一分组下，按注册顺序排列。
 */
@HookItem(path = "API/设置页入口注入", description = "在QQ设置页中注入自定义入口")
class QSettingsManager : ApiHookItem() {

    override fun entry(classLoader: ClassLoader) {
        runCatching { hookSettingEntries() }
            .onFailure { Logger.e("QSettingsManager: 创建设置入口失败", it) }
    }

    // ========== Public API ==========

    companion object {
        private val entries = mutableListOf<SettingEntry>()

        /**
         * 注册一个设置页入口。
         * @param title 显示的标题
         * @param icon 传resId
         * @param groupTitle 分组标题（默认 "Heymod"），相同标题的入口会合并为一组
         * @param onClick 点击回调，参数为当前 Context
         */
        @JvmStatic
        @JvmOverloads
        fun register(
            title: String,
            icon: Int = moe.ono.R.drawable.ic_ouo,
            groupTitle: String = "HeyMod",
            onClick: (Context) -> Unit
        ) {
            entries.add(SettingEntry(title, icon, groupTitle, onClick))
            Logger.d("QSettingsManager: registered \"$title\" in group \"$groupTitle\"")
        }

        /** 移除之前注册的入口 */
        @JvmStatic
        fun unregister(title: String) {
            entries.removeAll { it.title == title }
        }

        /** 移除所有入口 */
        @JvmStatic
        fun unregisterAll() {
            entries.clear()
        }

        // 生成的入口 ID 基准（避免与QQ原生ID冲突）
        private const val BASE_ID = 0x7F060000

        private var cachedProcessorInfo: ProcessorInfo? = null
        private val TAG = "QSettingsManager"
    }

    // ========== Hook Logic ==========

    private fun hookSettingEntries() {
        // 1. 找到 MainSettingFragment
        val mainClass = Initiator.load("com.tencent.mobileqq.setting.main.MainSettingFragment")
            ?: return Logger.e("$TAG: MainSettingFragment not found")

        // 2. 找到 Provider 类
        val (providerClass, isNew) = resolveSettingProvider(mainClass)
            ?: return

        // 3. 找到 build 方法
        val buildMethod = providerClass.findBuildMethod()
            ?: return Logger.e("$TAG: 没有找到 build 方法")

        // 4. Hook build 方法
        val buildMethodRef = MethodUtils.create(providerClass)
            .methodName(buildMethod.name)
            .params(Context::class.java)
            .first()

        hookAfter(buildMethodRef) { param ->
            handleBuildResult(param, isNew)
        }
    }

    private fun handleBuildResult(param: MethodHookParam, isNew: Boolean) {
        if (entries.isEmpty()) return

        val context = param.args.firstOrNull() as? Context ?: return
        val result = param.result as? MutableList<*> ?: return

        // 注入模块资源，以便可以使用自定义图标
        runCatching { Parasitics.injectModuleResources(context.resources) }

        // 自动识别 Processor 类
        val processorInfo = resolveProcessorInfo(result) ?: return

        val groupClass = result.firstOrNull()?.javaClass ?: return
        val markerClass = try {
            Initiator.loadClass("kotlin.jvm.internal.DefaultConstructorMarker")
        } catch (_: Exception) { null } ?: return

        // 按 groupTitle 分组，每组生成一个 section
        // 逆序插入以保证在 QQ 设置中从上到下按注册顺序排列
        var entryIndex = 0
        val allGroups: Map<String, List<SettingEntry>> = entries.groupBy { it.groupTitle }
        allGroups.entries.reversed().forEach { (groupTitle, groupedEntries) ->
            val items = groupedEntries.map { entry ->
                entry.toSettingItem(context, processorInfo, entryIndex++)
            }

            // 有标题 → 独立 section (groupType=4), 插到末尾
            // 无标题 → 融入现有分组 (groupType=6), 插到索引 1/2 (账号安全/通用之间)
            val hasTitle = groupTitle.isNotEmpty()
            val groupType = if (hasTitle) 4 else 6
            val titleForGroup: CharSequence = if (hasTitle) groupTitle else ""

            val group = groupClass.getConstructor(
                List::class.java,
                CharSequence::class.java,
                CharSequence::class.java,
                Int::class.javaPrimitiveType,
                markerClass
            ).newInstance(items, titleForGroup, null, groupType, null)

            val insertIndex = if (hasTitle) {
                if (isNew) 1 else 0  // 有标题组插到末尾
            } else {
                if (isNew) 2 else 1  // 无标题组插到账号安全/通用之间
            }

            runCatching {
                result.javaClass.getMethod("add", Int::class.javaPrimitiveType, Object::class.java)
                    .invoke(result, insertIndex, group)
            }
        }
    }

    // ========== Provider Resolution ==========

    private fun resolveSettingProvider(mainFragmentClass: Class<*>): Pair<Class<*>, Boolean>? {
        val known = listOf(
            "com.tencent.mobileqq.setting.main.MainSettingConfigProvider",
            "com.tencent.mobileqq.setting.main.NewSettingConfigProvider"
        )
        val providerClass = known.firstNotNullOfOrNull { Initiator.load(it) }
            ?: inferProviderClass(mainFragmentClass)

        if (providerClass == null) {
            Logger.e("$TAG: 未找到 Provider 类")
            return null
        }
        val isNew = providerClass.name == known.last() || providerClass.name !in known
        return providerClass to isNew
    }

    private fun inferProviderClass(mainFragmentClass: Class<*>): Class<*>? {
        for (field in mainFragmentClass.declaredFields) {
            if (Modifier.isStatic(field.modifiers)) continue
            if (field.type == Boolean::class.javaPrimitiveType) continue
            field.isAccessible = true
            val typeName = field.type.name
            val cls = Initiator.load(typeName) ?: continue
            val hasBuildMethod = cls.declaredMethods.any {
                it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == Context::class.java &&
                        List::class.java.isAssignableFrom(it.returnType)
            }
            if (hasBuildMethod) return cls
        }
        return null
    }

    // ========== Processor Resolution ==========

    private fun resolveProcessorInfo(result: List<*>): ProcessorInfo? {
        cachedProcessorInfo?.let { return it }

        val processorClass = result.collectProcessorCandidates()
            .firstOrNull { matchesProcessorSignature(it) }
            ?: return null.also { Logger.e("$TAG: 无法自动识别 processor 类") }

        val ctor = processorClass.constructors.first { it.parameterTypes.size in 4..5 }
        val onClickMethod = processorClass.findOnClickMethod()
            ?: return null.also { Logger.e("$TAG: 无法找到点击事件方法") }

        return ProcessorInfo(processorClass, ctor.parameterTypes.size, onClickMethod).also {
            cachedProcessorInfo = it
        }
    }

    private fun List<*>.collectProcessorCandidates(): Set<Class<*>> = buildSet {
        this@collectProcessorCandidates.filterNotNull().forEach { item ->
            item.javaClass.declaredFields.forEach { field ->
                field.isAccessible = true
                when (val value = runCatching { field.get(item) }.getOrNull()) {
                    is Array<*> -> value.mapNotNullTo(this) { it?.javaClass }
                    is Collection<*> -> value.mapNotNullTo(this) { it?.javaClass }
                }
            }
        }
    }

    // ========== Setting Item Factory ==========

    @SuppressLint("DiscouragedApi")
    private fun SettingEntry.toSettingItem(context: Context, info: ProcessorInfo, entryIndex: Int): Any {
        val resId: Int = icon
        val itemId = BASE_ID + entryIndex
        val args = arrayOf(context, itemId, title, resId, null).take(info.argCount).toTypedArray()
        return info.clazz.getConstructor(
            Context::class.java,
            Int::class.javaPrimitiveType,
            CharSequence::class.java,
            Int::class.javaPrimitiveType,
            *((if (info.argCount == 5) arrayOf(String::class.java) else emptyArray()))
        ).newInstance(*args).also { item ->
            bindClick(item, info.onClickMethod, onClick)
        }
    }

    private fun bindClick(target: Any, method: Method, listener: (Context) -> Unit) {
        val hostLoader = Initiator.getHostClassLoader()
        val function0Class = method.parameterTypes.first()
        val unitInstance = try {
            hostLoader.loadClass("kotlin.Unit")?.getDeclaredField("INSTANCE")?.get(null) ?: Unit
        } catch (_: Exception) { Unit }

        val proxy = Proxy.newProxyInstance(hostLoader, arrayOf(function0Class)) { _, m, _ ->
            if (m.name == "invoke") {
                Handler(Looper.getMainLooper()).post {
                    val ctx = getActivityContext()
                    if (ctx != null) {
                        runCatching { listener(ctx) }
                            .onFailure { Logger.e("$TAG: 入口点击失败", it) }
                    }
                }
            }
            unitInstance
        }
        method.invoke(target, proxy)
    }

    private fun getActivityContext(): Context? {
        return CacheConfig.getSplashActivity()
    }

    // ========== Helpers ==========

    private fun Class<*>.findBuildMethod(): Method? =
        declaredMethods.find {
            it.parameterTypes.size == 1 &&
                    it.parameterTypes[0] == Context::class.java &&
                    List::class.java.isAssignableFrom(it.returnType)
        }

    private fun Class<*>.findOnClickMethod(): Method? =
        declaredMethods.find {
            it.returnType == Void.TYPE &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0].name == "kotlin.jvm.functions.Function0"
        }

    private fun matchesProcessorSignature(cls: Class<*>): Boolean =
        cls.constructors.any { ctor ->
            val t = ctor.parameterTypes
            t.size in 4..5 &&
                    t[0] == Context::class.java &&
                    t[1] == Int::class.javaPrimitiveType &&
                    t[2] == CharSequence::class.java &&
                    t[3] == Int::class.javaPrimitiveType &&
                    (t.size == 4 || t[4] == String::class.java)
        }

    // ========== Config Entry ==========

    data class SettingEntry(
        val title: String,
        val icon: Int,
        val groupTitle: String,
        val onClick: (Context) -> Unit
    )

    data class ProcessorInfo(
        val clazz: Class<*>,
        val argCount: Int,
        val onClickMethod: Method
    )
}
