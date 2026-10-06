package moe.ono.hooks.item.entertainment

import android.content.Context
import android.content.DialogInterface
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
import moe.ono.hooks.item.chat.BottomShortcutMenu
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Initiator
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 节日红包发送, 移植自 qq_hook_festival.js
 *
 * 发送红包时改写参数 Map, 把普通红包转成节日红包, 节日红包不依赖皮肤:
 *   channel       = "1000005"
 *   bus_type      = "1"       节日红包也是 1, 不能删
 *   type          = "1"
 *   skin_id       = "0"       必须置 0, 否则服务端报“版本过低”
 *   skin_type     = "0"
 *   resource_type = "0"
 *   outer_skin_id = ""
 */
@HookItem(
    path = "娱乐功能/节日红包发送",
    description = "发送红包时转成节日红包\n" +
        "* 普通红包入口同样会被转换\n" +
        "* 长按红包按钮在快捷菜单中打开配置\n" +
        "* 依赖 聊天与消息/快捷菜单\n" +
        "* 移植自 qq_hook_festival.js"
)
class FestivalRedPacketSend : BaseClickableFunctionHookItem() {

    companion object {
        private const val TAG = "FestivalRedPacketSend"

        /** 红包发送核心 xxx.b(java.util.Map), 原始脚本的 pe2.g, 混淆名随版本变化 */
        private val SEND_CORE_CLASSES = arrayOf("pe2.g", "ru1.g")

        /** 节日红包发送页回调 xxx.Y1(yyy, java.util.Map), 原始脚本的 qwallet.hb.send.model.d */
        private const val FESTIVAL_PAGE_CLASS = "com.tencent.mobileqq.qwallet.hb.send.model.d"
        private const val FESTIVAL_PAGE_METHOD = "Y1"

        private const val FESTIVAL_CHANNEL = "1000005"

        private const val CFG_PREFIX = "festival_red_packet_"
        private const val DEFAULT_AMOUNT = "1"           // 金额 (分), 200 = 2 元
        private const val DEFAULT_TOTAL_NUM = "1"        // 份数
        private const val DEFAULT_WISHING = "节日快乐"     // 祝福语/成语

        private const val KEY_AMOUNT = "total_amount"
        private const val KEY_TOTAL_NUM = "total_num"
        private const val KEY_WISHING = "wishing"

        /** 发送核心里收 Map 的方法名（原始脚本的 b），命不中时退化为该类找到的第一个 Map 方法 */
        private const val SEND_CORE_METHOD = "b"

        /** 门禁日志去重: 开关关着只提示一次, Map 门禁只打印前几次, 避免刷屏 */
        private val gateOffLogged = AtomicBoolean(false)
        private val mapSkipLogged = AtomicInteger(0)

        private fun cfgKey(key: String) = Constants.PrekCfgXXX + CFG_PREFIX + key

        /** 是否保存过参数, 用于弹窗首次默认勾选开关 */
        private fun hasSavedConfig(): Boolean =
            ConfigManager.getDefaultConfig().containsKey(cfgKey(KEY_AMOUNT))

        private fun amount() = ConfigManager.dGetString(cfgKey(KEY_AMOUNT), DEFAULT_AMOUNT)

        private fun totalNum() = ConfigManager.dGetString(cfgKey(KEY_TOTAL_NUM), DEFAULT_TOTAL_NUM)

        private fun wishing() = ConfigManager.dGetString(cfgKey(KEY_WISHING), DEFAULT_WISHING)
    }

