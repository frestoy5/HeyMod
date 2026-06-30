package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.protocol.sendPacket
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Logger
import moe.ono.util.Session
import moe.ono.util.SyncUtils
import org.json.JSONObject

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/快捷栏协议助手",
    description = "自定义发送群聊快捷栏配置包\n* 点击进入配置\n* 启用后可在快捷菜单中调出"
)
class ShortcutBarHelper : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        // 注册到快捷栏菜单中
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(ShortcutBarHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "设置快捷栏"

            override fun clickHandle(context: Context) {
                showShortcutDialog(context)
            }
        })

        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(ShortcutBarHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "喵喵喵"

            override fun clickHandle(context: Context) {
                Toasts.success(context, "喵喵喵.")
            }
        })
    }

    override fun onClick(context: Context?) {
        context?.let { showShortcutDialog(it) }
    }

    override fun alwaysRun(): Boolean {
        // 确保启动时始终执行 entry 注册快捷菜单监听
        return true
    }

    private fun showShortcutDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("快捷栏协议助手")
        builder.setMessage("配置群聊快捷栏选项")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // 目标群号输入框
        val tilGroup = TextInputLayout(fixContext).apply { hint = "目标群号" }
        val etGroup = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            // 自动获取当前会话群号（若处于群聊中）
            val contact = Session.getContact()
            val currentPeer = if (contact?.chatType == 2) contact.peerUid else ""
            setText(currentPeer)
        }
        tilGroup.addView(etGroup)
        root.addView(tilGroup)

        val inputMarginTop = (8 * fixContext.resources.displayMetrics.density).toInt()

        // 按钮名称输入框
        val tilName = TextInputLayout(fixContext).apply {
            hint = "按钮名称"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etName = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilName.addView(etName)
        root.addView(tilName)

        // 预览图 URL 输入框
        val tilPreview = TextInputLayout(fixContext).apply {
            hint = "预览图URL (可空)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etPreview = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilPreview.addView(etPreview)
        root.addView(tilPreview)

        // 跳转 URL 输入框
        val tilUrl = TextInputLayout(fixContext).apply {
            hint = "跳转URL/mqqapi"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etUrl = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
        }
        tilUrl.addView(etUrl)
        root.addView(tilUrl)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("立即发送") { d, _ ->
            val g = etGroup.text?.toString()?.trim().orEmpty()
            val n = etName.text?.toString()?.trim().orEmpty()
            val p = etPreview.text?.toString()?.trim().orEmpty()
            val u = etUrl.text?.toString()?.trim().orEmpty()

            if (g.length < 5 || n.isEmpty()) {
                Toasts.error(fixContext, "群号或名称不规范")
                return@setPositiveButton
            }

            Thread {
                doProtoWork(fixContext, g, n, p, u)
            }.start()
            d.dismiss()
        }
        builder.show()
    }

    private fun doProtoWork(context: Context, sG: String, sN: String, sP: String, sU: String) {
        try {
            val groupNum = sG.toLong()
            val traceId = "qn_${System.currentTimeMillis()}"

            val json = JSONObject().apply {
                put("1", 38667)
                put("2", 0)
                put("3", 0)

                val f4 = JSONObject().apply {
                    put("1", groupNum)

                    val f4_2 = JSONObject().apply {
                        put("1", traceId)
                        put("3", 3)
                        put("4", sN)
                        put("5", sP)
                        put("6", "")
                        put("7", sU)
                    }

                    put("2", f4_2)
                    put("3", 1)
                }

                put("4", f4)
                put("6", "android 9.2.66")
            }

            // 使用 HeyMod 原生的发包桥
            sendPacket("OidbSvcTrpcTcp.0x970b_0", json.toString())
            SyncUtils.runOnUiThread {
                Toasts.success(context, "快捷栏数据已下发")
            }
        } catch (e: Exception) {
            Logger.e("ShortcutBarHelper", e)
            SyncUtils.runOnUiThread {
                Toasts.error(context, "错误: ${e.message}")
            }
        }
    }
}