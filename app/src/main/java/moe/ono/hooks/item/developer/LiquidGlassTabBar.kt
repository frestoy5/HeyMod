package moe.ono.hooks.item.developer

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ancestors
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import de.robv.android.xposed.XposedHelpers
import moe.ono.constants.Constants
import moe.ono.dexkit.TargetManager
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.FieldUtils
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger
import java.lang.reflect.Method

/**
 * 移植自 me.yxp.qfun 的 LiquidGlassTabBar。
 *
 * QQ 的底部导航栏由 TabFrameLayout / QQTabLayout 构建，这里在重建时注入一个 ComposeView，
 * 用 BackDrop(液态玻璃) 导航栏替换原生实现。
 */
@HookItem(
    path = "移植功能/开发者/液态玻璃导航栏",
    description = "用 Compose 液态玻璃导航栏替换 QQ 原生底部导航栏\n* 需要重启 QQ 生效"
)
class LiquidGlassTabBar : BaseSwitchFunctionHookItem() {

    private companion object {
        const val VIEW_TAG = "ONO_LiquidGlassTabBar"
        const val BADGE_NUM_RED = 2
        const val BADGE_TEXT_RED = 4
    }

    private var lifecycleOwner: SplashLifecycleOwner? = null
    private var nativeTabLayout: ViewGroup? = null
    private val tabTags = mutableStateListOf<String>()
    private val currentTabTag = mutableStateOf("")
    private val tabBadgeTexts = mutableStateMapOf<Int, String>()

    private val lifecycleEvents = mapOf(
        "doOnCreate" to Lifecycle.Event.ON_CREATE,
        "doOnStart" to Lifecycle.Event.ON_START,
        "doOnResume" to Lifecycle.Event.ON_RESUME,
        "doOnPause" to Lifecycle.Event.ON_PAUSE,
        "doOnStop" to Lifecycle.Event.ON_STOP,
        "doOnDestroy" to Lifecycle.Event.ON_DESTROY,
    )

    private val lifecycleMethods = mutableListOf<Pair<Method, Lifecycle.Event>>()

    private var tabRebuildMethod: Method? = null
    private var onTabChangedMethod: Method? = null
    private var initTabLayoutSwitch: Method? = null
    private var needShowTabHostDivider: Method? = null

    private var hostClassLoader: ClassLoader? = null
    private var splashActivityClass: Class<*>? = null
    private var tabLayoutClass: Class<*>? = null
    private var blurViewClass: Class<*>? = null

    override fun entry(classLoader: ClassLoader) {
        try {
            hostClassLoader = classLoader
            splashActivityClass = Initiator.load(Constants.CLAZZ_ACTIVITY_SPLASH)
            tabLayoutClass = Initiator.load("com.tencent.mobileqq.widget.QQTabLayout")
            blurViewClass = Initiator.load("com.tencent.qui.quiblurview.QQBlurViewWrapper")

            val tabFrameLayoutClass =
                Initiator.load("com.tencent.mobileqq.tab.TabFrameLayout") ?: return
            val frameFragmentClass =
                Initiator.load("com.tencent.mobileqq.app.FrameFragment") ?: return
            val baseActivityClass =
                Initiator.load("com.tencent.mobileqq.app.BaseActivity") ?: return

            tabRebuildMethod = MethodUtils
                .create(tabFrameLayoutClass)
                .returnType(Void.TYPE)
                .paramCount(1)
                .first()
            onTabChangedMethod = frameFragmentClass.getDeclaredMethod(
                "onTabChanged",
                String::class.java
            )

            lifecycleEvents.forEach { (methodName, event) ->
                baseActivityClass.declaredMethods
                    .firstOrNull { it.name == methodName }
                    ?.let { lifecycleMethods += it to event }
            }

            needShowTabHostDivider =
                TargetManager.requireMethod(Constants.MethodCacheKey_qfun_needShowTabHostDivider)
            initTabLayoutSwitch =
                TargetManager.requireMethod(Constants.MethodCacheKey_qfun_initTabLayoutSwitch)

            hookLifecycle()
            hookTabRebuild()
            hookTabChanged()
            hookQuiBadge()

            needShowTabHostDivider?.let { method ->
                hookBefore(method) { param -> param.result = false }
            }
            initTabLayoutSwitch?.let { method ->
                hookBefore(method) {
                    method.declaringClass.declaredFields
                        .firstOrNull { it.type == Boolean::class.javaPrimitiveType }
                        ?.let { field ->
                            field.isAccessible = true
                            field.set(null, true)
                        }
                }
            }
        } catch (t: Throwable) {
            Logger.e("LiquidGlassTabBar", t)
        }
    }

    private fun hookLifecycle() {
        lifecycleMethods.forEach { (hookMethod, event) ->
            hookAfter(hookMethod) { param ->
                val splash = splashActivityClass
                if (splash == null || !splash.isInstance(param.thisObject)) return@hookAfter
                val activity = param.thisObject as? Activity ?: return@hookAfter

                when (event) {
                    Lifecycle.Event.ON_CREATE -> {
                        nativeTabLayout = null
                        tabTags.clear()
                        tabBadgeTexts.clear()
                        currentTabTag.value = ""
                        lifecycleOwner = SplashLifecycleOwner(activity).also {
                            it.handle(Lifecycle.Event.ON_CREATE)
                        }
                    }

                    Lifecycle.Event.ON_DESTROY -> {
                        lifecycleOwner?.handle(Lifecycle.Event.ON_DESTROY)
                        lifecycleOwner = null
                        nativeTabLayout = null
                        tabTags.clear()
                        tabBadgeTexts.clear()
                    }

                    else -> lifecycleOwner?.handle(event)
                }
            }
        }
    }

