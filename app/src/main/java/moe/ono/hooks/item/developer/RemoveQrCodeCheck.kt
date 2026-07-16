package moe.ono.hooks.item.developer

import android.os.Bundle
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/开发者/解除扫码限制", description = "解除长按识别或从相册中扫描二维码时的风险检查")
class RemoveQrCodeCheck : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val manager = Initiator.loadClass("com.tencent.open.agent.QrAgentLoginManager")
            manager.declaredMethods.forEach { m ->
                val paramTypes = m.parameterTypes
                if (m.returnType == Void.TYPE && 
                    paramTypes.contains(Boolean::class.javaPrimitiveType) && 
                    paramTypes.contains(String::class.java) && 
                    paramTypes.contains(Bundle::class.java)) {
                    
                    hookBefore(m) { param ->
                        val boolIndex = paramTypes.indexOf(Boolean::class.javaPrimitiveType)
                        if (boolIndex != -1) param.args[boolIndex] = false
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("RemoveQrCodeCheck", e)
        }
    }
}