package moe.ono.hooks.item.chat;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.view.ViewGroupKt;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.lang.reflect.Field;
import java.util.Iterator;
import kotlin.jvm.internal.Intrinsics;
import moe.ono.hooks._base.BaseSwitchFunctionHookItem;
import moe.ono.hooks._core.annotation.HookItem;
import moe.ono.hooks.base.api.QQMessageViewListener;
import moe.ono.hooks.base.api.QQMsgViewAdapter;
import moe.ono.hooks.base.util.Toasts;
import moe.ono.hooks.protocol.QPacketHelperKt;
import moe.ono.reflex.ClassUtils;
import moe.ono.reflex.FieldUtils;
import moe.ono.ui.CommonContextWrapper;
import moe.ono.util.Logger;
import moe.ono.util.SystemServiceUtils;

/* JADX INFO: compiled from: RedPacketMsgShowSkinId.kt */
/* JADX INFO: loaded from: classes2.dex */
@HookItem(description = "在红包消息的下方显示封面 ID\n* 点击可以复制或获取", path = "聊天与消息/红包消息显示封面 ID")
public final class RedPacketMsgShowSkinId extends BaseSwitchFunctionHookItem {
    private final int ID_ADD_TEXTVIEW = 1131815;

    @Override // moe.ono.hooks._base.BaseHookItem
    public void entry(ClassLoader classLoader) {
        QQMessageViewListener.Companion.addMessageViewUpdateListener(this, new QQMessageViewListener.OnChatViewUpdateListener() { // from class: moe.ono.hooks.item.chat.RedPacketMsgShowSkinId.entry.1
            @Override // moe.ono.hooks.base.api.QQMessageViewListener.OnChatViewUpdateListener
            public void onViewUpdateAfter(View view, Object obj) {
                ViewGroup viewGroup = (ViewGroup) view;
                if (QQMsgViewAdapter.Companion.hasContentMessage(viewGroup)) {
                    View contentView = QQMsgViewAdapter.getContentView(view);
                    RedPacketMsgShowSkinId.this.addViewToQQMessageView(
                            contentView instanceof ViewGroup ? (ViewGroup) contentView : viewGroup,
                            viewGroup);
                }
            }
        });
    }

    private final Object findSkinHbView(View view) {
        if (Intrinsics.areEqual(view.getClass().getSuperclass().getName(), "com.tencent.qqnt.qwallet.aio.hb.SkinHbView")) {
            return view;
        }
        if (!(view instanceof ViewGroup)) {
            return null;
        }
        ViewGroup viewGroup = (ViewGroup) view;
        int childCount = viewGroup.getChildCount();
        for (int i = 0; i < childCount; i++) {
            Object objFindSkinHbView = findSkinHbView(viewGroup.getChildAt(i));
            if (objFindSkinHbView != null) {
                return objFindSkinHbView;
            }
        }
        return null;
    }

    private final String getSkinId(ViewGroup viewGroup) throws IllegalAccessException {
        View childAt;
        Object objFindSkinHbView;
        Object objFirstValue;
        Object objFirstValue2;
        for (int childIndex = 0; childIndex < viewGroup.getChildCount(); childIndex++) {
            View view = viewGroup.getChildAt(childIndex);
            if (Intrinsics.areEqual(view.getClass().getName(), "com.tencent.qqnt.aio.holder.template.BubbleLayoutCompatPress")) {
                View childAt2 = ((ViewGroup) view).getChildAt(0);
                ViewGroup viewGroup2 = childAt2 instanceof ViewGroup ? (ViewGroup) childAt2 : null;
                if (viewGroup2 != null && (childAt = viewGroup2.getChildAt(0)) != null && (objFindSkinHbView = findSkinHbView(childAt)) != null && (objFirstValue = FieldUtils.create(objFindSkinHbView.getClass()).fieldType(ClassUtils.findClass("kotlin.SynchronizedLazyImpl")).firstValue(objFindSkinHbView)) != null && (objFirstValue2 = FieldUtils.create(ClassUtils.findClass("kotlin.SynchronizedLazyImpl")).fieldName("_value").firstValue(objFirstValue)) != null) {
                    Iterator<Field> it = FieldUtils.create(objFirstValue2.getClass()).fieldTypeName("int").getResult().iterator();
                    while (it.hasNext()) {
                        int i = ((Field) it.next()).getInt(objFirstValue2);
                        if (i > 1000) {
                            return "红包封面 ID: " + i;
                        }
                    }
                }
            }
        }
        return "";
    }

