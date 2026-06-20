package moe.ono.hooks.ui

import android.content.Intent
import moe.ono.R
import moe.ono.activity.OUOSettingActivity
import moe.ono.hooks._base.ApiHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.util.QSettingsManager
import moe.ono.util.ContextUtils
import moe.ono.util.Logger

@HookItem(path= "设置模块入口")
class QSettingsInjector : ApiHookItem(){
    override fun entry(classLoader: ClassLoader) {
        QSettingsManager.register(title = "HeyMod", icon = R.drawable.ic_heymod, groupTitle = ""){ ctx ->
            val activity = ContextUtils.getCurrentActivity()
            if (activity == null) {
                Logger.e("QSettingsInjector", "无法获取当前 Activity，无法打开设置页")
                return@register
            }
            val intent = Intent(activity, OUOSettingActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        }
    }
}