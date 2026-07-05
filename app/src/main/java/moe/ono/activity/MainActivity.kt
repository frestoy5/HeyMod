package moe.ono.activity

import android.animation.ObjectAnimator
import android.content.ComponentName
import android.content.DialogInterface
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.annotation.UiThread
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.flow.onEach
import moe.ono.BuildConfig
import moe.ono.R
import moe.ono.constants.PackageConstants
import moe.ono.databinding.ActivityMainBinding
import moe.ono.ui.view.BgEffectPainter
import moe.ono.util.CheckAbiVariantModel
import moe.ono.util.HostInfo
import moe.ono.util.Logger
import moe.ono.util.SyncUtils
import moe.ono.util.Utils.convertTimestampToDate
import moe.ono.util.Utils.jump
import moe.ono.util.analytics.ActionReporter.reportVisitor
import moe.ono.util.getEnable
import moe.ono.util.hookstatus.AbiUtils
import moe.ono.util.hookstatus.HookStatus
import moe.ono.util.setEnable

class MainActivity : AppCompatTransferActivity() {

    private lateinit var mBgEffectView: View
    private lateinit var mBgEffectPainter: BgEffectPainter
    private val startTime = System.nanoTime().toFloat()
    private val mHandler = Handler(Looper.getMainLooper())
    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: SharedPreferences
    
    companion object {
        private const val MENU_TOGGLE_DESKTOP_ICON = 0x1002
        private const val MENU_COLOR_THEME = 0x1003
        private const val MENU_NEKO_MODE = 0x1004
        private const val ALIAS_ACTIVITY_NAME = "moe.ono.activity.MainActivityAlias"
        private const val PREF_COLOR_THEME = "color_theme"
        private const val PREF_NEKO_MODE = "neko_mode"
    }
    
    // 预设颜色主题
    private val colorThemes = mapOf(
        "默认" to Color.parseColor("#2196F3"),
        "红色" to Color.parseColor("#F44336"),
        "粉色" to Color.parseColor("#E91E63"),
        "紫色" to Color.parseColor("#9C27B0"),
        "深紫" to Color.parseColor("#673AB7"),
        "靛蓝" to Color.parseColor("#3F51B5"),
        "蓝色" to Color.parseColor("#2196F3"),
        "天蓝" to Color.parseColor("#03A9F4"),
        "青色" to Color.parseColor("#00BCD4"),
        "蓝绿" to Color.parseColor("#009688"),
        "绿色" to Color.parseColor("#4CAF50"),
        "黄绿" to Color.parseColor("#8BC34A"),
        "橙色" to Color.parseColor("#FF9800"),
        "棕色" to Color.parseColor("#795548"),
        "灰色" to Color.parseColor("#9E9E9E"),
        "蓝灰" to Color.parseColor("#607D8B"),
    )
    
    private var currentColor = colorThemes["默认"] ?: Color.parseColor("#2196F3")

    private val mHostAppPackages = setOf(
        PackageConstants.PACKAGE_NAME_QQ,
    )

    private val runnableBgEffect = object : Runnable {
        override fun run() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                mBgEffectPainter.setAnimTime(((System.nanoTime() - startTime) / 1.0E9f) % 62.831852f)
                mBgEffectPainter.setResolution(floatArrayOf(mBgEffectView.width.toFloat(), mBgEffectView.height.toFloat()))
                mBgEffectPainter.updateMaterials()
                mBgEffectView.setRenderEffect(mBgEffectPainter.renderEffect)
                mHandler.postDelayed(this, 16L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HookStatus.init(this)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.topAppBar)
        
        prefs = getSharedPreferences("ui_style_prefs", MODE_PRIVATE)
        
        // 读取保存的颜色
        val savedColor = prefs.getInt(PREF_COLOR_THEME, Color.parseColor("#2196F3"))
        currentColor = savedColor

        // 应用BlackShell风格
        applyBlackShellStyle()
        
        // 内容设置
        binding.topAppBar.subtitle = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        binding.buildUUID.text = BuildConfig.BUILD_UUID
        binding.buildTime.text = convertTimestampToDate(BuildConfig.BUILD_TIMESTAMP)
        
        // 猫娘语言
        applyNekoLanguage()

        setHyperBackground()
        try {
            updateActivationStatus()
            SyncUtils.postDelayed(3000) { this.updateActivationStatus() }
        } catch (_: Exception) { }
    }
    
