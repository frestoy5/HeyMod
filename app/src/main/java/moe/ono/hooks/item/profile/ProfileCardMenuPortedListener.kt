package moe.ono.hooks.item.profile

import android.content.Context
import android.view.View
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lxj.xpopup.interfaces.OnSelectListener
import io.noties.markwon.Markwon
import moe.ono.BuildConfig
import moe.ono.util.HostInfo
import moe.ono.hooks.base.util.Toasts
import moe.ono.service.QQInterfaces.Companion.receive
import moe.ono.service.QQInterfaces.Companion.sendOidbSvcTrpcTcp
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import moe.ono.util.Utils
import OidbSvcTrpcTcp0Xfe12

/**
 * [ProfileCardMenuPorted] 长按菜单的点击处理。
 *
 * 原 moe.awa 项目中该类是 ProfileCardMenu 的内部类，JADX 反编译时丢失了类体，
 * 这里依据同源实现补齐，并保留源文件额外的「查询模块信息」入口。
 */
class ProfileCardMenuPortedListener(
    private val view: View,
    private val context: Context,
) : OnSelectListener {

    override fun onSelect(position: Int, t: String) {
        when (position) {
            0 -> jump("https://club.vip.qq.com/card/friend?qq=${ProfileCardMenuPorted.QQ}")
            1 -> fetchDetailInfo()
            2 -> jump("https://ti.qq.com/friends/recall?uin=${ProfileCardMenuPorted.QQ}")
            3 -> showModuleInfo()
        }
    }

    private fun jump(url: String) {
        try {
            Utils.jump(view, hashCode(), url)
        } catch (e: Exception) {
            Toasts.error(view.context, "无法打开内置浏览器")
        }
    }

    /** 拉取资料卡详细字段并以 Markdown 弹窗展示。 */
    private fun fetchDetailInfo() {
        val qq = ProfileCardMenuPorted.QQ ?: return
        val codes = listOf(
            20002, 27394, 20009, 20031, 101, 102, 20011, 20016, 20021,
            20003, 20004, 20006, 20020, 20026, 104, 105, 27372, 27406, 20037,
        )
        val msg = OidbSvcTrpcTcp0Xfe12.OidbSvcTrpcTcp0xfe1.newBuilder()
            .setUin(qq.toLong())
            .setCodes(OidbSvcTrpcTcp0Xfe12.Inner.newBuilder().addAllCode(codes).build())
            .build()
        val appSeq = sendOidbSvcTrpcTcp("OidbSvcTrpcTcp.0xfe1_2", 0xfe1, 2, msg.toByteArray())
        Logger.d("appSeq: $appSeq")
        Thread {
            val resp = receive(appSeq) ?: return@Thread
            val data = ProfileCardMenuPorted.profileToStringStatic(resp.toString())
            SyncUtils.runOnUiThread { showMarkdownDialog(data) }
        }.start()
    }

    private fun showMarkdownDialog(data: String) {
        val textView = TextView(context).apply {
            setPadding(32, 32, 32, 32)
            textSize = 16f
            setTextIsSelectable(true)
        }
        Markwon.create(context).setMarkdown(textView, data)
        MaterialAlertDialogBuilder(context).apply {
            setTitle("详细信息")
            setView(textView)
            setNegativeButton("关闭", null)
            show()
        }
    }

    /** 「查询模块信息」：展示当前模块与宿主 QQ 的版本信息。 */
    private fun showModuleInfo() {
        val text = buildString {
            append("模块版本：").append(BuildConfig.VERSION_NAME)
                .append(" (").append(BuildConfig.VERSION_CODE).append(")\n")
            append("宿主包名：").append(HostInfo.getPackageName()).append("\n")
            append("宿主版本：").append(HostInfo.getVersionName()).append("\n")
            append("目标 Uin：").append(ProfileCardMenuPorted.QQ ?: "未知")
        }
        MaterialAlertDialogBuilder(context).apply {
            setTitle("模块信息")
            setMessage(text)
            setNegativeButton("关闭", null)
            show()
        }
    }
}
