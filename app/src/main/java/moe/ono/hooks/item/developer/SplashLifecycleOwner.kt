package moe.ono.hooks.item.developer

import android.app.Activity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * 为 QQ 的 SplashActivity 装饰视图挂载一个独立的 LifecycleOwner / SavedStateRegistryOwner，
 * 供注入的 ComposeView 使用。
 *
 * 移植自 moe.awa / me.yxp.qfun 的 SplashLifecycleOwner。
 */
class SplashLifecycleOwner(activity: Activity) : LifecycleOwner, SavedStateRegistryOwner {

    private val registry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this).apply {
        performRestore(null)
    }

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    init {
        activity.window.decorView.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
    }

    fun handle(event: Lifecycle.Event) {
        registry.handleLifecycleEvent(event)
    }
}
