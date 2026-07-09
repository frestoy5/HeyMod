package moe.ono.hooks.item.developer

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.annotation.NonNull
import com.lxj.xpopup.XPopup
import com.lxj.xpopup.core.BasePopupView
import com.lxj.xpopup.core.BottomPopupView
import com.lxj.xpopup.util.XPopupUtils
import moe.ono.R
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.item.developer.GetCookie
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.*
import okhttp3.*
import java.io.IOException

@SuppressLint("DiscouragedApi", "ResourceType")
@HookItem(
    path = "开发者选项/QQ报名ARK",
    description = "自定义发送QQ签名ARK卡片\n* 点击打开配置弹窗并启用\n* 启用后可在快捷菜单中调出"
)
class QQSignArkHelper : BaseClickableFunctionHookItem() {

    companion object {
        private var popupView: BasePopupView? = null
    }

    override fun entry(classLoader: ClassLoader) {
        // 注册到快捷栏菜单中
        BottomShortcutMenu.menus.add(object : IShortcutMenu {
            override fun isAdd(): Boolean {
                return getItem(QQSignArkHelper::class.java).isEnabled
            }

            override val menuName: String
                get() = "QQ签名ARK"

            override fun clickHandle(context: Context) {
                createView(context)
            }
        })
    }

    override fun onClick(context: Context?) {
        context?.let { 
            // 如果功能未启用，先启用
            if (!isEnabled) {
                setEnabled(true)
            }
            createView(it) 
        }
    }

    override fun alwaysRun(): Boolean {
        return true
    }

    @SuppressLint("SetTextI18n")
    private fun createView(context: Context) {
        try {
            val fixContext = CommonContextWrapper.createAppCompatContext(context)
            val newPop = XPopup.Builder(fixContext)
                .moveUpToKeyboard(true)
                .isDestroyOnDismiss(true)
                .maxHeight((XPopupUtils.getScreenHeight(context) * 0.7f).toInt())
                .popupHeight((XPopupUtils.getScreenHeight(context) * 0.63f).toInt())

            ActionReporter.reportVisitor(AppRuntimeHelper.getAccount(), "CreateView-GetQQSignArkDialog")

            popupView = newPop.asCustom(object : BottomPopupView(fixContext) {
                @SuppressLint("SetTextI18n")
                override fun onCreate() {
                    super.onCreate()
                    Handler(Looper.getMainLooper()).postDelayed({
                        val btnSend = findViewById<Button>(R.id.btn_send)
                        val tvTarget = findViewById<TextView>(R.id.tv_target)

                        val title = findViewById<EditText>(R.id.ark_title)
                        val desc = findViewById<EditText>(R.id.ark_desc)
                        val jumpUrl = findViewById<EditText>(R.id.jump_url)
                        val arkPreviewUrl = findViewById<EditText>(R.id.ark_preview_url)

                        title.visibility = VISIBLE
                        desc.visibility = VISIBLE
                        jumpUrl.visibility = VISIBLE
                        arkPreviewUrl.visibility = VISIBLE

                        title.clearFocus()
                        desc.clearFocus()
                        jumpUrl.clearFocus()
                        arkPreviewUrl.clearFocus()

                        val chatType = Session.getCurrentChatType()
                        tvTarget.text = when (chatType) {
                            1 -> "当前会话: ${Session.getCurrentPeerID()} | 好友"
                            2 -> "当前会话: ${Session.getCurrentPeerID()} | 群聊"
                            else -> "当前会话: ${Session.getCurrentPeerID()} | 未知"
                        }

                        btnSend.setOnClickListener {
                            val uin = when (chatType) {
                                1 -> QAppUtils.PeerUidToUserUin(Session.getCurrentPeerID()).toString()
                                2 -> Session.getCurrentPeerID()
                                else -> {
                                    Toasts.error(ContextUtils.getCurrentActivity(), "不支持当前对话")
                                    popupView?.dismiss()
                                    return@setOnClickListener
                                }
                            }

                            val cookie = GetCookie.getCookie("ti.qq.com") ?: return@setOnClickListener
                            val gtk = GetCookie.getBknByCookie(cookie)

                            val client = OkHttpClient()
                            val json = """
                                {
                                  "proxy": "Share",
                                  "command": "ShareCard",
                                  "data": {
                                    "recv_uin": "$uin",
                                    "share_type": ${chatType - 1},
                                    "content": {
                                      "title": "${title.text}",
                                      "desc": "${desc.text}",
                                      "preview": "${arkPreviewUrl.text}",
                                      "jump_url": "${jumpUrl.text}"
                                    }
                                  }
                                }
                            """.trimIndent()

                            val mediaType = MediaType.parse("application/json; charset=utf-8")
                            val body = RequestBody.create(json, mediaType)
                            val request = Request.Builder()
                                .url("https://ti.qq.com/v2/signin/trpc?gt_k=$gtk")
                                .header("Host", "ti.qq.com")
                                .header("User-Agent", "24117RK2CC Build/AQ3A.240829.003; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/139.0.7258.143 Mobile Safari/537.36 V1_AND_SQ_9.1.35_8708_YYB_D QQ/9.1.35.22670 NetType/WIFI WebP/0.4.1 AppId/537265587 Pixel/1440 StatusBarHeight/138 SimpleUISwitch/0 QQTheme/1103 StudyMode/0 CurrentMode/0 CurrentFontScale/1.0 GlobalDensityScale/0.96 AllowLandscape/false InMagicWin/0")
                                .header("X-Request-With", "com.tencent.mobileqq")
                                .header("Cookie", cookie)
                                .post(body)
                                .build()

                            client.newCall(request).enqueue(object : Callback {
                                override fun onFailure(@NonNull call: Call, @NonNull e: IOException) {
                                    SyncUtils.runOnUiThread {
                                        Toasts.error(v.context, "网络错误")
                                    }
                                }

                                override fun onResponse(@NonNull call: Call, @NonNull response: Response) {
                                    SyncUtils.runOnUiThread {
                                        Toasts.success(v.context, "请求成功")
                                    }
                                }
                            })

                            popupView?.dismiss()
                        }
                    }, 100)
                }

                override fun beforeDismiss() {
                    super.beforeDismiss()
                }

                override fun onDismiss() {
                    super.onDismiss()
                }

                override fun getImplLayoutId(): Int {
                    return R.layout.get_qq_sign_ark
                }
            })
            popupView?.show()
        } catch (e: Exception) {
            Logger.e("QQSignArkHelper", e)
            Toasts.error(context, "打开ARK弹窗失败: ${e.message}")
        }
    }

    override fun isEnabled(): Boolean {
        return super.isEnabled()
    }

    override fun setEnabled(enabled: Boolean) {
        super.isEnabled = enabled
        ConfigManager.getDefaultConfig().edit()
            .putBoolean(Constants.PrekClickableXXX + this.path, enabled)
            .apply()
        if (enabled) {
            Toasts.info(null, "QQ签名ARK已启用")
        } else {
            Toasts.info(null, "QQ签名ARK已禁用")
        }
    }
}