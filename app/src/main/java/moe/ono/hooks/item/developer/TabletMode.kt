package moe.ono.hooks.item.developer

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger
import moe.ono.util.SyncUtils

@HookItem(path = "移植功能/开发者/平板模式", description = "让QQ将当前设备识别为平板")
class TabletMode : BaseSwitchFunctionHookItem() {
    override fun targetProcess(): Int {
        return SyncUtils.PROC_MAIN or SyncUtils.PROC_MSF
    }

    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.load("com.tencent.common.config.pad.PadUtil") ?: return
            val enumCls = Initiator.loadClass("com.tencent.common.config.pad.DeviceType")
            @Suppress("UNCHECKED_CAST")
            val tabletEnum = java.lang.Enum.valueOf(enumCls as Class<out Enum<*>>, "TABLET")

            val m = MethodUtils.create(cls).returnType(enumCls).first()
            hookBefore(m) { param -> param.result = tabletEnum }
        } catch (e: Exception) {
            Logger.e("TabletMode", e)
        }
    }
}