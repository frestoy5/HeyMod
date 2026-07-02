package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import de.robv.android.xposed.XC_MethodHook
import moe.ono.bridge.ntapi.ChatTypeConstants.GROUP
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQSendMsgListener
import moe.ono.hooks.protocol.sendMessage
import moe.ono.util.Session
import moe.ono.util.Logger
import org.json.JSONObject

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/文本转自定义结构包",
    description = "自动将输入框发送的文本转换为 { 53: { 1: 31, 2: { 1: '文本' }, 3: 1 } } 自定义结构，并直接发送（不走原发送逻辑）"
)
class TextToCustomElementConverter : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        // 注册发送消息监听器
        QQSendMsgListener.listeners.add { param, elems ->
            // 如果功能未启用，直接跳过
            if (!this.configIsEnable()) return@add

            // 检查当前发送的是否为单条纯文本消息
            if (elems.size == 1 && elems[0].textElement != null) {
                val text = elems[0].textElement.content
                if (!text.isNullOrEmpty()) {
                    try {
                        // 获取当前会话的目标 UID 和 聊天类型
                        val peer = Session.getCurrentPeerID()
                        val chatType = Session.getCurrentChatType()
                        val isGroup = (chatType == GROUP)

                        // 构造你所需要的 JSON 结构体，并将文本动态填入
                        val jsonObj = JSONObject().apply {
                            val f53 = JSONObject().apply {
                                put("1", 31)
                                put("2", JSONObject().apply {
                                    put("1", text)
                                })
                                put("3", 1)
                            }
                            put("53", f53)
                        }

                        val jsonStr = jsonObj.toString()

                        // 调用协议层工具，直接打包成 Protobuf 并发送 (element 模式)
                        sendMessage(jsonStr, peer, isGroup, "element", false, "")

                        // 核心：将原本的发送方法返回值设为 null。
                        // 在 Xposed 框架中，在 beforeHookedMethod 中设置 param.result 会直接拦截并阻止原方法的后续执行
                        param.result = null

                    } catch (e: Exception) {
                        Logger.e("TextToCustomElementConverter 转换发送失败", e)
                    }
                }
            }
        }
    }
}