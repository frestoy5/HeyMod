package moe.ono.hooks.item.chat

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.ShapeAppearanceModel
import com.lxj.xpopup.XPopup
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedHelpers
import moe.ono.bridge.ntapi.ChatTypeConstants
import moe.ono.config.CacheConfig
import moe.ono.config.ConfigManager
import moe.ono.constants.Constants
import moe.ono.creator.FakeFileSender
import moe.ono.creator.GetChannelArkDialog
import moe.ono.creator.JumpSchemeUriDialog
import moe.ono.creator.PacketHelperDialog
import moe.ono.creator.QQMessageTrackerDialog
import moe.ono.dexkit.TargetManager
import moe.ono.hooks.XHook
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.base.util.Toasts
import moe.ono.hooks.item.developer.GetBknByCookie
import moe.ono.hooks.item.developer.GetCookie
import moe.ono.hooks.item.developer.JumpSchemeUri
import moe.ono.hooks.item.developer.QQHookCodec
import moe.ono.hooks.item.developer.QQPacketHelperEntry
import moe.ono.hooks.item.sigma.QQMessageTracker
import moe.ono.loader.hookapi.IShortcutMenu
import moe.ono.reflex.XMethod
import moe.ono.ui.CommonContextWrapper
import moe.ono.util.Initiator
import moe.ono.util.Logger
import moe.ono.util.Session
import moe.ono.util.SyncUtils
import java.io.File

@SuppressLint("DiscouragedApi")
@HookItem(
    path = "聊天与消息/快捷菜单",
    description = "点击查看调出方式，部分功能依赖此选项，推荐开启\n* 重启生效"
)
class BottomShortcutMenu : BaseClickableFunctionHookItem() {
    private val classNames: List<String> = mutableListOf(
        "com.tencent.mobileqq.aio.msglist.holder.component.avatar.AIOAvatarContentComponent",
        "com.tencent.mobileqq.aio.msglist.holder.component.nick.block.MainNickNameBlock"
    )

    private fun hook() {
        try {
            if (ConfigManager.dGetInt(Constants.PrekCfgXXX + "bottom_shortcut_menu_mode", 0) == 1) {
                val method = XMethod.clz(Constants.CLAZZ_PANEL_ICON_LINEAR_LAYOUT).ret(
                    ImageView::class.java
                ).ignoreParam().get()

                hookAfter(method) { param: MethodHookParam ->
                    if (Session.getContact().chatType != ChatTypeConstants.C2C && Session.getContact().chatType != ChatTypeConstants.GROUP) {
                        return@hookAfter
                    }

                    val imageView = param.result as ImageView

                    if (!this.isEnabled) return@hookAfter
                    if ("红包".contentEquals(imageView.contentDescription)) {
                        imageView.setOnLongClickListener { view ->
                            val fixContext = CommonContextWrapper.createAppCompatContext(imageView.context)
                            popMenu(fixContext, view)
                            true
                        }
                    }
                }
            } else {
                val method = TargetManager.requireMethod(Constants.MethodCacheKey_ChatPanelBtn)
                hookAfter(method) { param: MethodHookParam? ->
                    val layout = param!!.thisObject as LinearLayout
                    if (Session.getContact().chatType != ChatTypeConstants.C2C && Session.getContact().chatType != ChatTypeConstants.GROUP) return@hookAfter
                    if (!this.isEnabled) return@hookAfter
                    
                    val hookMode = ConfigManager.dGetInt(Constants.PrekCfgXXX + "bottom_shortcut_menu_mode", 0)
                    val isVoiceMode = hookMode == 2
                    
                    for (i in 0..<layout.childCount) {
                        val child = layout.getChildAt(i)
                        if (child is ImageView && child.contentDescription != null) {
                            if (hookMode == 0 && "泡泡".contentEquals(child.contentDescription)) {
                                child.addOnAttachStateChangeListener(object :
                                    View.OnAttachStateChangeListener {
                                    private val ONO_TAG = "ono_image_tag"
                                    override fun onViewAttachedToWindow(v: View) {
                                        v.post {
                                            val parent = v.parent as? ViewGroup ?: return@post

                                            if ((0 until parent.childCount).any {
                                                    parent.getChildAt(it).tag == ONO_TAG
                                                }) return@post

                                            val onoIcon = ImageView(v.context).apply {
                                                tag = ONO_TAG
                                                setOnClickListener { v ->
                                                    popMenu(CommonContextWrapper.createAppCompatContext(v.context), view = v)
                                                }
                                            }

                                            parent.addView(onoIcon, minOf(4, parent.childCount))
                                        }
                                    }
                                    override fun onViewDetachedFromWindow(p0: View) {}
                                })
                            }
                            if (isVoiceMode && ("语音".contentEquals(child.contentDescription) || "语音(图标)".contentEquals(child.contentDescription))) {
                                replaceVoiceIcon(child)
                            }
                        }
                    }
                }
            }

            processForInstance()
        } catch (e: NoSuchMethodException) {
            Logger.e(this.itemName, e)
        }
    }

