package moe.ono.hooks.item.qfun

import android.view.View
import com.tencent.qqnt.kernel.nativeinterface.MsgAttributeInfo
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQMessageViewListener
import moe.ono.util.QAppUtils

@HookItem(path = "移植功能/聊天/默认气泡和字体", description = "在聊天界面中将他人的气泡和字体全部显示为默认")
class DefaultBubbleAndFont : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        QQMessageViewListener.addMessageViewUpdateListener(this, object : QQMessageViewListener.OnChatViewUpdateListener {
            override fun onViewUpdateAfter(msgItemView: View, msgRecordObj: Any) {
                val msgRecord = msgRecordObj as MsgRecord
                if (msgRecord.senderUin != QAppUtils.getCurrentUin().toLongOrNull()) {
                    msgRecord.msgAttrs = HashMap<Int, MsgAttributeInfo>()
                }
            }
        })
    }
}