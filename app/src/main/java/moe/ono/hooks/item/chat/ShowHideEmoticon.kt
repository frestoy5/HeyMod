package moe.ono.hooks.item.chat

import de.robv.android.xposed.XC_MethodHook
import moe.ono.HostInfo
import moe.ono.dexkit.DexKitTask
import moe.ono.dexkit.TargetManager
import moe.ono.hooks.XHook
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.base.BaseQuery
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Field
import java.lang.reflect.Modifier

@HookItem(
    path = "聊天与消息/显示隐藏表情",
    description = "让隐藏或处于灰度中的表情强制显示到表情列表中。"
)
class ShowHideEmoticon : BaseSwitchFunctionHookItem(), DexKitTask {

    override fun onHook() {
        val hostClassLoader = HostInfo.classLoader ?: Thread.currentThread().contextClassLoader

        // 强行把灰度表情塞入面板
        forceGrayEmoticonsIntoPanels(hostClassLoader)

        // 强制显示处于灰度或隐藏的表情
        try {
            val resInfoClass = Class.forName("com.tencent.mobileqq.emoticon.QQSysAndEmojiResInfo", true, hostClassLoader)
            resInfoClass.declaredMethods
                .filter { m -> (m.returnType.name == "boolean" || m.returnType.name == "java.lang.Boolean") && !Modifier.isAbstract(m.modifiers) }
                .forEach { method ->
                    method.hookBefore { param -> param.result = false }
                }
        } catch (e: Exception) {
            // 容错
        }

        try {
            val sysEmojiClass = Class.forName("com.tencent.qqnt.kernel.nativeinterface.SysEmoji", true, hostClassLoader)
            val isHideField = sysEmojiClass.getDeclaredField("isHide").apply { isAccessible = true }
            sysEmojiClass.findMethodByName("getIsHide").hookBefore { param ->
                val emoji = param.thisObject
                isHideField.set(emoji, false)
            }
        } catch (e: Exception) {
            // 容错
        }

        try {
            val commonTabEmojiInfoClass = Class.forName("com.tencent.qqnt.kernel.nativeinterface.CommonTabEmojiInfo", true, hostClassLoader)
            val isHideField = commonTabEmojiInfoClass.getDeclaredField("isHide").apply { isAccessible = true }
            commonTabEmojiInfoClass.findMethodByName("getIsHide").hookBefore { param ->
                val emoji = param.thisObject
                isHideField.set(emoji, false)
            }
        } catch (e: Exception) {
            // 容错
        }
    }

    override fun getQueryMap(): Map<String, BaseQuery> = mapOf(
        "QQSysFaceResImpl" to (FindClass().apply {
            searchPackages("com.tencent.mobileqq.emoticon.kernel")
            matcher {
                superClass("com.tencent.mobileqq.emoticon.QQSysFaceResImpl")
                methods {
                    add { name("parseConfigData") }
                }
            }
        } as BaseQuery)
    )

    private fun forceGrayEmoticonsIntoPanels(hostClassLoader: ClassLoader) {
        try {
            // 巧妙拼接，避开 Kotlin 编译器对 '$' 转义字符的严苛报错限制
            val switcherClassName = "com.tencent.mobileqq.emoticon.QQSysFaceSwitcher" + '$' + "enableAddSingleDownloadSysFaceToCache" + '$' + "2"
            val switcherClass = Class.forName(switcherClassName, true, hostClassLoader)
            val invokeMethod = switcherClass.declaredMethods.firstOrNull { m ->
                m.name == "invoke" && (m.returnType.name == "boolean" || m.returnType.name == "java.lang.Boolean")
            } ?: throw NoSuchMethodException("invoke method not found in QQSysFaceSwitcher")
            
            invokeMethod.hookBefore { it.result = true }
        } catch (e: Exception) {
            // 容错
        }

        try {
            val resInfoClass = Class.forName("com.tencent.mobileqq.emoticon.QQSysAndEmojiResInfo", true, hostClassLoader)
            val sysFaceResClass = Class.forName("com.tencent.mobileqq.emoticon.QQSysFaceResImpl", true, hostClassLoader)
            
            val orderListField = resInfoClass.findFieldByName("mOrderList")
            val extOrderListField = sysFaceResClass.findFieldByName("mExtAniStickerOrderList")

            val sysFaceResImplClass = requireClass("QQSysFaceResImpl")
            
            val emojiPanelCategoryClass = Class.forName("com.tencent.qqnt.kernel.nativeinterface.EmojiPanelCategory", true, hostClassLoader)
            val sysEmojiGroupClass = Class.forName("com.tencent.qqnt.kernel.nativeinterface.SysEmojiGroup", true, hostClassLoader)

            val targetMethod = sysFaceResImplClass.declaredMethods.firstOrNull { m ->
                m.returnType.name == "void" && m.parameterTypes.size == 4 &&
                m.parameterTypes[0] == emojiPanelCategoryClass &&
                m.parameterTypes[1] == sysEmojiGroupClass &&
                m.parameterTypes[2] == java.util.ArrayList::class.java &&
                m.parameterTypes[3] == java.util.ArrayList::class.java
            } ?: throw NoSuchMethodException("Target method in QQSysFaceResImpl not found")

            val otherPanelVal = emojiPanelCategoryClass.getField("OTHER_PANEL").get(null)
            val groupNameField = sysEmojiGroupClass.getDeclaredField("groupName").apply { isAccessible = true }

            targetMethod.hookBefore { param ->
                val category = param.args[0]
                if (category != otherPanelVal) return@hookBefore

                val sysEmojiGroup = param.args[1]
                val groupName = groupNameField.get(sysEmojiGroup) as? String
                if (groupName.isNullOrEmpty()) {
                    groupNameField.set(sysEmojiGroup, "最近新增")
                }

                val owner = param.thisObject
                param.args[2] = orderListField.get(owner)
                param.args[3] = extOrderListField.get(owner)
            }
        } catch (e: Exception) {
            // 容错
        }
    }

    // --- HeyMod 适配工具方法 (极高稳定性，防编译/运行时崩溃) ---

    private fun Member.hookBefore(callback: (param: XC_MethodHook.MethodHookParam) -> Unit) {
        XHook.hookBefore(this) { param -> callback(param) }
    }

    private fun Class<*>.findMethodByName(name: String): Method {
        return this.declaredMethods.firstOrNull { it.name == name }
            ?: throw NoSuchMethodException("Method $name not found in ${this.name}")
    }

    private fun Class<*>.findFieldByName(name: String): Field {
        return this.declaredFields.firstOrNull { it.name == name }?.apply { isAccessible = true }
            ?: throw NoSuchFieldException("Field $name not found in ${this.name}")
    }

    private fun requireClass(name: String): Class<*> {
        return try {
            val targetManagerClass = TargetManager::class.java
            val instance = try {
                targetManagerClass.getField("INSTANCE").get(null)
            } catch (e: Exception) {
                TargetManager
            }
            val method = targetManagerClass.declaredMethods.firstOrNull { 
                it.name == "getClass" && it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java 
            } ?: throw NoSuchMethodException("getClass method not found")
            method.invoke(instance, name) as? Class<*>
        } catch (e: Exception) {
            null
        } ?: throw ClassNotFoundException("Class $name was not found by DexKit task")
    }
}
