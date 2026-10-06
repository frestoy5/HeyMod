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
import moe.ono.loader.hookapi.HookUtil
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Logger

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "娱乐功能/节日红包修改",
    description = "拦截红包发送逻辑并转为节日红包\n* 点击打开设置弹窗，配置金额、份数与祝福语\n* 可在快捷栏菜单中随时调出设置"
)
class FestivalRedPacketHook : BaseClickableFunctionHookItem() {

    companion object {
        // 配置 Key 常量
        private const val KEY_AMOUNT = "festival_hb_amount"
        private const val KEY_NUM = "festival_hb_num"
        private const val KEY_WISHING = "festival_hb_wishing"

        // 默认值
        private const val DEFAULT_AMOUNT = "1"     // 金额 (分)
        private const val DEFAULT_NUM = "1"        // 份数
        private const val DEFAULT_WISHING = "节日快乐" // 祝福语
    }

    override fun entry(classLoader: ClassLoader) {
        // 注册到快捷栏菜单中
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(FestivalRedPacketHook::class.java).isEnabled
            }

            override val menuName: String
                get() = "节日红包设置"

            override fun clickHandle(context: Context) {
                showConfigDialog(context)
            }
        })

        // 加载 Hook 逻辑
        hookSendCore(classLoader)
        hookFestivalCallback(classLoader)
    }

    override fun onClick(context: Context?) {
        context?.let { showConfigDialog(it) }
    }

    override fun alwaysRun(): Boolean {
        // 确保启动时注册快捷菜单监听
        return true
    }

    /**
     * 显示快捷栏配置弹窗
     */
    private fun showConfigDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val config = ConfigManager.getDefaultConfig()

        val currentAmount = config.getString(KEY_AMOUNT, DEFAULT_AMOUNT) ?: DEFAULT_AMOUNT
        val currentNum = config.getString(KEY_NUM, DEFAULT_NUM) ?: DEFAULT_NUM
        val currentWishing = config.getString(KEY_WISHING, DEFAULT_WISHING) ?: DEFAULT_WISHING

        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("节日红包参数设置")

        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        // 1. 启用开关 CheckBox
        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "启用节日红包转改"
            isChecked = getItem(FestivalRedPacketHook::class.java).isEnabled
            setOnCheckedChangeListener { _, isChecked ->
                getItem(FestivalRedPacketHook::class.java).isEnabled = isChecked
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(Constants.PrekClickableXXX + getItem(FestivalRedPacketHook::class.java).path, isChecked)
                    .apply()
                Toasts.info(fixContext, if (isChecked) "节日红包修改已启用" else "节日红包修改已禁用")
            }
        }
        root.addView(cbEnable)

        val inputMarginTop = (12 * fixContext.resources.displayMetrics.density).toInt()

        // 2. 金额输入框 (单位：分)
        val tilAmount = TextInputLayout(fixContext).apply {
            hint = "红包金额 (单位：分，如 100 代表 1 元)"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etAmount = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(currentAmount)
        }
        tilAmount.addView(etAmount)
        root.addView(tilAmount)

        // 3. 份数输入框
        val tilNum = TextInputLayout(fixContext).apply {
            hint = "红包个数/份数"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etNum = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(currentNum)
        }
        tilNum.addView(etNum)
        root.addView(tilNum)

        // 4. 祝福语/成语输入框
        val tilWishing = TextInputLayout(fixContext).apply {
            hint = "祝福语 / 成语"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = inputMarginTop
            }
        }
        val etWishing = TextInputEditText(fixContext).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            setText(currentWishing)
        }
        tilWishing.addView(etWishing)
        root.addView(tilWishing)

        builder.setView(root)
        builder.setNegativeButton("取消") { d, _ -> d.cancel() }
        builder.setPositiveButton("保存设置") { d, _ ->
            val amount = etAmount.text?.toString()?.trim().orEmpty().ifEmpty { DEFAULT_AMOUNT }
            val num = etNum.text?.toString()?.trim().orEmpty().ifEmpty { DEFAULT_NUM }
            val wishing = etWishing.text?.toString()?.trim().orEmpty().ifEmpty { DEFAULT_WISHING }

            config.edit()
                .putString(KEY_AMOUNT, amount)
                .putString(KEY_NUM, num)
                .putString(KEY_WISHING, wishing)
                .apply()

            Toasts.success(fixContext, "节日红包参数已保存！")
            d.dismiss()
        }
        builder.show()
    }

    /**
     * Hook 1：发送核心（普通红包入口也从这里走，拦截后转节日红包）
     */
    private fun hookSendCore(classLoader: ClassLoader) {
        try {
            val pe2gClass = HookUtil.findClass("pe2.g", classLoader)
            HookUtil.hookMethodBefore(
                pe2gClass,
                "b",
                Map::class.java
            ) { param ->
                if (!getItem(FestivalRedPacketHook::class.java).isEnabled) return@hookMethodBefore

                @Suppress("UNCHECKED_CAST")
                val map = param.args[0] as? MutableMap<Any?, Any?> ?: return@hookMethodBefore
                Logger.d("FestivalRedPacketHook", "[pe2.g.b] ===== 原始 ===== $map")

                applyFestival(map)
                Logger.d("FestivalRedPacketHook", "[pe2.g.b] ===== 修改后 ===== $map")
            }
            Logger.i("FestivalRedPacketHook", "[+] hook pe2.g.b 成功")
        } catch (e: Throwable) {
            Logger.e("FestivalRedPacketHook", "[!] hook pe2.g.b 失败", e)
        }
    }

    /**
     * Hook 2：节日红包发送页回调
     */
    private fun hookFestivalCallback(classLoader: ClassLoader) {
        try {
            val pe2gClass = HookUtil.findClass("pe2.g", classLoader)
            val hbModelDClass = HookUtil.findClass("com.tencent.mobileqq.qwallet.hb.send.model.d", classLoader)

            HookUtil.hookMethodBefore(
                hbModelDClass,
                "Y1",
                pe2gClass,
                Map::class.java
            ) { param ->
                if (!getItem(FestivalRedPacketHook::class.java).isEnabled) return@hookMethodBefore

                @Suppress("UNCHECKED_CAST")
                val map = param.args[1] as? MutableMap<Any?, Any?> ?: return@hookMethodBefore
                Logger.d("FestivalRedPacketHook", "[d.Y1] ===== 原始 ===== $map")

                applyOverrideOnly(map)
                Logger.d("FestivalRedPacketHook", "[d.Y1] ===== 修改后 ===== $map")
            }
            Logger.i("FestivalRedPacketHook", "[+] hook d.Y1 成功")
        } catch (e: Throwable) {
            Logger.e("FestivalRedPacketHook", "[!] hook d.Y1 失败", e)
        }
    }

    private fun applyFestival(map: MutableMap<Any?, Any?>) {
        map["channel"] = "1000005"
        map["bus_type"] = "1"
        map["type"] = "1"
        map["skin_id"] = "0"
        map["skin_type"] = "0"
        map["resource_type"] = "0"
        map["outer_skin_id"] = ""
        map.remove("client_extend")

        applyOverrideOnly(map)
    }

    private fun applyOverrideOnly(map: MutableMap<Any?, Any?>) {
        val config = ConfigManager.getDefaultConfig()
        map["total_amount"] = config.getString(KEY_AMOUNT, DEFAULT_AMOUNT) ?: DEFAULT_AMOUNT
        map["total_num"] = config.getString(KEY_NUM, DEFAULT_NUM) ?: DEFAULT_NUM
        map["wishing"] = config.getString(KEY_WISHING, DEFAULT_WISHING) ?: DEFAULT_WISHING
    }
}
