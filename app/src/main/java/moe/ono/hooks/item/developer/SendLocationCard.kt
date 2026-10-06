package moe.ono.hooks.item.developer

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.lxj.xpopup.XPopup
import com.lxj.xpopup.interfaces.OnInputConfirmListener
import moe.ono.creator.PacketHelperDialog
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.item.chat.BottomShortcutMenu
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.SyncUtils
import java.lang.Exception
import java.lang.reflect.Method

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "开发者选项/发送位置卡片",
    description = "发送位置卡片消息，开启后会出现在快捷菜单中\n* 点击打开工具"
)
class SendLocationCard : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(SendLocationCard::class.java).isEnabled
            }

            override val menuName: String
                get() = "发送位置卡片"

            override fun clickHandle(context: Context) {
                showMainDialog(context)
            }
        })
    }

    override fun onClick(context: Context?) {
        context?.let { showMainDialog(it) }
    }

    override fun alwaysRun(): Boolean {
        return true
    }

    private fun showMainDialog(context: Context) {
        if (!getItem(SendLocationCard::class.java).isEnabled) {
            Toasts.error(context, "发送位置卡片功能未启用，请在开发者选项中开启")
            return
        }

        val fixContext = CommonContextWrapper.createAppCompatContext(context)

        // 创建输入框弹窗，获取位置标题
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
}
