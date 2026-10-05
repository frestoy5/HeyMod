package moe.ono.hooks.item.chat;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.tencent.qqnt.kernel.nativeinterface.ArkElement;
import com.tencent.qqnt.kernel.nativeinterface.MsgElement;
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord;
import java.util.ArrayList;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.QQMessageViewListener;
import moe.ono.hooks.base.api.QQMsgViewAdapter;
import moe.ono.util.ContactUtils;
import moe.ono.util.Logger;
import org.json.JSONObject;

/* JADX INFO: compiled from: ArkMsgShowSigner.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "在 Ark 消息的下方显示签名者", path = "聊天与消息/Ark 消息显示签名者")
public final class ArkMsgShowSigner extends BaseSwitchFunctionHookItem {
    private final int ID_ADD_TEXTVIEW = 1131814;

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        QQMessageViewListener.Companion.addMessageViewUpdateListener(this, new QQMessageViewListener.OnChatViewUpdateListener() { // from class: moe.ono.hooks.item.chat.ArkMsgShowSigner.entry.1
            @Override // moe.ono.hooks.base.api.QQMessageViewListener.OnChatViewUpdateListener
            public void onViewUpdateAfter(View view, Object obj) {
                if (QQMsgViewAdapter.Companion.hasContentMessage((ViewGroup) view)) {
                    View contentView = QQMsgViewAdapter.getContentView(view);
                    ArkMsgShowSigner.this.addViewToQQMessageView(
                            contentView instanceof ViewGroup ? (ViewGroup) contentView : (ViewGroup) view,
                            (MsgRecord) obj);
                }
            }
        });
    }

    private final String getSigner(MsgRecord msgRecord) {
        ArrayList elements;
        MsgElement msgElement;
        ArkElement arkElement;
        String bytesData;
        if (msgRecord.getMsgType() != 11 || (elements = msgRecord.getElements()) == null || (msgElement = (MsgElement) elements.get(0)) == null || (arkElement = msgElement.getArkElement()) == null || (bytesData = arkElement.getBytesData()) == null) {
            return "";
        }
        Long lValueOf = null;
        try {
            JSONObject jSONObjectOptJSONObject = new JSONObject(bytesData).optJSONObject("extra");
            if (jSONObjectOptJSONObject != null) {
                lValueOf = Long.valueOf(jSONObjectOptJSONObject.optLong("uin"));
            }
            if (lValueOf == null) {
                lValueOf = Long.valueOf(new JSONObject(new JSONObject(bytesData).optString("extra")).optLong("uin"));
            }
        } catch (Exception e) {
            Logger.e(e);
            return "";
        }
        if (lValueOf.longValue() == msgRecord.getSenderUin()) {
            return "签名者: " + lValueOf + "(" + msgRecord.getSendNickName() + " 自签)";
        }
        return "签名者: " + lValueOf + "(" + ContactUtils.getDisplayNameForUin(lValueOf.toString()) + ")";
    }

    /* JADX INFO: Access modifiers changed from: private */
    public final void addViewToQQMessageView(ViewGroup linearLayout, MsgRecord msgRecord) {
        if (linearLayout.findViewById(this.ID_ADD_TEXTVIEW) != null) {
            try {
                TextView textView = (TextView) linearLayout.findViewById(this.ID_ADD_TEXTVIEW);
                if (getSigner(msgRecord).length() == 0) {
                    linearLayout.removeView(textView);
                } else {
                    textView.setText(getSigner(msgRecord));
                }
                return;
            } catch (Exception e) {
                Logger.e(e);
                return;
            }
        }
        TextView textView2 = new TextView(linearLayout.getContext());
        textView2.setId(this.ID_ADD_TEXTVIEW);
        textView2.setTextSize(15.0f);
        textView2.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        textView2.setTextColor(-1);
        try {
            textView2.setText(getSigner(msgRecord));
        } catch (Exception unused) {
        }
        if (textView2.getText().length() > 0) {
            linearLayout.addView(textView2);
        }
    }
}
