package moe.ono.hooks.item.qfun

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/设备/平板模式", description = "让QQ将当前设备识别为平板")
class TabletMode : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val cls = Initiator.load("com.tencent.common.config.pad.PadUtil") ?: return
            val enumCls = Initiator.loadClass("com.tencent.common.config.pad.DeviceType")
            val tabletEnum = java.lang.Enum.valueOf(enumCls as Class<out Enum<*>>, "TABLET")

            val m = MethodUtils.create(cls).returnType(enumCls).first()
            hookBefore(m) { param -> param.result = tabletEnum }
        } catch (e: Exception) {
            Logger.e("TabletMode", e)
        }
    }
}