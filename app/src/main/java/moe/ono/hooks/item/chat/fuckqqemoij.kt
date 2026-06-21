package moe.ono.hooks.item.chat

import de.robv.android.xposed.XC_MethodHook
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.ClassUtils
import moe.ono.reflex.Reflex

@HookItem(path = "聊天与消息/强制使用系统 Emoji")
class SystemEmoji : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        val emotcationCls = ClassUtils.findClass("com.tencent.mobileqq.text.EmotcationConstants")
        val intType = Int::class.javaPrimitiveType

        // 第一个方法：参数单个int
        val method1 = Reflex.findSingleMethod(emotcationCls, intType, false, intType)
        // 第二个方法：参数两个int
        val method2 = Reflex.findSingleMethod(emotcationCls, intType, false, intType, intType)

        hookBefore(method1) { param ->
            if (configIsEnable()) {
                param.result = -1
            }
        }

        hookBefore(method2) { param ->
            if (configIsEnable()) {
                param.result = -1
            }
        }
    }
}
