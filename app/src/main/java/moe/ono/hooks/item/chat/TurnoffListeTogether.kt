package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.LinearLayout
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.protocol.sendPacket
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import org.json.JSONObject

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/关闭一起听",
    description = "关闭群聊中的一起听功能\n* 点击打开配置弹窗并启用\n* 启用后可在快捷菜单中调出"
)
class CloseTogetherListenHelper : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        // 注册到快捷栏菜单中
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(CloseTogetherListenHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "关闭一起听歌"

            override fun clickHandle(context: Context) {
                showCloseDialog(context)
            }
        })
    }

    override fun onClick(context: Context?) {
        context?.let { showCloseDialog(it) }
    }

    override fun alwaysRun(): Boolean {
        // 确保启动时始终执行 entry 注册快捷菜单监听
        return true
    }

    private fun showCloseDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("关闭一起听歌")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // 1. 启用开关 CheckBox
        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用关闭一起听歌"
            isChecked = getItem(CloseTogetherListenHelper::class.java).isEnabled
            setOnCheckedChangeListener { _, isChecked ->
                getItem(CloseTogetherListenHelper::class.java).isEnabled = isChecked
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(Constants.PrekClickableXXX + getItem(CloseTogetherListenHelper::class.java).path, isChecked)
                    .apply()
                Toasts.info(fixContext, if (isChecked) "关闭一起听已启用" else "关闭一起听已禁用")
            }
        }
        root.addView(cbEnable)

        val inputMarginTop = (12 * fixContext.resources.displayMetrics.density).toInt()

        // 2. 目标群号输入框 (手动输入)
        val tilGroup = TextInputLayout(fixContext).apply {
            hint = "目标群号"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etGroup = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "请输入群号"
        }
        tilGroup.addView(etGroup)
        root.addView(tilGroup)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("立即关闭") { d, _ ->
            val g = etGroup.text?.toString()?.trim().orEmpty()

            if (g.length < 5) {
                Toasts.error(fixContext, "群号不规范")
                return@setPositiveButton
            }

            Thread {
                doProtoWork(fixContext, g)
            }.start()
            d.dismiss()
        }
        builder.show()
    }

    private fun doProtoWork(context: Context, sG: String) {
        try {
            val groupNum = sG.toLong()

            val json = JSONObject().apply {
                put("1", 1)      // 操作类型: 1 表示关闭
                put("2", groupNum) // 群号
                put("3", 3)      // 固定值
            }

            Logger.d("CloseTogetherListenHelper", "发送协议: ${json.toString(2)}")
            
            sendPacket("QQAIOMediaSvc.room_operation", json.toString())
            SyncUtils.runOnUiThread {
                Toasts.success(context, "已发送关闭一起听指令")
            }
        } catch (e: Exception) {
            Logger.e("CloseTogetherListenHelper", e)
            SyncUtils.runOnUiThread {
                Toasts.error(context, "错误: ${e.message}")
            }
        }
    }
}