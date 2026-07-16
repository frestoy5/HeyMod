package moe.ono.hooks.item.developer

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/开发者/屏蔽热更新", description = "禁用宿主云控热补丁/热更新")
class DisableHotPatch : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            Initiator.load("com.tencent.rfix.lib.download.PatchDownloadTask")?.let {
                hookBefore(MethodUtils.create(it).methodName("run").first()) { p -> p.result = null }
            }

            Initiator.load("com.tencent.rfix.lib.engine.PatchEngineBase")?.let {
                val configClass = Initiator.loadClass("com.tencent.rfix.lib.config.PatchConfig")
                val m = MethodUtils.create(it).returnType(Void.TYPE).params(String::class.java, configClass).first()
                hookBefore(m) { p -> p.result = null }
            }

            Initiator.load("com.tencent.mobileqq.msf.core.net.patch.PatchReporter")?.let { cls ->
                cls.declaredMethods.filter { it.name.startsWith("report") && it.returnType == Void.TYPE }.forEach { m ->
                    hookBefore(m) { p -> p.result = null }
                }
            }
        } catch (e: Exception) {
            Logger.e("DisableHotPatch", e)
        }
    }
}