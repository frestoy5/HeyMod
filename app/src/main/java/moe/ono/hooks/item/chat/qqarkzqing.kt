package moe.ono.hooks.item.chat

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import moe.ono.hooks._base.BaseHookItem
import moe.ono.hooks._core.annotation.HookItem
import org.json.JSONObject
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
                            val info = extractUinAndNick(msgText) ?: return
                            val currentContent = XposedHelpers.getObjectField(msgRecord, "msg") as String
                            if (!currentContent.contains("签名者：")) {
                                XposedHelpers.setObjectField(msgRecord, "msg", currentContent + "\n签名者：${info.first} (${info.second})")
                            }
                        }
                    }
                }
            )
        } catch (e: Throwable) {
            logger.error("卡片uin签名检测 Hook 失败: ${e.message}")
        }
    }

    private fun extractUinAndNick(text: String): Pair<String, String>? {
        return try {
            if (text.trim().startsWith("{")) {
                val json = JSONObject(text)
                if (json.has("meta")) {
                    val meta = json.getJSONObject("meta")
                    val keys = meta.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val obj = meta.optJSONObject(key) ?: continue
                        if (obj.has("host")) {
                            val host = obj.getJSONObject("host")
                            val uin = host.optLong("uin", 0).toString()
                            val nick = host.optString("nick", "未知昵称")
                            return Pair(uin, nick)
                        }
                    }
                }
            }
            val uinPattern = Pattern.compile("\"uin\"\\s*:\\s*\"?(\\d+)\"?")
            val nickPattern = Pattern.compile("\"nick\"\\s*:\\s*\"([^\"]+)\"")
            val uinMatcher = uinPattern.matcher(text)
            val nickMatcher = nickPattern.matcher(text)
            val uin = if (uinMatcher.find()) uinMatcher.group(1) else "未知QQ"
            val nick = if (nickMatcher.find()) nickMatcher.group(1) else "未知昵称"
            Pair(uin, nick)
        } catch (e: Exception) {
            null
        }
    }
}