    private fun replaceVoiceIcon(voiceImageView: ImageView) {
        val customIconPath = ConfigManager.dGetString(
            Constants.PrekCfgXXX + "bottom_shortcut_menu_voice_custom_icon_path", ""
        )
        
        if (customIconPath.isNotEmpty()) {
            try {
                val file = File(customIconPath)
                if (file.exists()) {
                    val bitmap = BitmapFactory.decodeFile(customIconPath)
                    if (bitmap != null) {
                        voiceImageView.setImageBitmap(bitmap)
                    }
                }
            } catch (e: Exception) {
                Logger.e("加载自定义图标失败", e)
            }
        }
        
        voiceImageView.setOnLongClickListener { view ->
            val fixContext = CommonContextWrapper.createAppCompatContext(view.context)
            popMenu(fixContext, view)
            true
        }
    }

    private fun popMenu(fixCtx: Context, view: View) {
        val sendFakeFile =
            ConfigManager.getDefaultConfig().getBooleanOrFalse(Constants.PrekSendFakeFile)
        val qqPacketHelper = ConfigManager.getDefaultConfig().getBooleanOrFalse(
            Constants.PrekClickableXXX + getItem(
                QQPacketHelperEntry::class.java
            ).path
        )
        val qqMessageTracker = ConfigManager.getDefaultConfig().getBooleanOrFalse(
            Constants.PrekClickableXXX + getItem(
                QQMessageTracker::class.java
            ).path
        )

        val messageEncryptor = ConfigManager.getDefaultConfig().getBooleanOrFalse(
            Constants.PrekClickableXXX + getItem(
                MessageEncryptor::class.java
            ).path
        )

        val getCookie = ConfigManager.getDefaultConfig().getBooleanOrFalse(Constants.PrekXXX + getItem(
            GetCookie::class.java).path)

        val getBknByCookie = ConfigManager.getDefaultConfig().getBooleanOrFalse(Constants.PrekXXX + getItem(
            GetBknByCookie::class.java).path)

        val getChannelArk = ConfigManager.getDefaultConfig().getBooleanOrFalse(Constants.PrekXXX + getItem(
            GetChannelArk::class.java).path)

        val jumpSchemeUri = ConfigManager.getDefaultConfig().getBooleanOrFalse(Constants.PrekXXX + getItem(
            JumpSchemeUri::class.java).path)

        val items = ArrayList<String>()
        if (qqPacketHelper) {
            items.add("QQPacketHelper")
        }
        if (sendFakeFile) {
            items.add("假文件")
        }
        if (qqMessageTracker) {
            items.add("已读追踪")
        }
        if (getCookie) {
            items.add("获取 Cookie")
        }
        if (getBknByCookie) {
            items.add("获取 Bkn")
        }
        if (getChannelArk) {
            items.add("获取频道卡片")
        }
        if (jumpSchemeUri) {
            items.add("打开 Scheme 链接")
        }

        menus.forEach { menu ->
            if (menu.isAdd()) {
                items.add(menu.menuName)
            }
        }

        if (getItem(QQHookCodec::class.java).isEnabled) {
            if (!messageEncryptor) {
                items.add("开启加密抄送")
            } else {
                items.add("关闭加密抄送")
            }
        }

        items.add("匿名化")
        XPopup.Builder(fixCtx)
            .hasShadowBg(false)
            .atView(view)
            .asAttachList(
                items.toTypedArray<String>(),
                intArrayOf()
            ) { _: Int, text: String? ->
                menus.forEach { menu ->
                    if (text == menu.menuName) {
                        menu.clickHandle(view.context)
                        return@asAttachList
                    }
                }

                when (text) {
                    "QQPacketHelper" -> SyncUtils.runOnUiThread {
                        PacketHelperDialog.createView(
                            null,
                            view.context,
                            ""
                        )
                    }

                    "匿名化" -> autoMosaicNameNT()
                    "假文件" -> try {
                        SyncUtils.runOnUiThread { FakeFileSender.createView(view.context) }
                    } catch (e: Exception) {
                        Toasts.error(view.context, "请求失败")
                    }
                    "已读追踪" -> try {
                        SyncUtils.runOnUiThread { QQMessageTrackerDialog.createView(view.context) }
                    } catch (e: Exception) {
                        Toasts.error(view.context, "请求失败")
                    }
                    "开启加密抄送" -> {
                        ConfigManager.dPutBoolean(
                            Constants.PrekClickableXXX + getItem(
                                MessageEncryptor::class.java
                            ).path, true
                        )
                    }
                    "关闭加密抄送" -> {
                        ConfigManager.dPutBoolean(
                            Constants.PrekClickableXXX + getItem(
                                MessageEncryptor::class.java
                            ).path, false
                        )
                    }
                    "获取 Cookie" -> {
                        SyncUtils.runOnUiThread {
                            val builder = MaterialAlertDialogBuilder(
                                CommonContextWrapper.createAppCompatContext(view.context)
                            )

                            builder.setTitle("请输入域名")

                            val domain =
                                EditText(CommonContextWrapper.createAppCompatContext(view.context))
                            domain.setHint("请输入域名")
                            domain.setText("qzone.qq.com")

                            builder.setView(domain)

                            builder.setNegativeButton("取消") { dialog, _ ->
                                dialog.dismiss()
                            }
                            builder.setPositiveButton("确定") { dialog, _ ->
                                GetCookie.getCookie(view.context, domain.text.toString())
                            }

                            builder.show()
                        }
                    }
                    "获取 Bkn" -> {
                        SyncUtils.runOnUiThread {
                            val builder = MaterialAlertDialogBuilder(CommonContextWrapper.createAppCompatContext(view.context))

                            builder.setTitle("请输入 Cookie")

                            val cookie = EditText(CommonContextWrapper.createAppCompatContext(view.context))
                            cookie.setHint("请输入 Cookie")

                            builder.setView(cookie)

                            builder.setNegativeButton("取消") { dialog, _ ->
                                dialog.dismiss()
                            }
                            builder.setPositiveButton("确定") { dialog, _ ->
                                GetBknByCookie.getBkn(CommonContextWrapper.createAppCompatContext(view.context), cookie.text.toString())
                            }

                            builder.show()
                        }
                    }
                    "获取频道卡片" -> {
                        SyncUtils.runOnUiThread { GetChannelArkDialog.createView(view.context) }
                    }
                    "打开 Scheme 链接" -> {
                        SyncUtils.runOnUiThread { JumpSchemeUriDialog.createView(view.context) }
                    }
                }
            }
            .show()
    }