    // ========== 猫娘语言 ==========
    private fun applyNekoLanguage() {
        val isNeko = prefs.getBoolean(PREF_NEKO_MODE, true)
        
        if (isNeko) {
            binding.topAppBar.title = "喵~ HeyMod"
            binding.topAppBar.subtitle = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) 喵"
            binding.buildUUID.text = BuildConfig.BUILD_UUID
            binding.buildTime.text = "${convertTimestampToDate(BuildConfig.BUILD_TIMESTAMP)} 喵"
        } else {
            binding.topAppBar.title = "HeyMod"
            binding.topAppBar.subtitle = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            binding.buildUUID.text = BuildConfig.BUILD_UUID
            binding.buildTime.text = convertTimestampToDate(BuildConfig.BUILD_TIMESTAMP)
        }
    }
    
    private fun toggleNekoMode() {
        val current = prefs.getBoolean(PREF_NEKO_MODE, true)
        prefs.edit().putBoolean(PREF_NEKO_MODE, !current).apply()
        applyNekoLanguage()
        updateActivationStatus()
        updateMenuItems()
    }
    
    // ========== 切换颜色主题 ==========
    private fun showColorPicker() {
        val themeNames = colorThemes.keys.toTypedArray()
        
        MaterialAlertDialogBuilder(this)
            .setTitle("选择主题颜色")
            .setItems(themeNames) { _, which ->
                val selectedName = themeNames[which]
                val color = colorThemes[selectedName] ?: Color.parseColor("#2196F3")
                currentColor = color
                prefs.edit().putInt(PREF_COLOR_THEME, color).apply()
                applyBlackShellStyle()
                updateActivationStatus()
            }
            .setNegativeButton("取消", null)
            .show()
    }
    
    // ========== BlackShell风格 ==========
    private fun applyBlackShellStyle() {
        // 1. 状态栏透明
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            }
        }

        // 2. TopAppBar - 透明
        binding.topAppBar.setBackgroundColor(Color.TRANSPARENT)
        binding.topAppBar.elevation = 0f
        binding.topAppBar.setTitleTextColor(Color.WHITE)
        
        // 3. 卡片 - 毛玻璃 + 自定义颜色
        val cards = listOf(
            binding.cvActivationStatus,
            binding.cvBuildInfo,
            binding.cvOuompub,
            binding.cvGithub
        )
        
        val r = Color.red(currentColor)
        val g = Color.green(currentColor)
        val b = Color.blue(currentColor)
        
        cards.forEach { card ->
            card.apply {
                // 毛玻璃背景 - 更透明一点让背景可见
                val backgroundColor = Color.argb(55, r, g, b)
                setCardBackgroundColor(backgroundColor)
                
                radius = 28f
                cardElevation = 8f
                maxCardElevation = 12f
                
                // 边框 - 更亮更明显
                val strokeColor = Color.argb(100, r, g, b)
                val drawable = GradientDrawable()
                drawable.setColor(backgroundColor)
                drawable.setStroke(2, strokeColor)
                drawable.cornerRadius = 28f
                background = drawable
                
                setContentPadding(28, 20, 28, 20)
            }
        }

        // ========== 4. 文字颜色 - 更亮更清晰 ==========
        val titleColor = Color.WHITE
        val subTitleColor = Color.parseColor("#F5F5F5")  // 更亮！接近白色
        
        binding.topAppBar.setTitleTextColor(titleColor)
        binding.activationStatusTitle.setTextColor(titleColor)
        binding.activationStatusDesc.setTextColor(subTitleColor)
        binding.buildUUID.setTextColor(titleColor)
        binding.buildTime.setTextColor(subTitleColor)
        
        // 【关键】让小字更清晰 - 加粗 + 加大字号
        binding.buildTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)  // 从默认调大
        binding.buildTime.setTypeface(null, android.graphics.Typeface.BOLD)  // 加粗
        
        // UUID也稍微调亮
        binding.buildUUID.setTextColor(Color.parseColor("#E8E8E8"))
        binding.buildUUID.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
        
        // 状态描述也加粗
        binding.activationStatusDesc.setTextColor(Color.parseColor("#F0F0F0"))
        binding.activationStatusDesc.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
        
        // 5. 图标颜色 - 使用自定义颜色
        binding.activationStatusIcon.setColorFilter(currentColor, android.graphics.PorterDuff.Mode.SRC_IN)
        
        // 6. 透明度
        binding.cvActivationStatus.transitionAlpha = 0.9F
        binding.cvBuildInfo.transitionAlpha = 0.9F
        binding.cvOuompub.transitionAlpha = 0.9F
        binding.cvGithub.transitionAlpha = 0.9F
        
        // 7. 点击效果 - 使用颜色主题
        setupClickEffects()
    }
    
    // ========== 点击按压效果 - 改进版 ==========
    private fun setupClickEffects() {
        val cards = listOf(
            binding.cvActivationStatus,
            binding.cvBuildInfo,
            binding.cvOuompub,
            binding.cvGithub
        )
        
        cards.forEach { card ->
            card.isClickable = true
            card.isFocusable = true
            
            // Ripple 水波纹效果 - 使用主题色
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val rippleColor = Color.argb(80, Color.red(currentColor), Color.green(currentColor), Color.blue(currentColor))
                val colorStateList = android.content.res.ColorStateList(
                    arrayOf(
                        intArrayOf(android.R.attr.state_pressed),
                        intArrayOf()
                    ),
                    intArrayOf(rippleColor, Color.TRANSPARENT)
                )
                // 保留原有背景 + 添加波纹
                val rippleDrawable = RippleDrawable(colorStateList, card.background, null)
                card.background = rippleDrawable
            }
            
            // 点击缩放动画 - 更明显
            card.setOnTouchListener { view, motionEvent ->
                when (motionEvent.action) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        // 下压 - 缩放 + 阴影变化
                        animatePressDown(view)
                        false
                    }
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        // 弹起
                        animatePressUp(view)
                        false
                    }
                    else -> false
                }
            }
            
            card.setOnClickListener { view ->
                handleClickEvent(view)
            }
        }
    }
    
    // ========== 下压动画 - 更明显 ==========
    private fun animatePressDown(view: View) {
        // 同时缩放X和Y，并且稍微下沉（translationZ）
        val animScaleX = ObjectAnimator.ofFloat(view, "scaleX", 1.0f, 0.93f)
        val animScaleY = ObjectAnimator.ofFloat(view, "scaleY", 1.0f, 0.93f)
        val animAlpha = ObjectAnimator.ofFloat(view, "alpha", 1.0f, 0.75f)
        val animElevation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ObjectAnimator.ofFloat(view, "translationZ", 0f, 8f)
        } else null
        
        listOf(animScaleX, animScaleY, animAlpha).plus(animElevation).filterNotNull().forEach {
            it.duration = 120  // 更快响应
            it.interpolator = DecelerateInterpolator()
            it.start()
        }
    }
    
    // ========== 弹起动画 - 弹簧效果 ==========
    private fun animatePressUp(view: View) {
        val animScaleX = ObjectAnimator.ofFloat(view, "scaleX", 0.93f, 1.0f)
        val animScaleY = ObjectAnimator.ofFloat(view, "scaleY", 0.93f, 1.0f)
        val animAlpha = ObjectAnimator.ofFloat(view, "alpha", 0.75f, 1.0f)
        val animElevation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            ObjectAnimator.ofFloat(view, "translationZ", 8f, 0f)
        } else null
        
        listOf(animScaleX, animScaleY, animAlpha).plus(animElevation).filterNotNull().forEach {
            it.duration = 200
            it.interpolator = DecelerateInterpolator()
            it.start()
        }
    }

    override fun onResume() {
        Logger.d("MainActivity onResume")
        updateMenuItems()
        HookStatus.getXposedService().onEach {
            updateActivationStatus()
        }
        super.onResume()
    }

    private fun updateActivationStatus() {
        val isHookEnabledByLegacyApi = HookStatus.isModuleEnabled() || HostInfo.isInHostProcess()
        val xposedService: XposedService? = HookStatus.getXposedService().value
        val isHookEnabledByLibXposedApi = if (xposedService != null) {
            val scope = xposedService.scope.toSet()
            mHostAppPackages.intersect(scope).isNotEmpty()
        } else false
        val isHookEnabled = isHookEnabledByLegacyApi || isHookEnabledByLibXposedApi
        var isAbiMatch = CheckAbiVariantModel.collectAbiInfo(this).isAbiMatch
        if ((isHookEnabled && HostInfo.isInModuleProcess() && !HookStatus.isZygoteHookMode()
                    && HookStatus.isTaiChiInstalled(this)) && HookStatus.getHookType() == HookStatus.HookType.APP_PATCH && "armAll" != AbiUtils.getModuleFlavorName()
        ) {
            isAbiMatch = false
        }
        val frameStatus = binding.cvActivationStatus
        val frameIcon = binding.activationStatusIcon
        val statusTitle = binding.activationStatusTitle
        val tvStatus = binding.activationStatusDesc
        if (isAbiMatch) {
            val color = ResourcesCompat.getColor(
                resources,
                if (isHookEnabled) R.color.usableColor else R.color.unusableColor,
                theme
            )

            frameStatus.setCardBackgroundColor(color)
            frameIcon.setImageDrawable(
                ResourcesCompat.getDrawable(
                    resources,
                    if (isHookEnabled) R.drawable.ic_check_circle_24 else R.drawable.ic_module_unavailable, theme
                )
            )
            
            // 猫娘语言
            val isNeko = prefs.getBoolean(PREF_NEKO_MODE, true)
            statusTitle.text = if (isHookEnabled) {
                if (isNeko) "已激活喵" else "已激活"
            } else {
                if (isNeko) "未激活喵" else "未激活"
            }
            
            if (HostInfo.isInHostProcess()) {
                tvStatus.text = HostInfo.getPackageName()
            } else {
                tvStatus.text = if (isHookEnabledByLibXposedApi) {
                    val xp = xposedService!!
                    xp.frameworkName + " " + xp.frameworkVersion + " (" + xp.frameworkVersionCode + "), API " + xp.apiVersion
                } else {
                    HookStatus.getHookProviderNameForLegacyApi()
                }
            }
        } else {
            val isNeko = prefs.getBoolean(PREF_NEKO_MODE, true)
            statusTitle.text = if (isHookEnabled) {
                if (isNeko) "未完全激活喵" else "未完全激活"
            } else {
                if (isNeko) "未激活喵" else "未激活"
            }
            tvStatus.text = "原生库不完全匹配"
        }
        try {
            val xp = xposedService!!
            reportVisitor("null", "UpdateActivationStatus-$-" + statusTitle.text + "("+xp.frameworkName + " " + xp.frameworkVersion + " (" + xp.frameworkVersionCode + "), API " + xp.apiVersion + ")")
        } catch (_: Exception) { }
    }

    private fun setHyperBackground(){
        val contentView = findViewById<ViewGroup>(android.R.id.content)

        mBgEffectView = LayoutInflater.from(this).inflate(R.layout.layout_effect_bg, contentView, false)
        contentView.addView(mBgEffectView, 0)
        mBgEffectView = contentView.findViewById(R.id.bgEffectView)

        mBgEffectView.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                mBgEffectPainter = BgEffectPainter(applicationContext)
                mBgEffectPainter.showRuntimeShader(applicationContext, mBgEffectView, binding.topAppBar, getResources().getBoolean(R.bool.is_night_mode))
            }

            mHandler.post(runnableBgEffect)
        }
    }

    fun handleClickEvent(view: View) {
        val id = view.id
        when (id) {
            R.id.cv_ouompub -> {
                jump(this, "https://b23.tv/CSMv35o")
            }
            R.id.cv_github -> {
                jump(this, "https://b23.tv/CSMv35o")
            }
        }
    }

    fun updateMenuItems() {
        if (HostInfo.isInHostProcess()) {
            return
        }
        val menu = binding.topAppBar.menu
        if (menu != null) {
            menu.removeItem(MENU_COLOR_THEME)
            menu.removeItem(MENU_NEKO_MODE)
            menu.removeItem(MENU_TOGGLE_DESKTOP_ICON)
            
            // 猫娘模式开关
            val isNeko = prefs.getBoolean(PREF_NEKO_MODE, true)
            menu.add(
                Menu.CATEGORY_SYSTEM, 
                MENU_NEKO_MODE, 
                0,
                if (isNeko) "猫娘模式: 开" else "猫娘模式: 关"
            )
            
            // 颜色主题切换
            menu.add(
                Menu.CATEGORY_SYSTEM, 
                MENU_COLOR_THEME, 
                1,
                "切换主题颜色"
            )
            
            // 隐藏桌面图标
            menu.add(
                Menu.CATEGORY_SYSTEM, 
                MENU_TOGGLE_DESKTOP_ICON, 
                2,
                if (isLauncherIconEnabled) "隐藏桌面图标" else "显示桌面图标"
            )
        }
    }

    @set:UiThread
    @get:UiThread
    var isLauncherIconEnabled: Boolean
        get() {
            val componentName = ComponentName(this, ALIAS_ACTIVITY_NAME)
            return componentName.getEnable(this)
        }
        set(enabled) {
            val componentName = ComponentName(this, ALIAS_ACTIVITY_NAME)
            componentName.setEnable(this, enabled)
        }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val id = item.itemId
        when (id) {
            MENU_NEKO_MODE -> {
                toggleNekoMode()
                true
            }
            MENU_COLOR_THEME -> {
                showColorPicker()
                true
            }
            MENU_TOGGLE_DESKTOP_ICON -> {
                if (isLauncherIconEnabled) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle("恢复桌面图标")
                        .setMessage("隐藏桌面图标后可以通过 Xposed 框架重新打开模块主界面")
                        .setPositiveButton("确认") { _: DialogInterface?, _: Int ->
                            isLauncherIconEnabled = !isLauncherIconEnabled
                            SyncUtils.postDelayed({ this.updateMenuItems() }, 500)
                        }
                        .setNegativeButton("取消", null)
                        .show()
                } else {
                    isLauncherIconEnabled = !isLauncherIconEnabled
                    SyncUtils.postDelayed({ this.updateMenuItems() }, 500)
                }
                true
            }
            R.id.menu_main_about -> {
                MaterialAlertDialogBuilder(this)
                    .setTitle("HeyMod")
                    .setMessage("一个 QQ 功能增强模块\nB站：https://b23.tv/CSMv35o")
                    .show()
                true
            }
            else -> {
                return super@MainActivity.onOptionsItemSelected(item)
            }
        }
        return true
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        super.onCreateOptionsMenu(menu)
        if (HostInfo.isInModuleProcess()) {
            menuInflater.inflate(R.menu.ouo_main_activity_menu, menu)
            updateMenuItems()
        }
        return true
    }

}