package moe.ono.hooks.item.qfun

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger
import moe.ono.util.SyncUtils

@HookItem(path = "移植功能/其他/跳过扫码确认等待时间", description = "可忽略倒计时，直接点击确认即可")
class SkipScanWaitTime : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.load("com.tencent.biz.qrcode.activity.QRLoginAuthActivity") ?: return
            val m = MethodUtils.create(cls).methodName("doOnCreate").params(Bundle::class.java).first()
            
            hookAfter(m) { param ->
                SyncUtils.postDelayed(100) {
                    try {
                        val activity = param.thisObject as android.app.Activity
                        val decorView = activity.window.decorView as ViewGroup
                        findAndEnableQUIButton(decorView)
                    } catch (e: Exception) {
                        Logger.e("SkipScanWaitTime", e)
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("SkipScanWaitTime", e)
        }
    }

    private fun findAndEnableQUIButton(view: View) {
        if (view.javaClass.name.contains("QUIButton")) {
            view.isEnabled = true
            try {
                // SetType(0) changes disabled visual style back to enabled
                MethodUtils.create(view.javaClass).methodName("setType").params(Int::class.javaPrimitiveType).first().invoke(view, 0)
            } catch (e: Exception) {}
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findAndEnableQUIButton(view.getChildAt(i))
            }
        }
    }
}