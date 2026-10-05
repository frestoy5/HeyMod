package moe.ono.hooks.base.util

import android.app.Activity
import android.content.Intent
import android.view.View
import moe.ono.activity.OUOSettingActivity
import moe.ono.hooks.XHook
import moe.ono.hooks._base.ApiHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.util.Initiator
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import java.lang.reflect.Method

@HookItem(path = "PopupMenuDialog 注入入口")
class PopupMenuDialogInjector : ApiHookItem() {

    private val menuId = 199299
    private val menuTitle = "野生猫娘奶"
    private val menuSubtitle = "设置"

    override fun entry(classLoader: ClassLoader) {
        try {
            val popupMenuDialogClass = Initiator.loadClass("com.tencent.widget.PopupMenuDialog")
            if (popupMenuDialogClass == null) {
                Logger.e("PopupMenuDialogInjector", "无法找到 PopupMenuDialog 类")
                return
            }

            val createAndAttachItemsView = findMethod(popupMenuDialogClass, "createAndAttachItemsView")
            if (createAndAttachItemsView != null) {
                XHook.hookBefore(createAndAttachItemsView) { param ->
                    try {
                        val arrayList = param.args[1] as? MutableList<Any>
                        if (arrayList.isNullOrEmpty()) {
                            return@hookBefore
                        }

                        val menuItemClass = arrayList[0].javaClass

                        val menuItem = try {
                            menuItemClass.getDeclaredConstructor(
                                Int::class.javaPrimitiveType,
                                String::class.java,
                                String::class.java,
                                Int::class.javaPrimitiveType
                            ).newInstance(menuId, menuTitle, menuSubtitle, 3)
                        } catch (e: Exception) {
                            Logger.e("PopupMenuDialogInjector", "创建菜单项失败: ${e.message}")
                            return@hookBefore
                        }

                        try {
                            val activity = getCurrentActivity()
                            if (activity != null) {
                                val drawable = activity.getDrawable(android.R.drawable.ic_menu_more)
                                if (drawable != null) {
                                    val field = menuItemClass.getDeclaredField("drawable")
                                    field.isAccessible = true
                                    field.set(menuItem, drawable)
                                }
                            }
                        } catch (e: Exception) {
                            Logger.e("PopupMenuDialogInjector", "设置图标失败: ${e.message}")
                        }

                        arrayList.add(0, menuItem)

                        Logger.d("PopupMenuDialogInjector", "成功注入菜单项: $menuTitle")
                    } catch (e: Exception) {
                        Logger.e("PopupMenuDialogInjector", "注入失败: ${e.message}")
                    }
                }
                Logger.d("PopupMenuDialogInjector", "createAndAttachItemsView Hook 成功")
            }

            val onClickMethod = findMethod(popupMenuDialogClass, "onClick")
            if (onClickMethod != null) {
                XHook.hookBefore(onClickMethod) { param ->
                    try {
                        val view = param.args[0] as? View ?: return@hookBefore
                        if (view.id == menuId) {
                            val activity = getCurrentActivity()
                            if (activity != null) {
                                SyncUtils.runOnUiThread {
                                    val intent = Intent(activity, OUOSettingActivity::class.java)
                                    activity.startActivity(intent)
                                }
                                Logger.d("PopupMenuDialogInjector", "启动 野生猫娘奶 设置页面")
                            } else {
                                Logger.e("PopupMenuDialogInjector", "获取 Activity 失败")
                            }
                        }
                    } catch (e: Exception) {
                        Logger.e("PopupMenuDialogInjector", "点击处理失败: ${e.message}")
                    }
                }
                Logger.d("PopupMenuDialogInjector", "onClick Hook 成功")
            }

        } catch (e: Exception) {
            Logger.e("PopupMenuDialogInjector", "初始化失败: ${e.message}")
        }
    }

    private fun findMethod(clazz: Class<*>, methodName: String): Method? {
        return try {
            clazz.getDeclaredMethod(methodName)
        } catch (_: NoSuchMethodException) {
            try {
                clazz.getDeclaredMethod(methodName, View::class.java)
            } catch (_: NoSuchMethodException) {
                Logger.e("PopupMenuDialogInjector", "找不到方法: $methodName")
                null
            }
        }
    }

    private fun getCurrentActivity(): Activity? {
        return try {
            val activityThreadClass = Class.forName("android.app.ActivityThread")
            val currentActivityThread = activityThreadClass.getDeclaredMethod("currentActivityThread")
            val activityThread = currentActivityThread.invoke(null)
            val activitiesField = activityThreadClass.getDeclaredField("mActivities")
            activitiesField.isAccessible = true
            val activities = activitiesField.get(activityThread) as? Map<*, *>
            if (!activities.isNullOrEmpty()) {
                val activityRecord = activities.values.firstOrNull()
                if (activityRecord != null) {
                    val activityClass = activityRecord.javaClass
                    val activityField = activityClass.getDeclaredField("activity")
                    activityField.isAccessible = true
                    return activityField.get(activityRecord) as? Activity
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}