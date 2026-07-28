package moe.ono.hooks.item.entertainment

import com.github.kyuubiran.ezxhelper.utils.findAllMethods
import com.github.kyuubiran.ezxhelper.utils.hookBefore
import com.github.kyuubiran.ezxhelper.utils.invokeMethodAs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.ClassUtils
import moe.ono.reflex.FieldUtils

@HookItem(path = "娱乐功能/去除禁言前端遮罩", description = "去除禁言前端遮罩(假禁言)")
class BypassGroupShut : BaseSwitchFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        val inputGagVBDelegateClass = ClassUtils.findClass("com.tencent.mobileqq.aio.input.gag.InputGagVBDelegate")
        inputGagVBDelegateClass?.findAllMethods { name == "handleUIState" }?.forEach { method ->
            method.hookBefore { param ->
                if (!configIsEnable()) return@hookBefore

                val uiState = param.args.getOrNull(0) ?: return@hookBefore

                if (uiState.javaClass.name == "com.tencent.mobileqq.aio.input.gag.InputGagUIState\$ChangeInputGagModeUIState") {
                    val isGag = uiState.invokeMethodAs<Boolean>("c")
                    if (isGag == true) {
                        FieldUtils.create(uiState).fieldName("d").setFirst(uiState, false)
                        FieldUtils.create(uiState).fieldName("e").setFirst(uiState, "")
                    }
                }
            }
        }

        val gagSheetClass = XposedHelpers.findClassIfExists("com.tencent.mobileqq.aio.input.gag.sheet.b", classLoader)
        val mviUIStateClass = XposedHelpers.findClassIfExists("com.tencent.mvi.base.mvi.MviUIState", classLoader)

        if (gagSheetClass != null && mviUIStateClass != null) {
            XposedHelpers.findAndHookMethod(
                gagSheetClass,
                "handleUIState",
                mviUIStateClass,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!configIsEnable()) return

                        val uiState = param.args.getOrNull(0) ?: return
                        if (uiState.javaClass.name == "com.tencent.mobileqq.aio.input.gag.sheet.AIOGagBottomSheetUIState\$SetGapMode") {
                            val mode = XposedHelpers.callMethod(uiState, "c") as? Int
                            if (mode == 0) {
                                param.result = null
                            }
                        }
                    }
                }
            )
        }
    }
}
