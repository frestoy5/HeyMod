package moe.ono.hooks.base.api

import android.view.View
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedBridge.hookAllMethods
import moe.ono.hooks._base.ApiHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.FieldUtils
import moe.ono.util.Logger

/**
 * 监听 ARK 消息 View 的点击事件。
 *
 * 其他功能通过 [listeners] 注册回调，命中 ARK 消息点击时会以
 * (点击回调的 MethodHookParam, 对应的 MsgRecord) 依次分发；
 * 回调内可通过 `param.result = null` 阻断原本的点击行为。
 *
 * 移植自 moe.awa 项目（原项目同名类），Hook 策略与本仓库
 * [moe.ono.hooks.item.chat.MiniAppCardDirectJumpApp] 保持一致。
 */
@HookItem(path = "API/监听ARK消息View点击", description = "供各功能注册 ARK 消息点击回调")
class ArkMsgViewOnClickListener : ApiHookItem() {

    companion object {
        val listeners = mutableListOf<(param: XC_MethodHook.MethodHookParam, msgRecord: MsgRecord) -> Unit>()

        private var hooked = false
    }

    override fun entry(loader: ClassLoader) {
        try {
            hookAllMethods(View::class.java, "setOnClickListener", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (hooked || listeners.isEmpty()) return
                    val listener = param.args[0] as? View.OnClickListener ?: return
                    val cls = listener.javaClass
                    if (!cls.name.contains("com.tencent.android.androidbypass.richui.viewdata.")) return

                    try {
                        val onClick = cls.getDeclaredMethod("onClick", View::class.java)
                        XposedBridge.hookMethod(onClick, object : XC_MethodHook() {
                            override fun beforeHookedMethod(clickParam: MethodHookParam) {
                                try {
                                    val msgRecord = extractMsgRecord(clickParam.thisObject) ?: return
                                    listeners.toList().forEach { it(clickParam, msgRecord) }
                                } catch (e: Exception) {
                                    Logger.e(e)
                                }
                            }
                        })
                        hooked = true
                    } catch (e: Throwable) {
                        Logger.e(e)
                    }
                }
            })
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    /** 从 ARK View 的点击回调对象上沿字段链取回 [MsgRecord]。 */
    private fun extractMsgRecord(listenerObj: Any?): MsgRecord? {
        if (listenerObj == null) return null

        val viewData = FieldUtils.create(listenerObj)
            .fieldTypeName("com.tencent.android.androidbypass.richui.viewdata")
            .firstValue<Any>(listenerObj) ?: return null

        val viewDataSuperClazz = viewData.javaClass.superclass ?: return null
        val richUi = FieldUtils.create(viewDataSuperClazz)
            .fieldTypeName("com.tencent.android.androidbypass.richui.")
            .firstValue<Any>(viewData) ?: return null

        val tmpCommon = FieldUtils.create(richUi)
            .fieldTypeName("com.tencent.android.androidbypass.richui.")
            .lastValue<Any>(richUi) ?: return null

        val business = FieldUtils.create(tmpCommon)
            .fieldTypeName("com.tencent.mobileqq.aio.msglist.holder.component.template.business")
            .firstValue<Any>(tmpCommon) ?: return null

        return FieldUtils.create(business)
            .fieldType(MsgRecord::class.java)
            .firstValue<MsgRecord>(business)
    }
}
