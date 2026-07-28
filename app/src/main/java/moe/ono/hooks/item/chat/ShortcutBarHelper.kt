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
import moe.ono.util.Session
import moe.ono.util.SyncUtils
import org.json.JSONObject

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/快捷栏协议助手",
    description = "自定义发送群聊快捷栏配置包\n* 点击打开配置弹窗并启用\n* 启用后可在快捷菜单中调出"
)
class ShortcutBarHelper : BaseClickableFunctionHookItem() {

    companion object {
        // 固定值常量
        private const val BIZ_ID = "102820500"
        private const val BIZ_KEY = "FOcBaDadQ"
        private const val ACTION_TYPE = 6
        private const val SOURCE = "TeaTea"
    }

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

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // 1. 启用开关 CheckBox
        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用快捷栏协议助手"
            isChecked = getItem(ShortcutBarHelper::class.java).isEnabled
            setOnCheckedChangeListener { _, isChecked ->
                getItem(ShortcutBarHelper::class.java).isEnabled = isChecked
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(Constants.PrekClickableXXX + getItem(ShortcutBarHelper::class.java).path, isChecked)
                    .apply()
                Toasts.info(fixContext, if (isChecked) "协议助手已启用" else "协议助手已禁用")
            }
        }
        root.addView(cbEnable)

        val inputMarginTop = (12 * fixContext.resources.displayMetrics.density).toInt()

        // 2. 目标群号输入框 (自动获取当前群号)
        val tilGroup = TextInputLayout(fixContext).apply {
            hint = "目标群号"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etGroup = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            // 自动获取当前会话群号（若处于群聊中）
            val contact = Session.getContact()
            val currentPeer = if (contact?.chatType == 2) contact.peerUid else ""
            setText(currentPeer)
            // 如果获取到群号则不可编辑，否则可手动输入
            isEnabled = currentPeer.isEmpty()
            if (currentPeer.isNotEmpty()) {
                setTextColor(0xFF4CAF50.toInt()) // 绿色表示自动获取
            }
        }
        tilGroup.addView(etGroup)
        root.addView(tilGroup)

        // 如果自动获取到了群号，显示提示
        if (etGroup.text?.isNotEmpty() == true) {
            Toasts.info(fixContext, "已自动获取当前群号: ${etGroup.text}")
        }

        // 3. 按钮名称输入框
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

        // 4. 预览图 URL 输入框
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

        // 5. 跳转 URL 输入框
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

        // ====== 新增字段：协议扩展参数 ======

        // 6. 业务标识 (4.2.1)
        val tilBizId = TextInputLayout(fixContext).apply {
            hint = "业务标识 (4.2.1)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etBizId = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(BIZ_ID)
        }
        tilBizId.addView(etBizId)
        root.addView(tilBizId)

        // 7. 业务密钥 (4.2.2)
        val tilBizKey = TextInputLayout(fixContext).apply {
            hint = "业务密钥 (4.2.2)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etBizKey = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(BIZ_KEY)
        }
        tilBizKey.addView(etBizKey)
        root.addView(tilBizKey)

        // 8. 操作类型 (4.2.3)
        val tilActionType = TextInputLayout(fixContext).apply {
            hint = "操作类型 (4.2.3)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etActionType = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(ACTION_TYPE.toString())
        }
        tilActionType.addView(etActionType)
        root.addView(tilActionType)

        // 9. 时间戳/序列号 (4.2.8)
        val tilSeq = TextInputLayout(fixContext).apply {
            hint = "序列号 (4.2.8, 可空-自动生成)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etSeq = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "留空自动生成"
        }
        tilSeq.addView(etSeq)
        root.addView(tilSeq)

        // 10. 来源标识 (4.2.13)
        val tilSource = TextInputLayout(fixContext).apply {
            hint = "来源标识 (4.2.13)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etSource = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(SOURCE)
        }
        tilSource.addView(etSource)
        root.addView(tilSource)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("立即发送") { d, _ ->
            val g = etGroup.text?.toString()?.trim().orEmpty()
            val n = etName.text?.toString()?.trim().orEmpty()
            val p = etPreview.text?.toString()?.trim().orEmpty()
            val u = etUrl.text?.toString()?.trim().orEmpty()
            
            // 新增字段取值
            val bizId = etBizId.text?.toString()?.trim().orEmpty()
            val bizKey = etBizKey.text?.toString()?.trim().orEmpty()
            val actionType = etActionType.text?.toString()?.trim().orEmpty()
            val seq = etSeq.text?.toString()?.trim().orEmpty()
            val source = etSource.text?.toString()?.trim().orEmpty()

            if (g.length < 5 || n.isEmpty()) {
                Toasts.error(fixContext, "群号或名称不规范")
                return@setPositiveButton
            }
            
            if (bizId.isEmpty() || bizKey.isEmpty() || actionType.isEmpty() || source.isEmpty()) {
                Toasts.error(fixContext, "请填写完整的协议参数")
                return@setPositiveButton
            }

            Thread {
                doProtoWork(fixContext, g, n, p, u, bizId, bizKey, actionType, seq, source)
            }.start()
            d.dismiss()
        }
        builder.show()
    }

    private fun doProtoWork(
        context: Context,
        sG: String,
        sN: String,
        sP: String,
        sU: String,
        bizId: String,
        bizKey: String,
        actionType: String,
        seq: String,
        source: String
    ) {
        try {
            val groupNum = sG.toLong()
            val traceId = "qn_${System.currentTimeMillis()}"
            
            // 序列号：用户输入优先，否则自动生成
            val seqValue = if (seq.isNotEmpty()) {
                seq.toLong()
            } else {
                System.currentTimeMillis() / 1000
            }

            val json = JSONObject().apply {
                put("1", 38667)
                put("2", 0)
                put("3", 0)

                val f4 = JSONObject().apply {
                    put("1", groupNum)

                    val f4_2 = JSONObject().apply {
                        put("1", bizId)              // 业务标识
                        put("2", bizKey)             // 业务密钥
                        put("3", actionType.toInt()) // 操作类型
                        put("4", sN)                 // 按钮名称
                        put("5", sP)                 // 预览图 URL
                        put("7", sU)                 // 跳转链接
                        put("8", seqValue)           // 序列号
                        put("13", source)            // 来源标识
                    }

                    put("2", f4_2)
                    put("3", 1)
                }

                put("4", f4)
                put("6", "android 9.3.20")
            }

            Logger.d("ShortcutBarHelper", "发送协议: ${json.toString(2)}")
            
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
