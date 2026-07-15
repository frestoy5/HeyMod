package moe.ono.hooks.item.chat

import de.robv.android.xposed.XC_MethodHook
import moe.ono.HostInfo
import moe.ono.dexkit.DexKitTask
import moe.ono.dexkit.TargetManager
import moe.ono.hooks.XHook
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.base.BaseMatcher
import com.tencent.qqnt.kernel.nativeinterface.CommonTabEmojiInfo
import com.tencent.qqnt.kernel.nativeinterface.EmojiPanelCategory
import com.tencent.qqnt.kernel.nativeinterface.SysEmoji
import com.tencent.qqnt.kernel.nativeinterface.SysEmojiGroup
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Field
import java.lang.reflect.Modifier

@HookItem(
    path = "聊天与消息/显示隐藏表情",
    description = "让隐藏或处于灰度的大型丑到爆的黄色表情塞入面板。"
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
                .filter { m -> (m.returnType == java.lang.Boolean.TYPE || m.returnType == java.lang.Boolean::class.java) && !Modifier.isAbstract(m.modifiers) }
                .forEach { method ->
                    method.hookBefore { param -> param.result = false }
                }
        } catch (e: Exception) {
            // 容错处理
        }

        try {
            SysEmoji::class.java.findMethodByName("getIsHide").hookBefore { param ->
                val emoji = param.thisObject as SysEmoji
                emoji.isHide = false
            }
        } catch (e: Exception) {
            // 容错处理
        }

        try {
            CommonTabEmojiInfo::class.java.findMethodByName("getIsHide").hookBefore { param ->
                val emoji = param.thisObject as CommonTabEmojiInfo
                emoji.isHide = false
            }
        } catch (e: Exception) {
            // 容错处理
        }
    }

    override fun getQueryMap(): Map<String, BaseMatcher> = mapOf(
        "QQSysFaceResImpl" to FindClass().apply {
            searchPackages("com.tencent.mobileqq.emoticon.kernel")
            matcher {
                superClass("com.tencent.mobileqq.emoticon.QQSysFaceResImpl")
                methods {
                    add { name("parseConfigData") }
                }
            }
        }
    )

    private fun forceGrayEmoticonsIntoPanels(hostClassLoader: ClassLoader) {
        try {
            val switcherClass = Class.forName("com.tencent.mobileqq.emoticon.QQSysFaceSwitcher\$enableAddSingleDownloadSysFaceToCache\$2", true, hostClassLoader)
            val invokeMethod = switcherClass.declaredMethods.firstOrNull { m ->
                m.name == "invoke" && (m.returnType == java.lang.Boolean.TYPE || m.returnType == java.lang.Boolean::class.java)
            } ?: throw NoSuchMethodException("invoke method not found in QQSysFaceSwitcher")
            
            invokeMethod.hookBefore { it.result = true }
        } catch (e: Exception) {
            // 容错处理
        }

        try {
            val resInfoClass = Class.forName("com.tencent.mobileqq.emoticon.QQSysAndEmojiResInfo", true, hostClassLoader)
            val sysFaceResClass = Class.forName("com.tencent.mobileqq.emoticon.QQSysFaceResImpl", true, hostClassLoader)
            
            val orderListField = resInfoClass.findFieldByName("mOrderList")
            val extOrderListField = sysFaceResClass.findFieldByName("mExtAniStickerOrderList")

            val sysFaceResImplClass = requireClass("QQSysFaceResImpl")
            val targetMethod = sysFaceResImplClass.declaredMethods.firstOrNull { m ->
                m.returnType == java.lang.Void.TYPE && m.parameterTypes.size == 4 &&
                m.parameterTypes[0] == EmojiPanelCategory::class.java &&
                m.parameterTypes[1] == SysEmojiGroup::class.java &&
                m.parameterTypes[2] == java.util.ArrayList::class.java &&
                m.parameterTypes[3] == java.util.ArrayList::class.java
            } ?: throw NoSuchMethodException("Target method in QQSysFaceResImpl not found")

            targetMethod.hookBefore { param ->
                val category = param.args[0] as EmojiPanelCategory
                if (category != EmojiPanelCategory.OTHER_PANEL) return@hookBefore

                val groupName = (param.args[1] as SysEmojiGroup).groupName
                if (groupName.isNullOrEmpty()) {
                    (param.args[1] as SysEmojiGroup).groupName = "最近新增"
                }

                val owner = param.thisObject
                param.args[2] = orderListField.get(owner)
                param.args[3] = extOrderListField.get(owner)
            }
        } catch (e: Exception) {
            // 容错处理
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
        return TargetManager.get().getClass(name)
            ?: throw ClassNotFoundException("Class $name was not found by DexKit task")
    }
}
