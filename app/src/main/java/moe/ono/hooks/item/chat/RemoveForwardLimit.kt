package moe.ono.hooks.item.chat

import moe.ono.constants.Constants
import moe.ono.dexkit.TargetManager
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.FieldUtils
import moe.ono.util.HostInfo
import moe.ono.util.Initiator
import moe.ono.util.Logger

@HookItem(path = "移植功能/聊天/移除转发数量限制", description = "硬核版：解除转发联系人时最多选择9人的限制")
class RemoveForwardLimit : BaseSwitchFunctionHookItem() {
    class FakeMap : LinkedHashMap<Any, Any>() {
        override val size: Int get() = if (super.size == 9) 8 else super.size
    }

    override fun entry(classLoader: ClassLoader) {
        try {
            if (HostInfo.getVersionCode32() >= 11820) {
                // 【硬核】对接 DexKit 查找混淆类
                val configClass = TargetManager.requireClazz(Constants.ClazzCacheKey_qfun_ChatSelectorConfig) 
                    ?: Initiator.loadClassEither("com.tencent.mobileqq.selectmember.ChatSelectorConfig", "com.tencent.mobileqq.selectmember.api.ChatSelectorConfig")
                
                configClass.constructors.forEach {
                    if (it.parameterCount >= 3) {
                        hookBefore(it) { param -> param.args[2] = Int.MAX_VALUE }
                    }
                }
            } else {
                val recentClass = Initiator.load("com.tencent.mobileqq.activity.ForwardRecentActivity")
                val friendClass = Initiator.load("com.tencent.mobileqq.activity.ForwardFriendListActivity")
                val troopClass = Initiator.load("com.tencent.mobileqq.activity.ForwardTroopListFragment")

                recentClass?.constructors?.forEach {
                    hookAfter(it) { param -> FieldUtils.setField(param.thisObject, "mForwardTargetMap", FakeMap()) }
                }
                friendClass?.constructors?.forEach {
                    hookAfter(it) { param -> FieldUtils.setFirstType(param.thisObject, FakeMap()) }
                }
                troopClass?.constructors?.forEach {
                    hookAfter(it) { param -> FieldUtils.setFirstType(param.thisObject, FakeMap()) }
                }
            }
        } catch (e: Exception) {
            Logger.e("RemoveForwardLimit", e)
        }
    }
}