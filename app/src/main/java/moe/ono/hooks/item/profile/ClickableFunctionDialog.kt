package moe.ono.hooks.item.profile

import android.content.Context
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import moe.ono.config.ONOConf
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.item.profile.SignatureModifier
import moe.ono.util.Logger
import java.util.ArrayList

@HookItem(
    path = "资料卡/个性签名高级修改",
    description = "自定义个签的各种高级属性，包括真实正文、超长位置、虚拟GPS、特定话题等。单次触发，修改后自动复位。"
)
class SignatureModifier : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        try {
            val zClass = classLoader.loadClass("com.tencent.mobileqq.richstatus.z")
            val methods = zClass.declaredMethods
            val cMethods = methods.filter { it.name == "C" }

            if (cMethods.isEmpty()) {
                Logger.e("SignatureModifier", "未找到 com.tencent.mobileqq.richstatus.z 类的 C 方法")
                return
            }

            for (method in cMethods) {
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        // 检查单次触发标志位，如果未启用则直接跳过
                        if (!ONOConf.getBoolean("global", "sig_mod_pending_apply", false)) {
                            return
                        }

                        val richStatusArg = param.args.firstOrNull() ?: return
                        Logger.d("SignatureModifier", "拦截到个性签名保存/发送，开始应用高级配置...")

                        // 1. 真实个签正文修改
                        if (ONOConf.getBoolean("global", "sig_mod_plain_text_enable", false)) {
                            runCatching {
                                val plainTextField = richStatusArg.javaClass.getDeclaredField("plainText").apply { isAccessible = true }
                                val plainTextList = plainTextField.get(richStatusArg) as? ArrayList<Any>
                                val newText = ONOConf.getString("global", "sig_mod_plain_text_val", "")
                                if (plainTextList != null) {
                                    if (plainTextList.size > 0) {
                                        plainTextList[0] = newText
                                    } else {
                                        plainTextList.add(newText)
                                    }
                                    Logger.d("SignatureModifier", "真实正文设置成功: $newText")
                                }
                            }.onFailure { Logger.e("SignatureModifier", "修改 plainText 失败: ${it.message}") }
                        }

                        // 2. 地理位置文本修改 (借用来放超长文本)
                        if (ONOConf.getBoolean("global", "sig_mod_location_text_enable", false)) {
                            runCatching {
                                val locationTextField = richStatusArg.javaClass.getDeclaredField("locationText").apply { isAccessible = true }
                                val newLoc = ONOConf.getString("global", "sig_mod_location_text_val", "")
                                locationTextField.set(richStatusArg, newLoc)
                                Logger.d("SignatureModifier", "地理位置文本设置成功: $newLoc")
                            }.onFailure { Logger.e("SignatureModifier", "修改 locationText 失败: ${it.message}") }
                        }

                        // 3. 虚拟地理坐标伪造 (GPS)
                        if (ONOConf.getBoolean("global", "sig_mod_gps_enable", false)) {
                            runCatching {
                                val latField = richStatusArg.javaClass.getDeclaredField("latitude").apply { isAccessible = true }
                                val lonField = richStatusArg.javaClass.getDeclaredField("lontitude").apply { isAccessible = true }

                                val latVal = ONOConf.getInt("global", "sig_mod_gps_lat", 39908722)
                                val lonVal = ONOConf.getInt("global", "sig_mod_gps_lon", 116397499)

                                latField.set(richStatusArg, latVal)
                                lonField.set(richStatusArg, lonVal)
                                Logger.d("SignatureModifier", "GPS 虚拟坐标设置成功: Lat $latVal / Lon $lonVal")
                            }.onFailure { Logger.e("SignatureModifier", "修改 GPS 坐标失败: ${it.message}") }
                        }

                        // 4. 话题标签(蓝色徽章)修改
                        if (ONOConf.getBoolean("global", "sig_mod_topic_enable", false)) {
                            runCatching {
                                val pairClass = classLoader.loadClass("com.tencent.util.Pair")
                                val pairConstructor = pairClass.getConstructor(Any::class.java, Any::class.java)

                                val topicId = ONOConf.getInt("global", "sig_mod_topic_id", 11412)
                                val topicName = ONOConf.getString("global", "sig_mod_topic_name", "")
                                val newPair = pairConstructor.newInstance(topicId, topicName)

                                val topicsField = richStatusArg.javaClass.getDeclaredField("topics").apply { isAccessible = true }
                                val topicsList = topicsField.get(richStatusArg) as? ArrayList<Any>
                                if (topicsList != null) {
                                    if (topicsList.size > 0) {
                                        topicsList[0] = newPair
                                    } else {
                                        topicsList.add(newPair)
                                    }
                                    Logger.d("SignatureModifier", "话题标签设置成功: ID $topicId / Name $topicName")
                                }
                            }.onFailure { Logger.e("SignatureModifier", "修改 topics 失败: ${it.message}") }
                        }

                        // 5. 字体与特效背景模板修改
                        if (ONOConf.getBoolean("global", "sig_mod_font_tpl_enable", false)) {
                            runCatching {
                                val fontIdField = richStatusArg.javaClass.getDeclaredField("fontId").apply { isAccessible = true }
                                val tplIdField = richStatusArg.javaClass.getDeclaredField("tplId").apply { isAccessible = true }

                                val fontId = ONOConf.getInt("global", "sig_mod_font_id", 0)
                                val tplId = ONOConf.getInt("global", "sig_mod_tpl_id", 1)

                                fontIdField.set(richStatusArg, fontId)
                                tplIdField.set(richStatusArg, tplId)
                                Logger.d("SignatureModifier", "字体背景设置成功: Font $fontId / Tpl $tplId")
                            }.onFailure { Logger.e("SignatureModifier", "修改字体/模板ID 失败: ${it.message}") }
                        }

                        // 6. 动作前缀修改
                        if (ONOConf.getBoolean("global", "sig_mod_action_enable", false)) {
                            runCatching {
                                val actionIdField = richStatusArg.javaClass.getDeclaredField("actionId").apply { isAccessible = true }
                                val actionTextField = richStatusArg.javaClass.getDeclaredField("actionText").apply { isAccessible = true }

                                val actionId = ONOConf.getInt("global", "sig_mod_action_id", 0)
                                val actionText = ONOConf.getString("global", "sig_mod_action_text", "")

                                actionIdField.set(richStatusArg, actionId)
                                actionTextField.set(richStatusArg, actionText)
                                Logger.d("SignatureModifier", "动作前缀设置成功: ID $actionId / Text $actionText")
                            }.onFailure { Logger.e("SignatureModifier", "修改动作前缀失败: ${it.message}") }
                        }

                        // 消耗单次修改标记，自动复位，防止后续修改受影响
                        ONOConf.setBoolean("global", "sig_mod_pending_apply", false)
                        Logger.d("SignatureModifier", "高级签名修改应用完成，单次修改标记已复位。")
                    }
                })
            }
        } catch (t: Throwable) {
            Logger.e("SignatureModifier", t)
        }
    }

    override fun onClick(context: Context?) {
        if (context != null) {
            moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogSignatureModifier(this, context)
        }
    }

    override fun alwaysRun(): Boolean {
        return true
    }
}