    private fun processForInstance() {
        try {
            val clazz = checkNotNull(Initiator.load(classNames[0]))
            for (method in clazz.declaredMethods) {
                try {
                    if (method.parameterCount == 1 && method.parameterTypes[0] == java.lang.Boolean.TYPE) {
                        componentMethodName = method.name

                        XHook.hookBefore(method) { param: MethodHookParam ->
                            if (instanceForComponent.size >= MAX_SIZE) {
                                instanceForComponent.removeAt(0)
                            }
                            instanceForComponent.add(param.thisObject)
                            if (CacheConfig.isAutoMosaicNameNT()) {
                                param.args[0] = true
                            }
                        }
                    }
                } catch (ignored: ArrayIndexOutOfBoundsException) {
                }
            }
        } catch (e: Exception) {
            Logger.e(e)
        }

        try {
            val clazz = checkNotNull(Initiator.load(classNames[1]))
            for (method in clazz.declaredMethods) {
                try {
                    if (method.parameterCount == 1 && method.parameterTypes[0] == java.lang.Boolean.TYPE) {
                        componentMethodNameForMainNickNameBlock = method.name
                        XHook.hookBefore(method) { param: MethodHookParam ->
                            if (instancesForMainNickNameBlock.size >= MAX_SIZE) {
                                instancesForMainNickNameBlock.removeAt(0)
                            }
                            instancesForMainNickNameBlock.add(param.thisObject)
                            if (CacheConfig.isAutoMosaicNameNT()) {
                                param.args[0] = true
                            }
                        }
                    }
                } catch (ignored: ArrayIndexOutOfBoundsException) {
                }
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    private fun autoMosaicNameNT() {
        CacheConfig.setAutoMosaicNameNT(!CacheConfig.isAutoMosaicNameNT())

        val instancesCopy: List<Any> = ArrayList(instanceForComponent)

        for (instance in instancesCopy) {
            try {
                val matchingMethod = componentMethodName?.let {
                    instance.javaClass.getDeclaredMethod(
                        it,
                        Boolean::class.javaPrimitiveType
                    )
                }
                matchingMethod?.isAccessible = true
                matchingMethod?.invoke(instance, CacheConfig.isAutoMosaicNameNT())
            } catch (e: Exception) {
                Logger.e("Error invoking method on instance: " + e.message)
            }
        }

        val instancesCopyForMainNickNameBlock: List<Any> = ArrayList(instancesForMainNickNameBlock)

        for (instance in instancesCopyForMainNickNameBlock) {
            try {
                val matchingMethod = componentMethodNameForMainNickNameBlock?.let {
                    instance.javaClass.getDeclaredMethod(
                        it,
                        Boolean::class.javaPrimitiveType
                    )
                }
                matchingMethod?.isAccessible = true
                matchingMethod?.invoke(instance, CacheConfig.isAutoMosaicNameNT())
            } catch (e: Exception) {
                Logger.e("Error invoking method on instance: " + e.message)
            }
        }
    }

    @Throws(Throwable::class)
    override fun entry(classLoader: ClassLoader) {
        try {
            val clazz = Initiator.loadClass(Constants.CLAZZ_ACTIVITY_SPLASH)
            XposedHelpers.findAndHookMethod(clazz, "doOnCreate", Bundle::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        hook()
                    }
                })
        } catch (e: ClassNotFoundException) {
            Logger.e(this.itemName, e)
        }
    }

    companion object {
        @JvmStatic
        val menus = arrayListOf<IShortcutMenu>()
        
        private val instanceForComponent = ArrayList<Any>()
        private val instancesForMainNickNameBlock = ArrayList<Any>()
        private var componentMethodName: String? = null
        private var componentMethodNameForMainNickNameBlock: String? = null
        private const val MAX_SIZE = 15

        @JvmStatic
        fun showCFGDialog(context: Context) {
            val fixContext = CommonContextWrapper.createAppCompatContext(context)

            val builder = MaterialAlertDialogBuilder(fixContext)
            builder.setTitle("快捷菜单")

            var alertDialog: AlertDialog? = null

            val layout = LinearLayout(fixContext).apply {
                orientation = LinearLayout.VERTICAL
                val pad = 32
                setPadding(pad, pad, pad, pad)
            }

            val checkBox = MaterialCheckBox(fixContext).apply {
                text = "启用"
                isChecked = ConfigManager.dGetBoolean(
                    Constants.PrekClickableXXX + getItem(BottomShortcutMenu::class.java).path
                )
                setOnCheckedChangeListener { _, p1 ->
                    ConfigManager.dPutBoolean(
                        Constants.PrekClickableXXX + getItem(BottomShortcutMenu::class.java).path,
                        p1
                    )
                    getItem(BottomShortcutMenu::class.java).isEnabled = p1
                    Toasts.success(fixContext, "重启生效")
                }
            }
            layout.addView(checkBox)

            val tips = listOf(
                "点击聊天界面下方泡泡消息按钮调出菜单",
                "长按聊天界面下方红包按钮调出菜单",
                "长按聊天界面下方语音按钮调出菜单（可自定义图标）"
            )
            val currentIndex = ConfigManager.dGetInt(Constants.PrekCfgXXX + "bottom_shortcut_menu_mode", 0)

            val tipsText = TextView(fixContext).apply {
                text = tips[currentIndex]
                textSize = 14f
                setPadding(0, 16, 0, 0)
            }

            val dropdown = AutoCompleteTextView(fixContext).apply {
                val options = listOf("泡泡消息", "红包", "语音(图标)")
                isFocusable = false
                isCursorVisible = false
                isLongClickable = false
                keyListener = null
                inputType = 0
                setTextIsSelectable(false)
                setCompoundDrawablesWithIntrinsicBounds(
                    0, 0,
                    com.google.android.material.R.drawable.mtrl_dropdown_arrow, 0
                )
                compoundDrawablePadding = 16
                val adapter = ArrayAdapter(fixContext, android.R.layout.simple_list_item_1, options)
                setAdapter(adapter)
                setText(options[currentIndex], false)
                setOnClickListener { showDropDown() }
                setOnItemClickListener { _, _, position, _ ->
                    ConfigManager.dPutInt(
                        Constants.PrekCfgXXX + "bottom_shortcut_menu_mode",
                        position
                    )
                    tipsText.text = tips[position]
                    alertDialog?.dismiss()
                    showCFGDialog(context)
                }
            }

            val title = TextView(fixContext).apply {
                text = "选择 Hook 模式"
                textSize = 15f
                setPadding(0, 24, 0, 8)
            }
            layout.addView(title)
            layout.addView(dropdown)
            layout.addView(tipsText)

            if (currentIndex == 2) {
                val divider = View(fixContext).apply {
                    val params = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        1
                    )
                    params.setMargins(0, 24, 0, 16)
                    layoutParams = params
                    setBackgroundColor(0xFFE0E0E0.toInt())
                }
                layout.addView(divider)

                val iconTitle = TextView(fixContext).apply {
                    text = "自定义图标"
                    textSize = 15f
                    setPadding(0, 0, 0, 8)
                }
                layout.addView(iconTitle)

                val iconRow = LinearLayout(fixContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(0, 4, 0, 12)
                }

                val savedPath = ConfigManager.dGetString(
                    Constants.PrekCfgXXX + "bottom_shortcut_menu_voice_custom_icon_path", ""
                )

                val preview = ShapeableImageView(fixContext).apply {
                    layoutParams = LinearLayout.LayoutParams(72, 72).apply {
                        setMargins(0, 0, 16, 0)
                    }
                    shapeAppearanceModel = ShapeAppearanceModel.Builder()
                        .setAllCornerSizes(12f)
                        .build()
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setPadding(4, 4, 4, 4)
                    
                    if (savedPath.isNotEmpty()) {
                        try {
                            val bitmap = BitmapFactory.decodeFile(savedPath)
                            if (bitmap != null) {
                                setImageBitmap(bitmap)
                            } else {
                                setImageResource(android.R.drawable.ic_menu_camera)
                            }
                        } catch (e: Exception) {
                            setImageResource(android.R.drawable.ic_menu_camera)
                        }
                    } else {
                        setImageResource(android.R.drawable.ic_menu_camera)
                    }
                }
                iconRow.addView(preview)

                val selectBtn = TextView(fixContext).apply {
                    text = "选择图片"
                    textSize = 14f
                    setTextColor(0xFF1976D2.toInt())
                    setPadding(16, 8, 16, 8)
                    background = context.getDrawable(android.R.drawable.btn_default)
                    background?.setTint(0x00000000)
                    setOnClickListener {
                        showPathInputDialog(fixContext, preview)
                    }
                }
                iconRow.addView(selectBtn)

                val clearBtn = TextView(fixContext).apply {
                    text = "清除"
                    textSize = 14f
                    setTextColor(0xFFD32F2F.toInt())
                    setPadding(16, 8, 16, 8)
                    background = context.getDrawable(android.R.drawable.btn_default)
                    background?.setTint(0x00000000)
                    setOnClickListener {
                        ConfigManager.dPutString(
                            Constants.PrekCfgXXX + "bottom_shortcut_menu_voice_custom_icon_path", ""
                        )
                        preview.setImageResource(android.R.drawable.ic_menu_camera)
                        Toasts.success(fixContext, "已清除")
                    }
                }
                iconRow.addView(clearBtn)

                layout.addView(iconRow)

                val tip = TextView(fixContext).apply {
                    text = "提示：选择图片后重启 QQ 生效，支持 PNG、JPG 格式"
                    textSize = 12f
                    setPadding(0, 0, 0, 8)
                    setTextColor(0xFF888888.toInt())
                }
                layout.addView(tip)

                if (savedPath.isNotEmpty()) {
                    val pathTip = TextView(fixContext).apply {
                        text = "当前路径: $savedPath"
                        textSize = 11f
                        setPadding(0, 0, 0, 8)
                        setTextColor(0xFF666666.toInt())
                        maxLines = 2
                    }
                    layout.addView(pathTip)
                }
            }

            builder.setView(layout)
            builder.setPositiveButton("确定") { dialog, _ ->
                dialog.dismiss()
                Toasts.success(fixContext, "重启 QQ 生效")
            }
            builder.setNegativeButton("取消") { dialog, _ -> dialog.dismiss() }

            alertDialog = builder.create()
            alertDialog.show()
        }

        private fun showPathInputDialog(context: Context, preview: ShapeableImageView) {
            val builder = MaterialAlertDialogBuilder(context)
            builder.setTitle("输入图标路径")

            val input = EditText(context).apply {
                hint = "输入图片文件路径"
                val savedPath = ConfigManager.dGetString(
                    Constants.PrekCfgXXX + "bottom_shortcut_menu_voice_custom_icon_path", ""
                )
                setText(savedPath)
            }
            builder.setView(input)

            builder.setPositiveButton("确定") { dialog, _ ->
                val path = input.text.toString()
                if (path.isNotEmpty()) {
                    try {
                        val file = File(path)
                        if (file.exists()) {
                            val bitmap = BitmapFactory.decodeFile(path)
                            if (bitmap != null) {
                                ConfigManager.dPutString(
                                    Constants.PrekCfgXXX + "bottom_shortcut_menu_voice_custom_icon_path",
                                    path
                                )
                                preview.setImageBitmap(bitmap)
                                Toasts.success(context, "已保存，重启 QQ 生效")
                            } else {
                                Toasts.error(context, "无法解析图片文件")
                            }
                        } else {
                            Toasts.error(context, "文件不存在")
                        }
                    } catch (e: Exception) {
                        Toasts.error(context, "加载失败: ${e.message}")
                    }
                }
                dialog.dismiss()
            }
            builder.setNegativeButton("取消") { dialog, _ -> dialog.dismiss() }
            builder.show()
        }
    }
}
