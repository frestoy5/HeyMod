package moe.ono.hooks.item.entertainment;

import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.widget.EditText;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import moe.ono.creator.PacketHelperDialog;
import moe.ono.hooks.base.util.Toasts;
import moe.ono.ui.CommonContextWrapper;
import org.json.JSONObject;

/* JADX INFO: loaded from: classes2.dex */
public final class QQPetTool {
    public void onClick(Context context) {
        if (context == null) {
            return;
        }
        MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(context));
        materialAlertDialogBuilder.setTitle((CharSequence) "QQ宠物工具（当前账号）");
        materialAlertDialogBuilder.setItems(new CharSequence[]{"创建 QQ 宠物（可编辑参数）", "修改 QQ 宠物形象（填写图片链接）"}, new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.entertainment.QQPetTool.1
            @Override // android.content.DialogInterface.OnClickListener
            public void onClick(DialogInterface dialogInterface, int i) {
                if (i == 0) {
                    PacketHelperDialog.createRawView(context, "OidbSvcTrpcTcp.0x9777_1", "{\"1\":38775,\"2\":1,\"3\":0,\"4\":{\"1\":{\"1\":\"1000005\",\"3\":{\"3\":3000015,\"4\":2000096},\"4\":{\"1\":\"嘿子\",\"3\":\"https://qqpet.gtimg.com/pet-square/avatar/1782289967566-q-ge.png\",\"6\":1,\"7\":\"小太阳\",\"10\":0}},\"2\":1},\"6\":\"android 9.3.25\"}");
                    return;
                }
                if (i == 1) {
                    Context context2 = context;
                    Context contextCreateAppCompatContext = CommonContextWrapper.createAppCompatContext(context2);
                    EditText editText = new EditText(contextCreateAppCompatContext);
                    editText.setHint("https://example.com/pet.png");
                    editText.setSingleLine(true);
                    editText.setInputType(17);
                    MaterialAlertDialogBuilder materialAlertDialogBuilder2 = new MaterialAlertDialogBuilder(contextCreateAppCompatContext);
                    materialAlertDialogBuilder2.setTitle((CharSequence) "填写宠物形象图片链接");
                    materialAlertDialogBuilder2.setMessage((CharSequence) "链接会同时写入形象包的两个图片字段，生成后仍可在发包页检查 JSON。");
                    materialAlertDialogBuilder2.setView((View) editText);
                    materialAlertDialogBuilder2.setPositiveButton((CharSequence) "生成发包", new DialogInterface.OnClickListener() { // from class: moe.ono.hooks.item.entertainment.QQPetTool.2
                        @Override // android.content.DialogInterface.OnClickListener
                        public void onClick(DialogInterface dialogInterface2, int i2) {
                            Context context3 = context2;
                            String strTrim = editText.getText().toString().trim();
                            if (strTrim.isEmpty()) {
                                Toasts.error(context3, "请输入图片链接");
                                return;
                            }
                            if (!strTrim.startsWith("http://") && !strTrim.startsWith("https://")) {
                                Toasts.error(context3, "图片链接需以 http:// 或 https:// 开头");
                                return;
                            }
                            String strQuote = JSONObject.quote(strTrim);
                            PacketHelperDialog.createRawView(context3, "OidbSvcTrpcTcp.0x99f1_1", "{\"1\":39409,\"2\":1,\"3\":0,\"4\":{\"1\":{\"3\":1,\"8\":1},\"2\":{\"3\":" + strQuote + ",\"6\":0,\"10\":0,\"18\":" + strQuote + "}},\"6\":\"android 9.3.25\",\"11\":{\"1\":\"qq-trans\",\"2\":\"compose_version=1.0.616_2607292009_a2acbf679\"}}");
                        }
                    });
                    materialAlertDialogBuilder2.setNegativeButton((CharSequence) "取消", (DialogInterface.OnClickListener) null);
                    materialAlertDialogBuilder2.show();
                }
            }
        });
        materialAlertDialogBuilder.setNegativeButton((CharSequence) "取消", (DialogInterface.OnClickListener) null);
        materialAlertDialogBuilder.show();
    }
}
