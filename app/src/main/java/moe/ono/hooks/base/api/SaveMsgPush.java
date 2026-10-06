package moe.ono.hooks.base.api;

import org.json.JSONException;
import org.json.JSONObject;

import moe.ono.config.ConfigManager;
import moe.ono.ext.KotlinxKt;
import moe.ono.hooks._base.ApiHookItem;
import moe.ono.hooks._core.annotation.HookItem;

/* JADX INFO: compiled from: SaveMsgPush.kt */
/* JADX INFO: loaded from: classes.dex */
@HookItem(path = "API/保存 MsgPush")
public final class SaveMsgPush extends ApiHookItem {

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
    }

    public static void listener(JSONObject packet, byte[] raw) throws JSONException {
        JSONObject message = packet.getJSONObject("1");
        JSONObject info = message.getJSONObject("2");
        int msgType = info.getInt("1");
        if (msgType == 82 || msgType == 166) {
            int msgSeq = msgType == 82 ? info.getInt("5") : info.getInt("11");
            long msgRandom = info.getLong("4");
            ConfigManager.cPutString(
                    "msg_push_" + message.getJSONObject("1").getLong("1") + ":" + msgSeq + ":" + msgRandom,
                    KotlinxKt.toHex(raw));
        }
    }
}