    /* JADX INFO: Access modifiers changed from: private */
    public final void addViewToQQMessageView(ViewGroup linearLayout, ViewGroup viewGroup) {
        if (linearLayout.findViewById(this.ID_ADD_TEXTVIEW) != null) {
            try {
                TextView textView = (TextView) linearLayout.findViewById(this.ID_ADD_TEXTVIEW);
                if (getSkinId(viewGroup).length() == 0) {
                    linearLayout.removeView(textView);
                } else {
                    textView.setText(getSkinId(viewGroup));
                }
                return;
            } catch (Exception e) {
                Logger.e(e);
                return;
            }
        }
        final TextView textView2 = new TextView(linearLayout.getContext());
        textView2.setId(this.ID_ADD_TEXTVIEW);
        textView2.setTextSize(15.0f);
        textView2.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        textView2.setTextColor(-1);
        textView2.setOnClickListener(new View.OnClickListener() { // from class: moe.ono.hooks.item.chat.RedPacketMsgShowSkinId$$ExternalSyntheticLambda0
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                RedPacketMsgShowSkinId.addViewToQQMessageView$lambda$6$lambda$5(textView2, view);
            }
        });
        try {
            textView2.setText(getSkinId(viewGroup));
        } catch (Exception e2) {
            Logger.e(e2);
        }
        if (textView2.getText().length() > 0) {
            linearLayout.addView(textView2);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void addViewToQQMessageView$lambda$6$lambda$5(final TextView textView, View view) {
        final Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(view.getContext());
        MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(contextCreateAppCompatContext);
        materialAlertDialogBuilder.setTitle((CharSequence) "红包封面 ID");
        CharSequence text = textView.getText();
        materialAlertDialogBuilder.setMessage((CharSequence) text.subSequence(8, text.length()).toString());
        materialAlertDialogBuilder.setPositiveButton((CharSequence) "复制", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.RedPacketMsgShowSkinId$$ExternalSyntheticLambda1
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                RedPacketMsgShowSkinId.addViewToQQMessageView$lambda$6$lambda$5$lambda$4$lambda$2(contextCreateAppCompatContext, textView, dialogInterface, i);
            }
        });
        materialAlertDialogBuilder.setNeutralButton((CharSequence) "获取", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.chat.RedPacketMsgShowSkinId$$ExternalSyntheticLambda2
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                RedPacketMsgShowSkinId.addViewToQQMessageView$lambda$6$lambda$5$lambda$4$lambda$3(textView, contextCreateAppCompatContext, dialogInterface, i);
            }
        });
        materialAlertDialogBuilder.show();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void addViewToQQMessageView$lambda$6$lambda$5$lambda$4$lambda$2(Context context, TextView textView, DialogInterface dialogInterface, int i) {
        CharSequence text = textView.getText();
        SystemServiceUtils.copyToClipboard(context, text.subSequence(8, text.length()).toString());
        Toasts.success(context, "复制成功");
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static final void addViewToQQMessageView$lambda$6$lambda$5$lambda$4$lambda$3(TextView textView, Context context, DialogInterface dialogInterface, int i) {
        CharSequence text = textView.getText();
        QPacketHelperKt.sendPacket("trpc.qpay.red_pack_skin.Skin.SsoAddSkin", "{\n  \"1\": " + text.subSequence(8, text.length()).toString() + ",\n  \"2\": 999999999999,\n  \"3\": {}\n}");
        Toasts.success(context, "请求成功");
    }
}
