package moe.ono.hooks.item.chat

import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import de.robv.android.xposed.XC_MethodHook
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQSendMsgListener
import kotlin.Unit
import kotlin.jvm.functions.Function2
import java.util.ArrayList

@HookItem(path = "聊天与消息/图片自动加 Ai Tag")
class ImageAutoAddAiTag : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add(Function2 { param: XC_MethodHook.MethodHookParam, arrayList: ArrayList<MsgElement> ->
            if (configIsEnable() && arrayList.size == 1) {
                val msgElement = arrayList[0]
                msgElement.picElement?.let { picElement ->
                    picElement.picSubType = 14
                    // templateID 可能不存在，尝试使用反射或检查正确字段名
                    try {
                        val field = picElement.javaClass.getDeclaredField("templateID")
                        field.isAccessible = true
                        field.setInt(picElement, 11)
                    } catch (e: Exception) {
                        // 如果字段不存在，忽略
                    }
                }
            }
            Unit
        })
    }
}
