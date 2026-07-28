package moe.ono.hooks.item.entertainment

import android.R
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.icu.util.Calendar
import android.net.Uri
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import moe.ono.utils.HostInfo
import moe.ono.utils.QQInterfaces
import moe.ono.utils.ConfigManager
import moe.ono.constants.Constants
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._core.annotation.HookItem
import moe.ono.utils.Toasts
import moe.ono.hooks.item.developer.GetCookie
import moe.ono.ui.CommonContextWrapper
import moe.ono.utils.Logger
import moe.ono.utils.SyncUtils
import moe.ono.utils.Utils
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate

@HookItem(description = "QQ 空间每日发送\n* 重启生效", path = "娱乐功能/QQ 空间每日发送")
class QZoneDailySend : BaseClickableFunctionHookItem() {

    // 如果父类没有 configIsEnable 方法，使用这个方法
    override fun configIsEnable(): Boolean {
        return ConfigManager.dGetBoolean(Constants.PrekClickableXXX + path, false)
    }

    fun send() {
        val mode = ConfigManager.dGetInt("setting_cfg_value_qzone_daily_send_mode", 0)
        val content = ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_content", "")

        if (mode == 0) {
            val lines = content.split("\n")
            if (lines.isNotEmpty()) {
                sendReq(lines.random())
            }
        } else {
            val request = Request.Builder().url(content).get().build()
            OkHttpClient().newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Logger.e(e)
                    SyncUtils.runOnUiThread {
                        Toast.makeText(HostInfo.getHostInfo().application, "[QZoneDailySend] API 请求失败", Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    val respStr = response.body?.string() ?: ""
                    val jsonPath = ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_json_path", "")
                    
                    val textToSend = try {
                        Utils.deepGet(JSONObject(respStr), jsonPath, "谁来告诉我我的一言接口坏了") as? String ?: respStr
                    } catch (e: JSONException) {
                        respStr
                    }
                    sendReq(textToSend)
                }
            })
        }
    }

    fun sendReq(str: String) {
        try {
            val okHttpClient = OkHttpClient()
            val cookie = GetCookie.getCookieByDomain("qzone.qq.com").toString()
            val bkn = GetCookie.getBknByCookie(cookie)
            val account = QQInterfaces.getApp().account
            val url = "https://user.qzone.qq.com/proxy/domain/taotao.qzone.qq.com/cgi-bin/emotion_cgi_publish_v6?&g_tk=$bkn"

            val headers = mapOf(
                "sec-ch-ua-platform" to "\"Windows\"",
                "user-agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36",
                "sec-ch-ua" to "\"Chromium\";v=\"142\", \"Google Chrome\";v=\"142\", \"Not_A Brand\";v=\"99\"",
                "content-type" to "application/x-www-form-urlencoded;charset=UTF-8",
                "sec-ch-ua-mobile" to "?0",
                "accept" to "*/*",
                "origin" to "https://user.qzone.qq.com",
                "sec-fetch-site" to "same-origin",
                "sec-fetch-mode" to "cors",
                "sec-fetch-dest" to "empty",
                "referer" to "https://user.qzone.qq.com/$account",
                "accept-encoding" to "gzip, deflate, br, zstd",
                "accept-language" to "zh-CN,zh;q=0.9,en;q=0.8",
                "sec-gpc" to "1",
                "priority" to "u=1, i"
            )

            var finalContent = str
            if (ConfigManager.dGetBoolean("setting_cfg_value_qzone_daily_send_enable_prefix")) {
                finalContent = ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_prefix", "") + finalContent
            }
            if (ConfigManager.dGetBoolean("setting_cfg_value_qzone_daily_send_enable_tail")) {
                finalContent += ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_tail", "")
            }

            val bodyText = """
                syn_tweet_verson=1&paramstr=1&pic_template=&richtype=&richval=&special_url=&subrichtype=&who=1&con=${Uri.encode(finalContent)}&feedversion=1&ver=1&ugc_right=1&to_sign=0&hostuin=$account&code_version=1&format=fs&qzreferrer=https%3A%2F%2Fuser.qzone.qq.com%2F$account
            """.trimIndent()

            val requestBody = bodyText.toRequestBody("application/x-www-form-urlencoded;charset=UTF-8".toMediaType())

            val builder = Request.Builder()
                .url(url)
                .post(requestBody)
                .addHeader("cookie", cookie)

            headers.forEach { (key, value) ->
                builder.addHeader(key, value)
            }

            okHttpClient.newCall(builder.build()).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    Logger.e(e)
                    SyncUtils.runOnUiThread {
                        Toast.makeText(HostInfo.getHostInfo().application, "[QZoneDailySend] 发送失败", Toast.LENGTH_SHORT).show()
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_last_send_time", System.currentTimeMillis().toString())
                    SyncUtils.runOnUiThread {
                        Toast.makeText(HostInfo.getHostInfo().application, "[QZoneDailySend] 发送成功", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        } catch (e: Exception) {
            Logger.e(e)
            SyncUtils.runOnUiThread {
                Toast.makeText(HostInfo.getHostInfo().application, "[QZoneDailySend] 发送异常: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun entry(classLoader: ClassLoader) {
        if (!configIsEnable()) return

        val application: Application = HostInfo.getHostInfo().application
        val intentFilter = IntentFilter(Intent.ACTION_TIME_TICK)

        application.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (!this@QZoneDailySend.configIsEnable()) return

                val lastSendTime = ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_last_send_time", "0").toLongOrNull() ?: 0L
                val targetHour = ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_hour", "0").toIntOrNull() ?: 0
                val targetMin = ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_min", "0").toIntOrNull() ?: 0

                val now = LocalDate.now()
                val targetMillis = customTimeToMillis(now.year, now.monthValue, now.dayOfMonth, targetHour, targetMin, 0)
                val prevDayTargetMillis = targetMillis - 86400000L
                val currentTimeMillis = System.currentTimeMillis()

                if ((lastSendTime < prevDayTargetMillis && currentTimeMillis >= targetMillis) ||
                    (lastSendTime + 1 <= targetMillis && targetMillis <= currentTimeMillis)) {
                    send()
                }

                val calendar = Calendar.getInstance()
                val currentHour = calendar.get(Calendar.HOUR_OF_DAY)
                val currentMin = calendar.get(Calendar.MINUTE)
                if (currentHour == targetHour && currentMin == targetMin) {
                    send()
                }
            }

            private fun customTimeToMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Long {
                val calendar = Calendar.getInstance().apply {
                    set(year, month - 1, day, hour, minute, second)
                    set(Calendar.MILLISECOND, 0)
                }
                return calendar.timeInMillis
            }
        }, intentFilter)
    }

    override fun onClick(context: Context?) {
        if (context == null) return

        val appCompatContext = CommonContextWrapper.createAppCompatContext(context)
        val dialogBuilder = MaterialAlertDialogBuilder(appCompatContext).apply {
            setTitle("QQ 空间每日发送")
        }

        val cbEnable = MaterialCheckBox(appCompatContext).apply {
            text = "启用"
            isChecked = this@QZoneDailySend.configIsEnable()
        }

        val etHour = EditText(appCompatContext).apply {
            hint = "何时发送(0 - 23)"
            setText(ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_hour", ""))
        }

        val etMin = EditText(appCompatContext).apply {
            hint = "何分发送(0 - 59)"
            setText(ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_min", ""))
        }

        val contentHints = listOf("请输入随机发送文本(一行一个)", "请输入每日一言 API")
        val currentMode = ConfigManager.dGetInt("setting_cfg_value_qzone_daily_send_mode", 0)

        val etContent = EditText(appCompatContext).apply {
            hint = contentHints.getOrElse(currentMode) { contentHints[0] }
            setText(ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_content", ""))
        }

        val etJsonPath = EditText(appCompatContext).apply {
            hint = "如果一言接口返回的是 JSON 在这里填路径 (如: 填 content 对应的是 {\"content\": \"内容\"} data.content 对应的是 {\"data\":{\"content\":\"内容\"}})"
            setText(ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_json_path", ""))
        }

        val modeOptions = listOf("本地随机文本", "每日一言 API")
        val actvMode = AutoCompleteTextView(appCompatContext).apply {
            isFocusable = false
            isCursorVisible = false
            isLongClickable = false
            keyListener = null
            inputType = 0
            setTextIsSelectable(false)
            setCompoundDrawablesWithIntrinsicBounds(0, 0, com.google.android.material.R.drawable.mtrl_dropdown_arrow, 0)
            compoundDrawablePadding = 16
            setAdapter(ArrayAdapter(appCompatContext, R.layout.simple_list_item_1, modeOptions))
            setText(modeOptions.getOrElse(currentMode) { modeOptions[0] }, false)

            setOnClickListener { showDropDown() }
            onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
                ConfigManager.dPutInt("setting_cfg_value_qzone_daily_send_mode", position)
                etContent.hint = contentHints.getOrElse(position) { contentHints[0] }
            }
        }

        val tvModeTitle = TextView(appCompatContext).apply {
            text = "选择内容获取模式"
            textSize = 15.0f
            setPadding(0, 24, 0, 8)
        }

        val etPrefix = EditText(appCompatContext).apply {
            hint = "前缀"
            setText(ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_prefix", ""))
        }

        val etTail = EditText(appCompatContext).apply {
            hint = "小尾巴"
            setText(ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_tail", ""))
        }

        val etImageUrl = EditText(appCompatContext).apply {
            hint = "图片地址"
            setText(ConfigManager.dGetString("setting_cfg_value_qzone_daily_send_image_url", ""))
        }

        val cbPrefix = MaterialCheckBox(appCompatContext).apply {
            text = "是否启用前缀"
            isChecked = ConfigManager.dGetBoolean("setting_cfg_value_qzone_daily_send_enable_prefix")
            setOnCheckedChangeListener { _, isChecked ->
                ConfigManager.dPutBoolean("setting_cfg_value_qzone_daily_send_enable_prefix", isChecked)
            }
        }

        val cbTail = MaterialCheckBox(appCompatContext).apply {
            text = "是否启用小尾巴"
            isChecked = ConfigManager.dGetBoolean("setting_cfg_value_qzone_daily_send_enable_tail")
            setOnCheckedChangeListener { _, isChecked ->
                ConfigManager.dPutBoolean("setting_cfg_value_qzone_daily_send_enable_tail", isChecked)
            }
        }

        val cbImage = MaterialCheckBox(appCompatContext).apply {
            text = "是否携带图片"
            isChecked = ConfigManager.dGetBoolean("setting_cfg_value_qzone_daily_send_enable_image")
            setOnCheckedChangeListener { _, isChecked ->
                ConfigManager.dPutBoolean("setting_cfg_value_qzone_daily_send_enable_image", isChecked)
            }
        }

        val layout = LinearLayout(appCompatContext).apply {
            orientation = LinearLayout.VERTICAL
            addView(cbEnable)
            addView(etHour)
            addView(etMin)
            addView(tvModeTitle)
            addView(actvMode)
            addView(etContent)
            addView(etJsonPath)
            addView(cbPrefix)
            addView(etPrefix)
            addView(cbTail)
            addView(etTail)
            addView(cbImage)
            addView(etImageUrl)
        }

        val scrollView = ScrollView(appCompatContext).apply {
            addView(layout)
        }

        dialogBuilder.setView(scrollView)

        dialogBuilder.setPositiveButton("保存") { _, _ ->
            val hourStr = etHour.text.toString()
            val minStr = etMin.text.toString()
            val contentStr = etContent.text.toString()
            val imgUrlStr = etImageUrl.text.toString()

            val hour = hourStr.toIntOrNull()
            if (hourStr.isEmpty() || hour == null || hour !in 0..23) {
                Toasts.error(appCompatContext, "何时发送必须在 0 - 23")
                return@setPositiveButton
            }

            val min = minStr.toIntOrNull()
            if (minStr.isEmpty() || min == null || min !in 0..59) {
                Toasts.error(appCompatContext, "何分发送必须在 0 - 59")
                return@setPositiveButton
            }

            if (contentStr.isEmpty()) {
                Toasts.error(appCompatContext, "请输入内容或接口")
                return@setPositiveButton
            }

            if (ConfigManager.dGetBoolean("setting_cfg_value_qzone_daily_send_enable_image") && imgUrlStr.isEmpty()) {
                Toasts.error(appCompatContext, "请输入图片地址")
                return@setPositiveButton
            }

            ConfigManager.dPutBoolean(Constants.PrekClickableXXX + path, cbEnable.isChecked)
            ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_hour", hourStr)
            ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_min", minStr)
            ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_content", contentStr)
            ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_json_path", etJsonPath.text.toString())
            ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_prefix", etPrefix.text.toString())
            ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_tail", etTail.text.toString())
            ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_image_url", imgUrlStr)

            Toasts.success(dialogBuilder.context, "保存成功, 重启生效")
        }

        dialogBuilder.setNegativeButton("取消") { dialog, _ ->
            dialog.dismiss()
        }

        dialogBuilder.setNeutralButton("开发者选项") { _, _ ->
            MaterialAlertDialogBuilder(appCompatContext).apply {
                setTitle("开发者选项")
                setMessage("What do u want to do?")
                setPositiveButton("send now") { _, _ ->
                    send()
                }
                setNeutralButton("clear last send time") { _, _ ->
                    ConfigManager.dPutString("setting_cfg_value_qzone_daily_send_last_send_time", "0")
                }
                show()
            }
        }

        dialogBuilder.show()
    }
}