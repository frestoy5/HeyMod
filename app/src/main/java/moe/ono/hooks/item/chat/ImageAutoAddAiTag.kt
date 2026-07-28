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
        QQSendMsgListener.listeners.add { param: XC_MethodHook.MethodHookParam, arrayList: ArrayList<MsgElement> ->
            if (configIsEnable() && arrayList.size == 1) {
                arrayList[0].picElement?.apply {
                    picSubType = 14
                    // 如果 templateID 字段存在，取消注释下面这行
                    // templateID = 11
                }
            }
            Unit
        }
    }
}
