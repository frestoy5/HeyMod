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
import org.json.JSONArray
import org.json.JSONObject

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/文本转接龙",
    description = "自动将输入框发送的文本转换为接龙"
)
class TextToCustomElementConverter : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        QQSendMsgListener.listeners.add { param, elems ->
            if (!this.configIsEnable()) return@add

            if (elems.size == 1 && elems[0].textElement != null) {
                val text = elems[0].textElement.content
                if (!text.isNullOrEmpty()) {
                    try {
                        val peer = Session.getCurrentPeerID()
                        val chatType = Session.getCurrentChatType()
                        val isGroup = (chatType == GROUP)

                        val jsonObj = JSONObject().apply {
                            put("53", JSONObject().apply {
                                put("1", 31)
                                put("2", JSONObject().apply {
                                    put("1", text)
                                })
                                put("3", 1)
                            })
                            
                            put("37", JSONObject().apply {
                                put("17", 0)
                                put("1", 44)
                                put("19", JSONObject().apply {
                                    put("65", JSONObject().apply {
                                        put("1", JSONArray().apply {
                                            put(3)
                                            put(1)
                                        })
                                        put("2", 36)
                                    })
                                    put("1", 2)
                                    put("66", 32896)
                                    put("4", 10315)
                                    put("71", 258)
                                    put("72", 0)
                                    put("73", JSONObject().apply {
                                        put("1", 46)
                                        put("2", 0)
                                        put("3", 120)
                                        put("6", 108)
                                        put("7", 2)
                                    })
                                    put("78", JSONObject().apply {
                                        put("1", 192)
                                    })
                                    put("79", 135240)
                                    put("15", 89816)
                                    put("80", 66)
                                    put("81", 21)
                                    put("25", 0)
                                    put("90", JSONObject().apply {
                                        put("3", JSONArray().apply {
                                            put(JSONObject().apply {
                                                put("1", 1709583735)
                                                put("2", "u_S7YGpN48h20JpeNR8mwnYQ")
                                            })
                                            put(JSONObject().apply {
                                                put("1", 1709583735)
                                                put("2", "u_S7YGpN48h20JpeNR8mwnYQ")
                                            })
                                        })
                                    })
                                    put("30", 0)
                                    put("31", 0)
                                    put("34", 2000)
                                    put("107", 22847)
                                    put("114", 2082045899544420352L)
                                    put("115", JSONArray().apply {
                                        put(3)
                                        put(0)
                                    })
                                    put("51", 339)
                                    put("116", -6112936717641989360L)
                                    put("52", 32)
                                    put("54", 1)
                                    put("56", 20189)
                                    put("58", 0)
                                })
                                put("12", 5)
                            })
                            
                            put("9", JSONObject().apply {
                                put("1", 2152778)
                                put("8", 1)
                                put("12", 89816)
                            })
                            
                            put("16", JSONObject().apply {
                                put("1", "7562756E74752032322E30342E31616E2031302E302E3131")
                                put("3", 1)
                                put("4", 8)
                                put("7", "大阴鲸")
                            })
                        }

                        val jsonStr = jsonObj.toString()

                        sendMessage(jsonStr, peer, isGroup, "element", false, "")

                        param.result = null

                    } catch (e: Exception) {
                        Logger.e("TextToCustomElementConverter 转换发送失败", e)
                    }
                }
            }
        }
    }
}