    override fun entry(classLoader: ClassLoader) {
        // alwaysRun 会让 entry 在所有进程都跑, 红包发送只发生在主进程
        if (!SyncUtils.isMainProcess()) return

        // 挂到快捷菜单上 (长按聊天界面下方红包按钮调出)
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean = true

            override val menuName: String
                get() = "节日红包"

            override fun clickHandle(context: Context) {
                showConfigDialog(context)
            }
        })

        hookFestivalPage(hookSendCore())
    }

    override fun alwaysRun(): Boolean = true

    override fun onClick(context: Context?) {
        context?.let { showConfigDialog(it) }
    }

    /**
     * 原始脚本 Hook 1: 发送核心, 普通红包入口也从这里走, 拦截后转节日红包
     */
    private fun hookSendCore(): Class<*>? {
        val sendCore = resolveSendCore() ?: return null
        val method = findMapMethod(sendCore)
        if (method == null) {
            Logger.e("$TAG: ${sendCore.name} 上没有 (java.util.Map) 方法, 节日红包发送不可用")
            return sendCore
        }

        val name = "${sendCore.name}#${method.name}"
        try {
            method.isAccessible = true
            hookBefore(method) { param ->
                if (!configIsEnable()) {
                    if (gateOffLogged.compareAndSet(false, true)) {
                        Logger.w(TAG, "开关未开启: 命中红包发送 [$name] 也不会改写, 请在弹窗里勾选后保存")
                    }
                    return@hookBefore
                }
                val map = asRedPacketMap(param.args.getOrNull(0)) ?: return@hookBefore
                if (!isRedPacketMap(map)) {
                    if (mapSkipLogged.getAndIncrement() < 3) {
                        Logger.d(TAG, "[$name] 跳过非红包 Map, keys=${map.keys}")
                    }
                    return@hookBefore
                }
                Logger.d(TAG, "[$name] 原始: $map")
                applyFestival(map)
                Logger.d(TAG, "[$name] 修改后: $map")
            }
            Logger.i(TAG, "[+] 已 hook 红包发送核心 $name")
        } catch (e: Throwable) {
            Logger.e("$TAG: hook $name 失败", e)
        }

        return sendCore
    }

    /**
     * 发送核心类: 优先用节日红包发送页回调 d.Y1(?, java.util.Map) 的**第 1 参类型**反推
     * (com.tencent.mobileqq.qwallet.hb.send.model.d 没混淆, 比 pe2.g/ru1.g 稳定得多),
     * 拿不到才退回候选名 —— 混淆名逐版本变化, 只靠硬编码会静默挂空
     */
    private fun resolveSendCore(): Class<*>? {
        festivalPageY1Methods.mapNotNull { it.parameterTypes.getOrNull(0) }.firstOrNull()?.let {
            Logger.i(TAG, "发送核心 = ${it.name} (取自 $FESTIVAL_PAGE_CLASS#$FESTIVAL_PAGE_METHOD 第 1 参)")
            return it
        }

        val loaded = try {
            Initiator.loadClassEither(*SEND_CORE_CLASSES)
        } catch (e: ClassNotFoundException) {
            Logger.e(
                "$TAG: 未找到红包发送核心: $FESTIVAL_PAGE_CLASS 不可用, 候选名 ${SEND_CORE_CLASSES.contentToString()} 也加载不到",
                e
            )
            return null
        }
        Logger.i(TAG, "发送核心 = ${loaded.name} (取自候选名 ${SEND_CORE_CLASSES.contentToString()})")
        return loaded
    }

    /** 目标类(含父类)上收 java.util.Map 的方法, 优先原始脚本的 b */
    private fun findMapMethod(clazz: Class<*>): Method? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val maps = current.declaredMethods.filter {
                it.parameterCount == 1 && it.parameterTypes[0] == java.util.Map::class.java
            }
            maps.firstOrNull { it.name == SEND_CORE_METHOD }?.let { return it }
            if (maps.isNotEmpty()) return maps.first()
            current = current.superclass
        }
        return null
    }

    /** 节日红包发送页的 Y1(?, java.util.Map) 候选方法, 第 1 参即发送核心类 (懒加载一次) */
    private val festivalPageY1Methods: List<Method> by lazy { resolveFestivalPageY1Methods() }

    private fun resolveFestivalPageY1Methods(): List<Method> {
        val festivalPage = loadAnywhere(FESTIVAL_PAGE_CLASS) ?: run {
            Logger.w(TAG, "未找到节日红包发送页 $FESTIVAL_PAGE_CLASS")
            return emptyList()
        }

        val candidates = festivalPage.declaredMethods.filter {
            it.name == FESTIVAL_PAGE_METHOD &&
                it.parameterCount == 2 &&
                it.parameterTypes[1] == java.util.Map::class.java
        }
        if (candidates.isEmpty()) {
            Logger.w(TAG, "$FESTIVAL_PAGE_CLASS 中未找到 $FESTIVAL_PAGE_METHOD(?, java.util.Map)")
        }
        return candidates
    }

    /**
     * 原始脚本 Hook 2: 节日红包发送页回调, 从节日红包页发时也覆盖一次
     */
    private fun hookFestivalPage(sendCore: Class<*>?) {
        val candidates = festivalPageY1Methods
        if (candidates.isEmpty()) return

        // 优先原始脚本的 Y1(发送核心, Map), 混淆名对不上时退回任意 Y1(?, Map)
        candidates.filter { it.parameterTypes[0] == sendCore }.ifEmpty { candidates }.forEach { method ->
            val name = "${method.declaringClass.name}#${method.name}"
            try {
                method.isAccessible = true
                hookBefore(method) { param ->
                    if (!configIsEnable()) return@hookBefore
                    val map = asRedPacketMap(param.args.getOrNull(1)) ?: return@hookBefore
                    if (!isRedPacketMap(map)) return@hookBefore
                    Logger.d(TAG, "[$name] 原始: $map")
                    applyOverride(map)
                    Logger.d(TAG, "[$name] 修改后: $map")
                }
                Logger.i(TAG, "[+] 已 hook 节日红包发送页 $name")
            } catch (e: Throwable) {
                Logger.e("$TAG: hook $name 失败", e)
            }
        }
    }

    private fun applyFestival(map: MutableMap<String, String>) {
        map["channel"] = FESTIVAL_CHANNEL
        map["bus_type"] = "1"
        map["type"] = "1"
        map["skin_id"] = "0"
        map["skin_type"] = "0"
        map["resource_type"] = "0"
        map["outer_skin_id"] = ""
        map.remove("client_extend")     // 删掉普通红包的 {"skin_type":"0"}

        applyOverride(map)
    }

    private fun applyOverride(map: MutableMap<String, String>) {
        map[KEY_AMOUNT] = amount()
        map[KEY_TOTAL_NUM] = totalNum()
        map[KEY_WISHING] = wishing()
    }

    /**
     * 只改红包发送参数, 专属红包 (grab_uin_list) 留给 娱乐功能/自定义专属红包 Uin
     */
    private fun isRedPacketMap(map: MutableMap<String, String>): Boolean =
        !map.containsKey("grab_uin_list") &&
            (map.containsKey(KEY_AMOUNT) || map.containsKey(KEY_TOTAL_NUM) || map.containsKey("bus_type"))

    @Suppress("UNCHECKED_CAST")
    private fun asRedPacketMap(arg: Any?): MutableMap<String, String>? =
        arg as? MutableMap<String, String>

    private fun loadAnywhere(className: String): Class<*>? =
        Initiator.load(className)
            ?: try {
                Initiator.getPluginClassLoader().loadClass(className)
            } catch (_: ClassNotFoundException) {
                null
            }

    private fun showConfigDialog(context: Context) {
        val fixContext = CommonContextWrapper.createAppCompatContext(context)
        val builder = MaterialAlertDialogBuilder(fixContext)
        builder.setTitle("节日红包发送")

        val density = fixContext.resources.displayMetrics.density
        val root = LinearLayout(fixContext).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (16 * density).toInt()
            setPadding(pad, pad, pad, pad)
        }

        val cbEnable = MaterialCheckBox(fixContext).apply {
            text = "发送红包时转为节日红包"
            // 首次使用默认勾选: 打开这个弹窗就是为了用它, 否则「填完直接保存」会把开关写成关闭
            isChecked = configIsEnable() || !hasSavedConfig()
        }
        root.addView(cbEnable)

        val etAmount = createInput(root, fixContext, "金额 (分)", amount(), InputType.TYPE_CLASS_NUMBER)
        val etTotalNum = createInput(root, fixContext, "份数", totalNum(), InputType.TYPE_CLASS_NUMBER)
        val etWishing = createInput(root, fixContext, "祝福语/成语", wishing(), InputType.TYPE_CLASS_TEXT)

        val dialog = builder.setView(root)
            .setNegativeButton("取消") { dialogInterface, _ -> dialogInterface.dismiss() }
            .setPositiveButton("保存", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val amountValue = etAmount.text?.toString()?.trim().orEmpty().ifEmpty { DEFAULT_AMOUNT }
                val totalNumValue = etTotalNum.text?.toString()?.trim().orEmpty().ifEmpty { DEFAULT_TOTAL_NUM }
                val wishingValue = etWishing.text?.toString()?.trim().orEmpty().ifEmpty { DEFAULT_WISHING }

                if (amountValue.toIntOrNull()?.let { it > 0 } != true || totalNumValue.toIntOrNull()?.let { it > 0 } != true) {
                    Toasts.error(fixContext, "金额与份数必须是正整数")
                    return@setOnClickListener
                }

                ConfigManager.dPutString(cfgKey(KEY_AMOUNT), amountValue)
                ConfigManager.dPutString(cfgKey(KEY_TOTAL_NUM), totalNumValue)
                ConfigManager.dPutString(cfgKey(KEY_WISHING), wishingValue)

                getItem(FestivalRedPacketSend::class.java).let {
                    it.isEnabled = cbEnable.isChecked
                    it.configSetEnable(cbEnable.isChecked)
                }

                Logger.i(
                    TAG,
                    "配置已保存: 开关=${cbEnable.isChecked}, 金额=$amountValue 分, 份数=$totalNumValue, 祝福语=$wishingValue"
                )
                Toasts.success(
                    fixContext,
                    if (cbEnable.isChecked) "节日红包已开启" else "已关闭: 发红包不会转换"
                )
                dialog.dismiss()
            }
        }

        dialog.show()
    }

    private fun createInput(
        parent: LinearLayout,
        context: Context,
        hint: String,
        value: String,
        inputType: Int
    ): TextInputEditText {
        val margin = (12 * context.resources.displayMetrics.density).toInt()
        val editText = TextInputEditText(context).apply {
            this.inputType = inputType
            setText(value)
        }
        val inputLayout = TextInputLayout(context).apply {
            this.hint = hint
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = margin }
            addView(editText)
        }
        parent.addView(inputLayout)
        return editText
    }
}