    private fun hookTabRebuild() {
        val rebuildMethod = tabRebuildMethod ?: return
        hookAfter(rebuildMethod) { param ->
            val tabFrameLayout = param.thisObject as? ViewGroup ?: return@hookAfter
            val owner = lifecycleOwner ?: return@hookAfter
            val layoutClass = tabLayoutClass ?: return@hookAfter

            val tabLayout = firstFieldOfType<ViewGroup>(tabFrameLayout, layoutClass) ?: return@hookAfter
            nativeTabLayout = tabLayout

            hideView(tabLayout)
            val dragFrameLayout = tabLayout.parent as? ViewGroup ?: return@hookAfter
            val pageRootView = tabFrameLayout.parent?.parent as? ViewGroup ?: return@hookAfter

            val blurClass = blurViewClass
            dragFrameLayout.children
                .filter { blurClass == null || blurClass.isInstance(it) }
                .forEach { hideView(it) }

            val adapterClass = loadHostClass("androidx.recyclerview.widget.RecyclerView\$Adapter")
                ?: return@hookAfter
            val viewPagerAdapter =
                firstFieldOfType<Any>(tabFrameLayout, adapterClass) ?: return@hookAfter
            val tabSpecList =
                firstFieldOfType<ArrayList<*>>(viewPagerAdapter, ArrayList::class.java)
                    ?: return@hookAfter

            val tags = tabSpecList.mapNotNull { spec ->
                if (spec == null) return@mapNotNull null
                runCatching { XposedHelpers.callMethod(spec, "getTag") as? String }.getOrNull()
            }
            if (tags.isEmpty()) return@hookAfter

            tabTags.clear()
            tabTags.addAll(tags)
            tabBadgeTexts.clear()

            currentTabTag.value = readTabTag(tabLayout) ?: ""

            ensureComposeView(dragFrameLayout, owner, pageRootView)
        }
    }

    private fun hookTabChanged() {
        val changedMethod = onTabChangedMethod ?: return
        hookAfter(changedMethod) { param ->
            val tag = param.args.getOrNull(0) as? String
            if (tag != null) currentTabTag.value = tag
        }
    }

    private fun hookQuiBadge() {
        val badgeClass = Initiator.load("com.tencent.mobileqq.quibadge.QUIBadge") ?: return
        runCatching { badgeClass.getDeclaredMethod("setPaintColorAndValidate") }
            .getOrNull()
            ?.let { method -> hookAfter(method) { syncBadge(it.thisObject as? View) } }
        runCatching {
            badgeClass.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
        }.getOrNull()
            ?.let { method -> hookAfter(method) { syncBadge(it.thisObject as? View) } }
    }

    private fun syncBadge(badge: View?) {
        val target = badge ?: return
        val index = findTabIndex(target) ?: return
        if (!target.isVisible) {
            tabBadgeTexts.remove(index)
            return
        }
        val viewType = readIntField(target, "mViewType") ?: run {
            tabBadgeTexts.remove(index)
            return
        }
        when (viewType) {
            BADGE_NUM_RED -> {
                val num = readIntField(target, "mNum") ?: 0
                if (num > 0) tabBadgeTexts[index] = num.toString() else tabBadgeTexts.remove(index)
            }

            BADGE_TEXT_RED ->
                tabBadgeTexts[index] =
                    runCatching { XposedHelpers.getObjectField(target, "mText") as? String }
                        .getOrNull() ?: ""

            else -> tabBadgeTexts.remove(index)
        }
    }

    private fun findTabIndex(badge: View): Int? {
        val layout = nativeTabLayout ?: return null
        val tabStrip = layout.getChildAt(0) as? ViewGroup ?: return null
        return tabStrip.children
            .indexOfFirst { tabView -> badge.ancestors.any { it === tabView } }
            .takeIf { it >= 0 }
    }

    private fun hideView(view: View) {
        view.apply {
            isVisible = false
            if (tag != "MARKED") {
                viewTreeObserver.addOnGlobalLayoutListener {
                    if (isVisible) isVisible = false
                }
                tag = "MARKED"
            }
        }
    }

    private fun ensureComposeView(
        realParent: ViewGroup,
        owner: SplashLifecycleOwner,
        pageRootView: ViewGroup
    ) {
        val existingView = realParent.findViewWithTag<ComposeView>(VIEW_TAG)
        if (existingView != null) return

        val composeView = ComposeView(realParent.context).apply {
            tag = VIEW_TAG
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                LiquidGlassTabBarContent(
                    tabTags = tabTags,
                    currentTag = currentTabTag.value,
                    badgeTexts = tabBadgeTexts,
                    pageRootView = pageRootView,
                    onTabSelected = { index, tag ->
                        currentTabTag.value = tag
                        nativeTabLayout?.let { layout ->
                            runCatching { XposedHelpers.callMethod(layout, "setCurrentTab", index) }
                        }
                    }
                )
            }
        }

        realParent.addView(
            composeView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
    }

    private fun readTabTag(tabLayout: View): String? =
        runCatching { XposedHelpers.callMethod(tabLayout, "getCurrentTabTag") as? String }
            .getOrNull()
            ?: runCatching {
                XposedHelpers.getObjectField(tabLayout, "currentTabTag") as? String
            }.getOrNull()

    private fun readIntField(target: Any, name: String): Int? =
        runCatching {
            when (val value = XposedHelpers.getObjectField(target, name)) {
                is Int -> value
                is Number -> value.toInt()
                else -> null
            }
        }.getOrNull()

    private fun loadHostClass(name: String): Class<*>? = runCatching {
        Class.forName(name, false, hostClassLoader)
    }.getOrNull()

    private fun <T> firstFieldOfType(target: Any, type: Class<*>): T? = runCatching {
        FieldUtils.getFirstType<T>(target, type)
    }.getOrNull()
}
