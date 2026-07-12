package moe.ono.hooks.item.qfun

import de.robv.android.xposed.XposedBridge
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/社交/一键点赞", description = "一次性点赞至每天上限次数")
class OneClickLike : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.load("com.tencent.mobileqq.app.CardHandler") ?: return
            val m = MethodUtils.create(cls)
                .returnType(Void.TYPE)
                .params(Long::class.javaPrimitiveType, Long::class.javaPrimitiveType, ByteArray::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .first()

            hookBefore(m) { param ->
                param.args[4] = 10
                param.result = null // intercept the original call and handle it ourselves
                for (i in 0 until 5) {
                    XposedBridge.invokeOriginalMethod(param.method, param.thisObject, param.args)
                }
            }
        } catch (e: Exception) {
            Logger.e("OneClickLike", e)
        }
    }
}