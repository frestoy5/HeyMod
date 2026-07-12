package moe.ono.hooks.item.qfun

import android.os.Environment
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.FieldUtils
import moe.ono.util.HostInfo
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/文件/下载重定向", description = "重定向下载路径到Download/QQ(TIM)")
class DownloadRedirect : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            val appName = if (HostInfo.isTim()) "TIM" else "QQ"
            val redirectPath = "${Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)}/${appName}/"
            val cls = Initiator.load("com.tencent.mobileqq.app.AppConstants") ?: return
            FieldUtils.create(cls).fieldName("SDCARD_FILE_SAVE_PATH").setFirst(null, redirectPath)
        } catch (e: Exception) {
            Logger.e("DownloadRedirect", e)
        }
    }
}