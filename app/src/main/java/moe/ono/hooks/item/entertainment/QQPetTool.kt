package moe.ono.hooks.item.entertainment

import android.annotation.SuppressLint
import android.content.Context
import android.text.InputType
import android.widget.EditText
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONObject

import moe.ono.creator.PacketHelperDialog
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.ui.CommonContextWrapper

/**
 * QQ 宠物工具。移植自 awa 衍生二改包 `moe.awa.hooks.item.entertainment.QQPetTool`。
 *
 * 「创建 QQ 宠物」把预设 protobuf 交给发包页, 发送前仍可改参数;
 * 「修改 QQ 宠物形象」把图片链接同时写进形象包的 `3` / `18` 两个字段。
 */
@SuppressLint("DiscouragedApi")
@HookItem(
    path = "娱乐功能/QQ宠物工具",
    description = "创建 QQ 宠物（参数可编辑）/ 修改 QQ 宠物形象（填写图片链接）\n* 点击使用"
)
class QQPetTool : BaseClickableFunctionHookItem() {

    override fun entry(classLoader: ClassLoader) {}

    override fun onClick(context: Context?) {
        context?.let { showDialog(it) }
    }

    companion object {
        private const val CMD_CREATE_PET = "OidbSvcTrpcTcp.0x9777_1"

        private const val CMD_SET_AVATAR = "OidbSvcTrpcTcp.0x99f1_1"

        private const val BODY_CREATE_PET =
            "{\"1\":38775,\"2\":1,\"3\":0,\"4\":{\"1\":{\"1\":\"1000005\",\"3\":{\"3\":3000015,\"4\":2000096}," +
                "\"4\":{\"1\":\"嘿子\",\"3\":\"https://qqpet.gtimg.com/pet-square/avatar/1782289967566-q-ge.png\"," +
                "\"6\":1,\"7\":\"小太阳\",\"10\":0}},\"2\":1},\"6\":\"android 9.3.25\"}"

        fun showDialog(context: Context) {
            MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(context))
                .setTitle("QQ宠物工具（当前账号）")
                .setItems(
                    arrayOf("创建 QQ 宠物（可编辑参数）", "修改 QQ 宠物形象（填写图片链接）")
                ) { _, which ->
                    when (which) {
                        0 -> PacketHelperDialog.createRawView(context, CMD_CREATE_PET, BODY_CREATE_PET)
                        1 -> showAvatarDialog(context)
                    }
                }
                .setNegativeButton("取消", null)
                .show()
        }

        private fun showAvatarDialog(context: Context) {
            val fixContext = CommonContextWrapper.createAppCompatContext(context)
            val input = EditText(fixContext).apply {
                hint = "https://example.com/pet.png"
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            }

            MaterialAlertDialogBuilder(fixContext)
                .setTitle("填写宠物形象图片链接")
                .setMessage("链接会同时写入形象包的两个图片字段，生成后仍可在发包页检查 JSON。")
                .setView(input)
                .setPositiveButton("生成发包") { _, _ ->
                    val url = input.text.toString().trim()
                    if (url.isEmpty()) {
                        Toasts.error(context, "请输入图片链接")
                        return@setPositiveButton
                    }
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        Toasts.error(context, "图片链接需以 http:// 或 https:// 开头")
                        return@setPositiveButton
                    }

                    val quoted = JSONObject.quote(url)
                    PacketHelperDialog.createRawView(
                        context,
                        CMD_SET_AVATAR,
                        "{\"1\":39409,\"2\":1,\"3\":0,\"4\":{\"1\":{\"3\":1,\"8\":1},\"2\":{\"3\":" + quoted +
                            ",\"6\":0,\"10\":0,\"18\":" + quoted + "}},\"6\":\"android 9.3.25\"," +
                            "\"11\":{\"1\":\"qq-trans\",\"2\":\"compose_version=1.0.616_2607292009_a2acbf679\"}}"
                    )
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }
}
