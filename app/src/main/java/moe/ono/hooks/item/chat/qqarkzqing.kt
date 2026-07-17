package moe.ono.hooks.item.chat

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import moe.ono.hooks._base.BaseHookItem
import moe.ono.hooks._core.annotation.HookItem
import java.util.regex.Pattern

@HookItem(name = "聊天与消息/卡片uin签名检测", description = "检测卡片消息中的uin并展示签名者")
class CardUinSignerHook : BaseHookItem() {

    override fun init() {
        try {
            val classLoader = javaClass.classLoader ?: return
            val msgRecordClass = XposedHelpers.findClass("com.tencent.mobileqq.data.MessageRecord", classLoader)
            
            XposedHelpers.findAndHookMethod(
                "com.tencent.mobileqq.activity.aio.item.ArkAppItemBuilder", 
                classLoader,
                "createBubbleView", 
                msgRecordClass,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val msgRecord = param.args[0] ?: return
                        val msgText = XposedHelpers.getObjectField(msgRecord, "msg") as? String ?: return
                        
                        if (msgText.contains("\"uin\"") || msgText.contains("uin=")) {
                            val uin = extractUin(msgText) ?: "未知QQ"
                            val currentContent = XposedHelpers.getObjectField(msgRecord, "msg") as String
                            if (!currentContent.contains("签名者：")) {
                                XposedHelpers.setObjectField(msgRecord, "msg", currentContent + "\n签名者：$uin")
                            }
                        }
                    }
                }
            )
        } catch (e: Throwable) {
            logger.error("卡片uin签名检测 Hook 失败: ${e.message}")
        }
    }

    private fun extractUin(text: String): String? {
        return try {
            val pattern = Pattern.compile("\"uin\"\\s*:\\s*\"?(\\d+)\"?")
            val matcher = pattern.matcher(text)
            if (matcher.find()) matcher.group(1) else null
        } catch (e: Exception) {
            null
        }
    }
}
