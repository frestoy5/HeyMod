package moe.ono.hooks.item.profile

import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.reflex.MethodUtils
import moe.ono.util.HostInfo
import moe.ono.util.Initiator
import moe.ono.util.Logger
import moe.ono.util.QAppUtils

@HookItem(path = "移植功能/资料卡/屏蔽QQ秀", description = "屏蔽新版QQ秀头像")
class RemoveQQShow : BaseSwitchFunctionHookItem() {
    override fun entry(classLoader: ClassLoader) {
        if (HostInfo.getVersionCode32() < 11820) return
        try {
            val cls = Initiator.load("com.tencent.mobileqq.ai.avatar.api.impl.AIAvatarSwitchApiImpl") ?: return
            val m = MethodUtils.create(cls)
                .methodName("hasAvatarUrlOrInfo")
                .params(Long::class.javaObjectType)
                .first()
            hookAfter(m) { param ->
                val qquin = QAppUtils.getCurrentUin().toLongOrNull() ?: 0L
                if ((param.args[0] as Long) != qquin) {
                    param.result = false
                }
            }
        } catch (e: Exception) {
            Logger.e("RemoveQQShow", e)
        }
    }
}