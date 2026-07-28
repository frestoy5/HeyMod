package moe.ono.hooks.item.chat

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQMessageViewListener
import moe.ono.hooks.base.api.QQMsgViewAdapter
import moe.ono.util.ContactUtils
import moe.ono.util.Logger
import org.json.JSONObject

@HookItem(path = "聊天与消息/Ark下面显示签名者", description = "在 Ark 下面显示签名者")
class ArkMsgShowSigner : BaseSwitchFunctionHookItem() {

    private val idAddTextView = 1131814

    override fun entry(classLoader: ClassLoader) {
        QQMessageViewListener.addMessageViewUpdateListener(
            this,
            object : QQMessageViewListener.OnChatViewUpdateListener {
                override fun onViewUpdateAfter(view: View?, obj: Any?, linearLayout: LinearLayout?) {
                    if (view == null || linearLayout == null) return
                    val msgRecord = obj as? MsgRecord ?: return
                    
                    if (view is ViewGroup && QQMsgViewAdapter.hasContentMessage(view)) {
                        addViewToQQMessageView(linearLayout, msgRecord)
                    }
                }
            }
        )
    }

    private fun getSigner(msgRecord: MsgRecord): String {
        if (msgRecord.msgType != 11) return ""

        val elements = msgRecord.elements ?: return ""
        if (elements.isEmpty()) return ""

        val msgElement = elements[0] ?: return ""
        val arkElement = msgElement.arkElement ?: return ""

        val bytesDataObj: Any = arkElement.bytesData ?: return ""
        val bytesData = if (bytesDataObj is ByteArray) String(bytesDataObj) else bytesDataObj.toString()
        if (bytesData.isEmpty()) return ""

        val uin = try {
            val json = JSONObject(bytesData)
            var extraJson = json.optJSONObject("extra")
            if (extraJson == null) {
                val extraStr = json.optString("extra")
                if (extraStr.isNotEmpty()) {
                    extraJson = JSONObject(extraStr)
                }
            }
            extraJson?.optLong("uin")?.takeIf { it != 0L }
        } catch (e: Exception) {
            null
        } ?: return ""

        return if (uin == msgRecord.senderUin) {
            "签名者: $uin(${msgRecord.sendNickName} 自签)"
        } else {
            "签名者: $uin(${ContactUtils.getDisplayNameForUin(uin.toString())})"
        }
    }

    private fun addViewToQQMessageView(linearLayout: LinearLayout, msgRecord: MsgRecord) {
        val existingView = linearLayout.findViewById<TextView>(idAddTextView)
        val signerText = getSigner(msgRecord)

        if (existingView != null) {
            try {
                if (signerText.isEmpty()) {
                    linearLayout.removeView(existingView)
                } else {
                    existingView.text = signerText
                }
            } catch (e: Exception) {
                Logger.e(e)
            }
            return
        }

        if (signerText.isEmpty()) return

        val textView = TextView(linearLayout.context).apply {
            id = idAddTextView
            textSize = 15.0f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setTextColor(-1)
            text = signerText
        }

        linearLayout.addView(textView)
    }
}
