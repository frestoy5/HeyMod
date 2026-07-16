package moe.ono.hooks.item.chat

import moe.ono.constants.Constants
import moe.ono.dexkit.TargetManager
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.util.Logger

@HookItem(path = "移植功能/聊天/去除回复自动艾特", description = "硬核版：通过注入回复行为源头类彻底拦截自动@")
class RemoveReplyAt : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            // 【硬核】通过 DexKit 获取动态分析出来的源头 Reply 类
            val replyClass = TargetManager.requireClazz(Constants.ClazzCacheKey_qfun_ReplyIntentClass)
            if (replyClass != null) {
                val handleMsgIntent = replyClass.declaredMethods.firstOrNull { 
                    it.returnType == Void.TYPE && it.parameterTypes.size == 1 && it.parameterTypes[0].name.endsWith("MsgIntent") 
                }
                if (handleMsgIntent != null) {
                    hookBefore(handleMsgIntent) { param ->
                        try {
                            val eventObj = param.args[0]
                            if (eventObj?.javaClass?.name?.contains("MsgOnClickReplyEvent") == true) {
                                val aioMsgItem = eventObj.javaClass.getMethod("getAioMsgItem").invoke(eventObj)
                                val msgRecord = aioMsgItem.javaClass.getMethod("getMsgRecord").invoke(aioMsgItem) as com.tencent.qqnt.kernel.nativeinterface.MsgRecord
                                
                                // 绕过 Kotlin val 限制，利用反射强制修改 senderUid 字段
                                val senderUidField = msgRecord.javaClass.getDeclaredField("senderUid").apply { isAccessible = true }
                                val originalSender = senderUidField.get(msgRecord) as? String ?: ""
                                
                                senderUidField.set(msgRecord, "") // 抹除发送者UID，阻止上游拼装@
                                
                                // 继续让他执行
                                de.robv.android.xposed.XposedBridge.invokeOriginalMethod(param.method, param.thisObject, param.args)
                                param.result = null
                                
                                // 执行完恢复
                                senderUidField.set(msgRecord, originalSender)
                            }
                        } catch (e: Exception) {
                            Logger.w("RemoveReplyAt inner error", e)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("RemoveReplyAt", e)
        }
    }
}