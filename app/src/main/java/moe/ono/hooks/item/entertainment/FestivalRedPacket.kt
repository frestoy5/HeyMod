package moe.ono.hooks.item.entertainment

import android.content.Context
import android.widget.LinearLayout
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONObject
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.dexkit.TargetManager
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.item.chat.BottomShortcutMenu
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Initiator
import moe.ono.util.Logger
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 节日红包。移植自 awa 衍生二改包 `moe.awa.hooks.item.entertainment.FestivalRedPacket`。
 *
 * 在红包发送方法前拦截, 开启后把下一次红包的参数换成节日红包预设
 * (channel / bus_type / type / skin_id / total_amount / total_num / wishing / tail_text)。
 *
 * 发送方法的定位顺序 —— 混淆名逐版本变化, 不能只靠硬编码:
 *   ① DexKit 缓存 `Constants.MethodCacheKey_SendHb`(设置里跑过自动适配后写入)
 *   ② 节日红包发送页回调 `com.tencent.mobileqq.qwallet.hb.send.model.d#Y1(?, java.util.Map)`
 *      的**第 1 参类型**(该类名未混淆, 比逐版本抄混淆名稳)
 *   ③ 候选混淆名 `pe2.g` / `ru1.g`
 */
@HookItem(
    path = "娱乐功能/节日红包",
    description = "把下一次红包参数换成节日红包预设"
)
class FestivalRedPacket : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override val menuName: String = "节日红包"

            override fun isAdd(): Boolean = configIsEnable()

            override fun clickHandle(context: Context) {
                showEditor(context)
            }
        })

        val method = resolveSendMethod(classLoader)
        if (method == null) {
            Logger.e("$TAG: 未找到红包发送方法, 节日红包不可用")
            return
        }

        val name = "${method.declaringClass.name}#${method.name}"
        try {
            method.isAccessible = true
            hookBefore(method) { param ->
                if (!configIsEnable()) {
                    if (gateOffLogged.compareAndSet(false, true)) {
                        Logger.w(TAG, "开关未开启: 命中 [$name] 也不会改写")
                    }
                    return@hookBefore
                }
                val params = param.args.firstOrNull() as? MutableMap<Any?, Any?> ?: return@hookBefore
                if (applyIfArmed(params)) {
                    Logger.i(TAG, "[$name] 已写入节日红包预设: $params")
                } else if (disarmLogged.getAndIncrement() < 3) {
                    Logger.d(TAG, "[$name] 本次不改写(弹窗里未勾「开启」或预设已用掉), keys=${params.keys}")
                }
            }
            Logger.i(TAG, "[+] 已 hook 红包发送方法 $name")
        } catch (e: Throwable) {
            Logger.e("$TAG: hook $name 失败", e)
        }
    }

    /** 依次尝试 DexKit 缓存 → 发送页回调第 1 参 → 候选混淆名 */
    private fun resolveSendMethod(classLoader: ClassLoader): Method? {
        if (ConfigManager.cGetString(TARGET_CACHE_KEY, null) != null) {
            TargetManager.requireMethod(TARGET_CACHE_KEY)?.let {
                Logger.i(TAG, "发送方法取自 DexKit 缓存: ${it.declaringClass.name}#${it.name}")
                return it
            }
        }

        festivalPageY1Methods(classLoader)
            .mapNotNull { it.parameterTypes.getOrNull(0) }
            .firstNotNullOfOrNull { findMapMethod(it) }
            ?.let {
                Logger.i(
                    TAG,
                    "发送方法取自 $FESTIVAL_PAGE_CLASS#$FESTIVAL_PAGE_METHOD 第 1 参: ${it.declaringClass.name}#${it.name}"
                )
                return it
            }

        val sendCore = try {
            Initiator.loadClassEither(*SEND_CORE_CLASSES)
        } catch (e: ClassNotFoundException) {
            Logger.e(
                "$TAG: 未找到红包发送方法: DexKit 缓存为空, $FESTIVAL_PAGE_CLASS 不可用, 候选名 ${SEND_CORE_CLASSES.contentToString()} 也加载不到",
                e
            )
            return null
        }
        return findMapMethod(sendCore)?.also {
            Logger.i(TAG, "发送方法取自候选名: ${it.declaringClass.name}#${it.name}")
        }
    }

    /** 目标类(含父类)上收 java.util.Map 的单参方法, 优先原始脚本的 b */
    private fun findMapMethod(clazz: Class<*>): Method? {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            val maps = current.declaredMethods.filter {
                it.parameterCount == 1 && it.parameterTypes[0] == java.util.Map::class.java
            }
            maps.firstOrNull { it.name == SEND_METHOD }?.let { return it }
            if (maps.isNotEmpty()) return maps.first()
            current = current.superclass
        }
        return null
    }

    /** 发送页的 Y1(?, java.util.Map) 候选方法, 第 1 参即发送核心类 */
    private fun festivalPageY1Methods(classLoader: ClassLoader): List<Method> {
        val page = loadAnywhere(classLoader, FESTIVAL_PAGE_CLASS) ?: run {
            Logger.w(TAG, "未找到 $FESTIVAL_PAGE_CLASS")
            return emptyList()
        }
        return page.declaredMethods.filter {
            it.name == FESTIVAL_PAGE_METHOD &&
                it.parameterCount == 2 &&
                it.parameterTypes[1] == java.util.Map::class.java
        }
    }

    private fun loadAnywhere(classLoader: ClassLoader, className: String): Class<*>? =
        try {
            classLoader.loadClass(className)
        } catch (_: ClassNotFoundException) {
            try {
                Initiator.getPluginClassLoader().loadClass(className)
            } catch (_: ClassNotFoundException) {
                null
            }
        }

    private fun showEditor(context: Context?) {
        if (context == null) return
        val ctx = CommonContextWrapper.createAppCompatContext(context)
        val density = ctx.resources.displayMetrics.density
        val gap = (12 * density).toInt()
        val preset = readPreset()

        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (24 * density).toInt()
            setPadding(pad, (4 * density).toInt(), pad, (12 * density).toInt())
        }

        val switchBox = MaterialCheckBox(ctx).apply {
            text = "开启"
            isChecked = isQuickArmed()
        }
        layout.addView(
            switchBox,
            LinearLayout.LayoutParams(-1, (56 * density).toInt())
        )

        val wishingField = field(layout, "祝福语", preset.wishing, false, gap)
        val tailField = field(layout, "尾部标签文案（tail_text）", preset.tailText, false, gap)
        val channelField = field(layout, "红包标签渠道（channel）", preset.channel, true, gap)
        val busTypeField = field(layout, "业务类型（bus_type）", preset.busType, true, gap)
        val typeField = field(layout, "红包类型（type）", preset.type, true, gap)
        val skinField = field(layout, "皮肤 ID", preset.skinId, true, gap)
        val amountField = field(layout, "总金额（分）", preset.totalAmount, true, gap)
        val numField = field(layout, "红包份数", preset.totalNum, true, gap)

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle("节日红包")
            .setView(layout)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", null)
            .show()
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            try {
                savePreset(
                    validatePreset(
                        wishingField.text.toString(),
                        tailField.text.toString(),
                        channelField.text.toString(),
                        busTypeField.text.toString(),
                        typeField.text.toString(),
                        skinField.text.toString(),
                        amountField.text.toString(),
                        numField.text.toString(),
                    )
                )
                setQuickArmed(switchBox.isChecked)
                Logger.i(TAG, "预设已保存, 开启=${switchBox.isChecked}")
                Toasts.info(
                    ctx,
                    if (switchBox.isChecked) "参数已保存，下一次红包将使用节日红包"
                    else "参数已保存，节日红包未开启"
                )
                dialog.dismiss()
            } catch (t: IllegalArgumentException) {
                Toasts.error(ctx, t.message ?: "参数不合法")
            }
        }
    }

    private fun field(
        layout: LinearLayout,
        hint: String,
        value: String,
        numeric: Boolean,
        gap: Int,
    ): TextInputEditText {
        val ctx = layout.context
        val wrapper = TextInputLayout(ctx).apply {
            this.hint = hint
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = gap }
        }
        val input = TextInputEditText(ctx).apply {
            setSingleLine(true)
            inputType = if (numeric) android.text.InputType.TYPE_CLASS_NUMBER
            else android.text.InputType.TYPE_CLASS_TEXT
            setText(value)
        }
        wrapper.addView(input)
        layout.addView(wrapper)
        return input
    }

    companion object {
        private const val TAG = "FestivalRedPacket"

        const val TARGET_CACHE_KEY = Constants.MethodCacheKey_SendHb

        /** 节日红包发送页回调（非混淆名）, 第 1 参类型即发送核心 */
        private const val FESTIVAL_PAGE_CLASS = "com.tencent.mobileqq.qwallet.hb.send.model.d"
        private const val FESTIVAL_PAGE_METHOD = "Y1"

        /** 发送核心混淆名候选: 原始 Frida 脚本用 pe2.g, 仓库「自定义专属红包 Uin」用 ru1.g */
        private val SEND_CORE_CLASSES = arrayOf("pe2.g", "ru1.g")
        private const val SEND_METHOD = "b"

        /** 门禁日志去重, 避免刷屏 */
        private val gateOffLogged = AtomicBoolean(false)
        private val disarmLogged = AtomicInteger(0)

        private const val WISHING_KEY = Constants.PrekCfgXXX + "festival_wishing"
        private const val TAIL_TEXT_KEY = Constants.PrekCfgXXX + "festival_tail_text"
        private const val CHANNEL_KEY = Constants.PrekCfgXXX + "festival_channel"
        private const val BUS_TYPE_KEY = Constants.PrekCfgXXX + "festival_bus_type"
        private const val TYPE_KEY = Constants.PrekCfgXXX + "festival_type"
        private const val SKIN_ID_KEY = Constants.PrekCfgXXX + "festival_skin_id"
        private const val TOTAL_AMOUNT_KEY = Constants.PrekCfgXXX + "festival_total_amount"
        private const val TOTAL_NUM_KEY = Constants.PrekCfgXXX + "festival_total_num"

        private const val DEFAULT_WISHING = "节日快乐"
        private const val DEFAULT_CHANNEL = "1000005"
        private const val DEFAULT_SKIN_ID = "0"
        private const val DEFAULT_TAIL_TEXT = ""
        private const val DEFAULT_TOTAL_AMOUNT = "1"
        private const val DEFAULT_TOTAL_NUM = "1"
        private const val DEFAULT_TYPE = "1"

        @Volatile
        private var quickArmed = false

        @Synchronized
        fun isQuickArmed(): Boolean = quickArmed

        @Synchronized
        fun setQuickArmed(armed: Boolean) {
            quickArmed = armed
        }

        /** 红包发包前调用：一次性把预设写进参数 Map */
        @Synchronized
        fun applyIfArmed(params: MutableMap<Any?, Any?>?): Boolean {
            if (!quickArmed || params == null) return false
            quickArmed = false
            applyFestival(params, readPreset())
            return true
        }

        private fun applyFestival(params: MutableMap<Any?, Any?>, preset: Preset) {
            params["channel"] = preset.channel
            params["bus_type"] = preset.busType
            params["type"] = preset.type
            params["skin_id"] = preset.skinId
            params["skin_type"] = DEFAULT_SKIN_ID
            params["resource_type"] = DEFAULT_SKIN_ID
            params["outer_skin_id"] = ""
            if (preset.tailText.isEmpty()) {
                params.remove("client_extend")
            } else {
                params["client_extend"] = buildClientExtend(preset.tailText)
            }
            params["total_amount"] = preset.totalAmount
            params["total_num"] = preset.totalNum
            params["wishing"] = preset.wishing
        }

        private fun readPreset(): Preset = Preset(
            safeStored(WISHING_KEY, DEFAULT_WISHING, decimal = false, allowZero = false),
            safeStored(TAIL_TEXT_KEY, DEFAULT_TAIL_TEXT, decimal = false, allowZero = false),
            safeStored(CHANNEL_KEY, DEFAULT_CHANNEL, decimal = true, allowZero = false),
            safeStored(BUS_TYPE_KEY, "1", decimal = true, allowZero = false),
            safeStored(TYPE_KEY, DEFAULT_TYPE, decimal = true, allowZero = false),
            safeStored(SKIN_ID_KEY, DEFAULT_SKIN_ID, decimal = true, allowZero = true),
            safeStored(TOTAL_AMOUNT_KEY, DEFAULT_TOTAL_AMOUNT, decimal = true, allowZero = true),
            safeStored(TOTAL_NUM_KEY, DEFAULT_TOTAL_NUM, decimal = true, allowZero = false),
        )

        private fun validatePreset(
            wishing: String,
            tailText: String,
            channel: String,
            busType: String,
            type: String,
            skinId: String,
            totalAmount: String,
            totalNum: String,
        ): Preset {
            val trimmed = wishing.trim()
            if (trimmed.isEmpty()) throw IllegalArgumentException("祝福语不能为空")
            return Preset(
                trimmed,
                tailText.trim(),
                decimal(channel, "红包标签渠道（channel）", false),
                decimal(busType, "业务类型（bus_type）", false),
                decimal(type, "红包类型（type）", false),
                decimal(skinId, "皮肤 ID", true),
                decimal(totalAmount, "总金额", true),
                decimal(totalNum, "红包份数", false),
            )
        }

        private fun savePreset(preset: Preset) {
            ConfigManager.dPutString(WISHING_KEY, preset.wishing)
            ConfigManager.dPutString(TAIL_TEXT_KEY, preset.tailText)
            ConfigManager.dPutString(CHANNEL_KEY, preset.channel)
            ConfigManager.dPutString(BUS_TYPE_KEY, preset.busType)
            ConfigManager.dPutString(TYPE_KEY, preset.type)
            ConfigManager.dPutString(SKIN_ID_KEY, preset.skinId)
            ConfigManager.dPutString(TOTAL_AMOUNT_KEY, preset.totalAmount)
            ConfigManager.dPutString(TOTAL_NUM_KEY, preset.totalNum)
        }

        private fun safeStored(key: String, fallback: String, decimal: Boolean, allowZero: Boolean): String {
            val value = ConfigManager.dGetString(key, fallback).trim()
            if (!decimal) return value.ifEmpty { fallback }
            return try {
                decimal(value, "参数", allowZero)
            } catch (_: IllegalArgumentException) {
                fallback
            }
        }

        private fun decimal(value: String, label: String, allowZero: Boolean): String {
            val trimmed = value.trim()
            val pattern = if (allowZero) Regex("[0-9]+") else Regex("[1-9][0-9]*")
            if (!pattern.matches(trimmed)) {
                throw IllegalArgumentException(label + if (allowZero) "需填写非负整数" else "需填写正整数")
            }
            return trimmed
        }

        private fun buildClientExtend(tailText: String): String =
            JSONObject().put("skin_type", "1").put("tail_text", tailText).toString()

        private data class Preset(
            val wishing: String,
            val tailText: String,
            val channel: String,
            val busType: String,
            val type: String,
            val skinId: String,
            val totalAmount: String,
            val totalNum: String,
        )
    }
}
