package moe.ono.hooks.item.chat

import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import de.robv.android.xposed.XC_MethodHook
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQSendMsgListener
import java.util.ArrayList

@HookItem(path = "聊天与消息/图片自动加 Ai Tag")
class ImageAutoAddAiTag : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add(object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam?) {
                // 不需要前置处理
            }

            override fun afterHookedMethod(param: MethodHookParam?) {
                if (!configIsEnable()) return

                val arrayList = param?.result as? ArrayList<*> ?: return
                if (arrayList.size != 1) return

                val msgElement = arrayList[0] as? MsgElement ?: return
                val picElement = msgElement.picElement ?: return

                picElement.picSubType = 14
                picElement.templateID = 11
            }
        })
    }
}