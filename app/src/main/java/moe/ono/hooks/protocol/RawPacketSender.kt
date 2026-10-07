package moe.ono.hooks.protocol

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.tencent.qphone.base.remote.FromServiceMsg
import com.tencent.qphone.base.remote.ToServiceMsg
import moe.ono.creator.QQMessageFetcherResultDialog
import moe.ono.hooks.base.api.QQMsgRespHandler
import moe.ono.hooks.base.util.Toasts
import moe.ono.loader.hookapi.IRespHandler
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import org.json.JSONObject

/**
 * 任意 cmd 原始发包 + 回包展示。
 *
 * [send] 发送前在 [QQMsgRespHandler] 上注册一次性回包监听,
 * 命中同一 cmd 的响应会以「拉取结果」界面 ([QQMessageFetcherResultDialog]) 弹出。
 */
object RawPacketSender {
    private const val OIDB_PREFIX = "OidbSvcTrpcTcp."
    private const val RESPONSE_TIMEOUT_MS = 60_000L

    /** OidbSvcTrpcTcp 模式下自动补全 cmd 前缀 */
    @JvmStatic
    fun buildCmd(cmd: String, oidb: Boolean): String {
        val trimmed = cmd.trim()
        return if (oidb && !trimmed.startsWith(OIDB_PREFIX)) OIDB_PREFIX + trimmed else trimmed
    }

    @JvmStatic
    fun send(context: Context, cmd: String, body: String) {
        val cmdName = cmd.trim()

        val respHandler = object : IRespHandler {
            override val cmd: String = cmdName

            override fun onHandle(data: JSONObject?, service: ToServiceMsg, fromServiceMsg: FromServiceMsg) {
                QQMsgRespHandler.handlers.remove(this)
                Logger.d("RawPacketSender", "回包 $cmdName: ${data?.toString() ?: "null"}")
                SyncUtils.runOnUiThread {
                    if (data != null) {
                        QQMessageFetcherResultDialog.createView(context, data)
                    } else {
                        Toasts.error(context, "回包解析失败: $cmdName")
                    }
                }
            }
        }

        QQMsgRespHandler.handlers.add(respHandler)
        Handler(Looper.getMainLooper()).postDelayed({
            if (QQMsgRespHandler.handlers.remove(respHandler)) {
                Logger.e("RawPacketSender", "等待回包超时: $cmdName")
                Toasts.info(context, "等待回包超时: $cmdName")
            }
        }, RESPONSE_TIMEOUT_MS)

        try {
            sendPacket(cmdName, body)
        } catch (e: Exception) {
            QQMsgRespHandler.handlers.remove(respHandler)
            Logger.e("RawPacketSender", e)
            Toasts.error(context, "发送失败: ${e.message}")
        }
    }
}
