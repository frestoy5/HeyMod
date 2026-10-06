package moe.ono.hooks.item.developer;

import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;

/* JADX INFO: compiled from: DisableSaveMsgPush.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "打开后将不会保存消息 PB 到本地\n* 聊天与消息/显示发送者版本号 将失效\n* 可以提升 QQ 性能", path = "开发者选项/关闭保存消息 PB")
public final class DisableSaveMsgPush extends BaseSwitchFunctionHookItem {
    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
    }
}
