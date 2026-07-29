package moe.ono.hooks.item.developer

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.lxj.xpopup.XPopup
import com.lxj.xpopup.interfaces.OnInputConfirmListener
import moe.ono.creator.PacketHelperDialog
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.SyncUtils
import java.lang.Exception
import java.lang.reflect.Method

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "开发者选项/发送位置卡片",
    description = "发送位置卡片消息，开启后会出现在快捷菜单中"
)
class SendLocationCard : BaseSwitchFunctionHookItem(), IShortcutMenu {

    override fun isAdd(): Boolean {
        // 当开发者选项中的开关开启时，才将该项添加到快捷菜单
        return configIsEnable()
    }

    override val menuName: String
        get() = "发送位置卡片"

    override fun clickHandle(context: Context) {
        if (!configIsEnable()) {
            Toasts.error(context, "发送位置卡片功能未启用")
            return
        }

        // 创建输入框弹窗，获取位置标题和位置简介
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        XPopup.Builder(fixContext)
            .asInputConfirm(
                "发送位置卡片",
                "请输入位置标题",
                "",
                object : OnInputConfirmListener {
                    override fun onConfirm(title: String?) {
                        if (title.isNullOrEmpty()) {
                            Toasts.error(context, "请输入位置标题")
                            return
                        }

                        // 创建输入框弹窗，获取位置简介
                        XPopup.Builder(fixContext)
                            .asInputConfirm(
                                "发送位置卡片",
                                "请输入位置简介",
                                "",
                                object : OnInputConfirmListener {
                                    override fun onConfirm(desc: String?) {
                                        if (desc.isNullOrEmpty()) {
                                            Toasts.error(context, "请输入位置简介")
                                            return
                                        }

                                        // 构造位置卡片JSON模板
                                        val locationCardTemplate = """{
    "app": "com.tencent.map",
    "config": {
        "autosize": false,
        "ctime": ${System.currentTimeMillis() / 1000},
        "forward": true,
        "token": "65953cdd33534eb26ac0f8381dab791e",
        "type": "normal"
    },
    "desc": "",
    "from": 1,
    "meta": {
        "Location.Search": {
            "address": "$desc",
            "enum_relation_type": 1,
            "from": "plusPanel",
            "from_account": 1211556192,
            "id": "",
            "lat": "39.018193",
            "lng": "125.800029",
            "name": "$title",
            "uint64_peer_account": 184796527
        }
    },
    "prompt": "[位置]$title",
    "ver": "1.1.2.21",
    "view": "LocationShare"
}"""

                                        // 启动PacketHelper并填入位置卡片JSON
                                        SyncUtils.runOnUiThread {
                                            try {
                                                // 显示 PacketHelper 对话框
                                                PacketHelperDialog.createView(null, context, locationCardTemplate)
                                                
                                                // 使用反射调用 setSendTypeToArk 方法
                                                try {
                                                    val setSendTypeMethod: Method = PacketHelperDialog::class.java.getDeclaredMethod("setSendTypeToArk")
                                                    setSendTypeMethod.invoke(null)
                                                } catch (e: Exception) {
                                                    // 如果方法不存在，忽略
                                                }
                                                
                                                // 使用反射调用 performAutoSend 方法
                                                Handler(Looper.getMainLooper()).postDelayed({
                                                    try {
                                                        val performAutoSendMethod: Method = PacketHelperDialog::class.java.getDeclaredMethod("performAutoSend")
                                                        performAutoSendMethod.invoke(null)
                                                    } catch (e: Exception) {
                                                        // 如果方法不存在，忽略
                                                    }
                                                }, 100)
                                            } catch (e: Exception) {
                                                Toasts.error(context, "发送位置卡片失败: ${e.message}")
                                            }
                                        }
                                    }
                                }
                            )
                            .show()
                    }
                }
            )
            .show()
    }

    override fun entry(classLoader: ClassLoader) {
        // 点击类/菜单类功能无需实现具体的hook逻辑
    }
}
