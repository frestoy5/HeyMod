package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.widget.ImageView
import android.widget.LinearLayout
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem

@HookItem(
    path = "聊天与消息/禁用泡泡图标",
    description = "将聊天界面中的泡泡图标替换为红包图标。"
)
class DisablePaoPaoIcon : BaseSwitchFunctionHookItem() {

    @SuppressLint("DiscouragedApi")
    override fun entry(classLoader: ClassLoader) {
        try {
            // 目标类名
            val targetClassName = "com.tencent.qqnt.aio.shortcutbar.PanelIconLinearLayout"
            
            // 查找目标类
            val targetClass = XposedHelpers.findClass(targetClassName, classLoader)
            
            // 查找目标方法（参数为 int, String, null）
            val methods = targetClass.declaredMethods
            var hooked = false
            
            for (method in methods) {
                val paramTypes = method.parameterTypes
                if (paramTypes.size == 3 &&
                    paramTypes[0] == Int::class.java &&
                    paramTypes[1] == String::class.java) {
                    // 找到匹配的方法，进行挂钩
                    XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (!this@DisablePaoPaoIcon.configIsEnable()) return
                            handleIconReplace(param, classLoader)
                        }
                    })
                    hooked = true
                    XposedBridge.log("禁用泡泡图标-成功挂钩方法: ${method.name}")
                    break
                }
            }
            
            if (!hooked) {
                // 如果没找到匹配的方法，尝试查找其他可能的方法
                hookAlternativeMethod(targetClass, classLoader)
            }
            
        } catch (e: Throwable) {
            XposedBridge.log("禁用泡泡图标-加载失败: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * 处理图标替换
     */
    @SuppressLint("DiscouragedApi")
    private fun handleIconReplace(param: XC_MethodHook.MethodHookParam, classLoader: ClassLoader) {
        try {
            val layout = param.thisObject as? LinearLayout
            if (layout == null) {
                XposedBridge.log("禁用泡泡图标-Layout为空")
                return
            }
            
            // 查找tag为1016的ImageView（泡泡图标）
            var icon: ImageView? = null
            for (i in 0 until layout.childCount) {
                val child = layout.getChildAt(i)
                if (child is ImageView) {
                    val tag = child.tag
                    if (tag == 1016) {
                        icon = child
                        break
                    }
                }
            }
            
            if (icon == null) {
                XposedBridge.log("禁用泡泡图标-未找到泡泡图标")
                return
            }
            
            // 获取Context
            val context = layout.context
            val packageName = context.packageName
            
            // 获取红包图标资源ID
            val hbId = context.resources.getIdentifier(
                "qui_red_envelope_aio_oversized_light_selector",
                "drawable",
                packageName
            )
            
            if (hbId == 0) {
                XposedBridge.log("禁用泡泡图标-未找到红包图标资源，尝试其他资源名")
                // 尝试其他可能的资源名
                val alternativeNames = listOf(
                    "red_envelope_aio_oversized_light_selector",
                    "qq_red_envelope_icon",
                    "aio_red_envelope_icon"
                )
                var found = false
                for (name in alternativeNames) {
                    val id = context.resources.getIdentifier(name, "drawable", packageName)
                    if (id != 0) {
                        icon.tag = 1004
                        icon.contentDescription = "红包"
                        icon.setImageResource(id)
                        XposedBridge.log("禁用泡泡图标-使用替代资源: $name")
                        found = true
                        break
                    }
                }
                if (!found) {
                    XposedBridge.log("禁用泡泡图标-未找到任何红包图标资源")
                    return
                }
            } else {
                // 替换图标
                icon.tag = 1004
                icon.contentDescription = "红包"
                icon.setImageResource(hbId)
                XposedBridge.log("禁用泡泡图标-成功替换为红包图标")
            }
            
        } catch (e: Exception) {
            XposedBridge.log("禁用泡泡图标-替换失败: ${e.message}")
        }
    }
    
    /**
     * 备选挂钩方案
     */
    private fun hookAlternativeMethod(targetClass: Class<*>, classLoader: ClassLoader) {
        try {
            // 尝试挂钩onMeasure或onLayout方法
            val methodNames = listOf("onMeasure", "onLayout", "updateIcon", "refreshIcon", "setIcon")
            
            for (methodName in methodNames) {
                try {
                    val methods = targetClass.declaredMethods
                    for (method in methods) {
                        if (method.name == methodName) {
                            XposedBridge.hookMethod(method, object : XC_MethodHook() {
                                override fun afterHookedMethod(param: MethodHookParam) {
                                    if (!this@DisablePaoPaoIcon.configIsEnable()) return
                                    handleIconReplace(param, classLoader)
                                }
                            })
                            XposedBridge.log("禁用泡泡图标-通过备选方案挂钩成功: $methodName")
                            return
                        }
                    }
                } catch (e: Throwable) {
                    // continue
                }
            }
            
            XposedBridge.log("禁用泡泡图标-所有备选方案均失败")
            
        } catch (e: Throwable) {
            XposedBridge.log("禁用泡泡图标-备选挂钩失败: ${e.message}")
        }
    }
}