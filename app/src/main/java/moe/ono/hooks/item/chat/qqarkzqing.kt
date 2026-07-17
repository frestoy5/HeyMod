package moe.ono.hooks.item.chat

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import moe.ono.hooks._base.BaseHookItem
import moe.ono.hooks._core.annotation.HookItem
import org.json.JSONObject
import java.util.regex.Pattern

@HookItem(name = "聊天与消息/卡片UIN签名检测", description = "检测卡片消息中的uin并展示签名者")
class CardUinSignerHook : BaseHookItem() {

    override fun init() {
        // 针对 NTQQ 架构的消息接收回调进行 Hook（通用底层逻辑）
        // 这里以 Hook 常见的 Ark/Json 卡片解析或消息填充为例
        try {
            val msgRecordClass = XposedHelpers.findClass("com.tencent.mobileqq.data.MessageRecord", org.json.JSONObject::class.java.classLoader)
            
            // 示例：Hook 消息渲染或接收层
            XposedHelpers.findAndHookMethod(
                "com.tencent.mobileqq.activity.aio.item.ArkAppItemBuilder", // 或者是 NTQQ 对应的渲染类
                org.json.JSONObject::class.java.classLoader,
                "createBubbleView", // 依据具体卡片渲染函数调整
                msgRecordClass,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val msgRecord = param.args[0] ?: return
                        
                        // 获取卡片消息的文本内容（通常存储在 msg 或 extStr 中）
                        val msgText = XposedHelpers.getObjectField(msgRecord, "msg") as? String ?: return
                        
                        // 1. 检测是否存在 uin
                        if (msgText.contains("\"uin\"") || msgText.contains("uin=")) {
                            val uin = extractUin(msgText) ?: "未知QQ"
                            
                            // 2. 动态修改消息，或者通过注入机制在下方追加显示
                            // 这里可以通过修改卡片下方的摘要，或者在消息里追加文本
                            val signature = "\n签名者：$uin 自签"
                            
                            // 避免重复追加
                            val currentContent = XposedHelpers.getObjectField(msgRecord, "msg") as String
                            if (!currentContent.contains("签名者：")) {
                                // 也可以利用 HeyMod 内置的 NtGrayTipHelper 在下方生成一条灰色提示线
                                // moe.ono.bridge.ntapi.NtGrayTipHelper.showGrayTip(...)
                            }
                        }
                    }
                }
            )
        } catch (e: Throwable) {
            // 打印日志方便调试
            logger.error("CardUinSignerHook 加载失败: ${e.message}")
        }
    }

    /**
     * 从卡片文本（JSON/XML）中提取 UIN 号码
     */
    private fun extractUin(text: String): String? {
        return try {
            // 尝试通过正则匹配 "uin":"123456" 或 "uin":123456
            val pattern = Pattern.compile("\"uin\"\\s*:\\s*\"?(\\d+)\"?")
            val matcher = pattern.matcher(text)
            if (matcher.find()) {
                matcher.group(1)
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }
}
