package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord
import moe.ono.bridge.kernelcompat.ContactCompat
import moe.ono.bridge.ntapi.ChatTypeConstants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.api.QQRecvMsgListener
import moe.ono.hooks.item.chat.redpacket.RedPacketConfig
import moe.ono.hooks.item.chat.redpacket.RedPacketContext
import moe.ono.hooks.item.chat.redpacket.RedPacketHelper
import moe.ono.util.HostInfo
import moe.ono.util.Logger

/**
 * 自动抢红包。移植自 examples/QFun_1.3.4.apk 的 AutoGrabHb + RedPacketHelper。
 *
 * 监听群消息, 命中群红包元素后走 trpc.qqhb 预抢 + 收银台终抢, 支持
 * 普通/拼手气红包与口令红包。
 */
@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/自动抢红包",
    description = "群内出现红包时自动领取。\n支持普通/拼手气红包与口令红包。\n" +
        "点击配置延迟、最低平均金额、关键词、自动回复等。\n\n" +
        "* 移植自 QFun 1.3.4"
)
class AutoRedPacket : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {
        if (!HostInfo.isQQ()) {
            Logger.w(TAG, "非 QQ 宿主, 自动抢红包不可用")
            return
        }
        if (!RedPacketHelper.isSupported()) {
            Logger.e(TAG, "宿主缺少抢红包所需类 (QQ ${HostInfo.getQQFullVersion()}), 自动抢红包不可用")
            return
        }
        QQRecvMsgListener.listeners.add(::onRecvMsg)
    }

    private fun onRecvMsg(record: MsgRecord) {
        // 监听器一旦注册就常驻, 关掉开关后要靠这里拦住
        if (!isEnabled) return
        if (record.msgType != MSG_TYPE_WALLET) return
        if (record.chatType != ChatTypeConstants.GROUP) return

        val wallet = record.elements.firstOrNull()?.walletElement ?: return
        if (wallet.billNo.isEmpty() || wallet.authkey.isEmpty()) return

        val config = RedPacketConfig.load(path)
        if (!config.accepts(wallet.redChannel)) return

        val peerUin = record.peerUin.toString()
        if (config.shouldSkipTroop(peerUin)) return

        val title = wallet.receiver?.title ?: ""
        val hits = config.hitKeywords(title)
        if (hits.isNotEmpty()) {
            Logger.ad(TAG, "标题命中关键词[${hits.joinToString(" ")}], 放弃抢包: $title")
            return
        }

        RedPacketHelper.grab(
            RedPacketContext(
                contact = ContactCompat(record.chatType, record.peerUid, record.guildId ?: ""),
                peerUin = peerUin,
                senderUin = record.senderUin.toString(),
                title = title,
                listId = wallet.billNo,
                authKey = wallet.authkey,
                channel = wallet.redChannel,
                msgTime = record.msgTime,
                peerName = record.peerName ?: "",
                senderName = senderName(record),
                isAuto = true,
                config = config,
            )
        )
    }

    private fun senderName(record: MsgRecord): String = sequenceOf(
        record.sendMemberName, record.sendNickName, record.sendRemarkName
    ).firstOrNull { !it.isNullOrEmpty() } ?: ""

    companion object {
        private const val TAG = "AutoRedPacket"

        /** NT 消息类型: 红包/钱包 */
        private const val MSG_TYPE_WALLET = 10
    }
}
