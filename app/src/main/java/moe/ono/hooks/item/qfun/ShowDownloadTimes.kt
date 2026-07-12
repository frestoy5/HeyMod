package moe.ono.hooks.item.qfun

import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import androidx.core.view.descendants
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/文件/显示文件下载次数", description = "群文件显示具体下载次数")
class ShowDownloadTimes : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        try {
            // Adapted minimal hook to adapter to show on UI layer.
            val adapterClass = Initiator.load("com.tencent.mobileqq.troop.data.TroopFileShowAdapter") ?: return
            val m = MethodUtils.create(adapterClass).methodName("getView").first()
            
            hookAfter(m) { param ->
                if (param.args[1] != null) return@hookAfter
                val adapter = param.thisObject as BaseAdapter
                val fileInfo = adapter.getItem(param.args[0] as Int)

                val view = param.result as ViewGroup
                val descText = view.descendants
                    .filterIsInstance<TextView>()
                    .firstOrNull { it.tag == fileInfo }
                
                descText?.let {
                    val originalText = it.text.toString()
                    if (!originalText.endsWith("次")) {
                        // Very rough fallback extraction since full Protobuf SyncExtraInfo is complex without strict models.
                        val tagStr = it.tag.toString()
                        val regex = Regex("uint32_download_times=(\\d+)")
                        val match = regex.find(tagStr)
                        if (match != null && match.groupValues[1] != "0") {
                            it.text = "$originalText · ${match.groupValues[1]} 次"
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e("ShowDownloadTimes", e)
        }
    }
}