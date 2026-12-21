package com.sensei.aiultimate

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Button
import android.widget.EditText
import android.text.InputType
import android.graphics.Color
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class PocketTerminalActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("sensei_collector", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 13, 24)
        window.navigationBarColor = Color.rgb(9, 13, 24)
        render()
        val token = prefs.getString("collector_token", null).orEmpty()
        if (token.isBlank()) promptToken() else loadTerminal()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(9, 13, 24))
        }
        val header = TextView(this).apply {
            text = "SENSEI · POCKET OPTION"
            setTextColor(Color.WHITE)
            textSize = 17f
            setPadding(16, 16, 16, 10)
        }
        root.addView(header)
        status = TextView(this).apply {
            text = "Подготовка подключения…"
            setTextColor(Color.rgb(80, 210, 190))
            textSize = 13f
            setPadding(16, 4, 16, 10)
        }
        root.addView(status)
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
            keepScreenOn = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadsImagesAutomatically = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = false
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(
                SenseiCollectorBridge(this@PocketTerminalActivity) { message ->
                    runOnUiThread { status.text = message }
                },
                "SenseiNative"
            )
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (status.text.isNullOrBlank() || status.text.startsWith("Подготовка")) {
                        status.text = "Терминал загружен · ожидаю подтверждение авторизации Pocket Option"
                    }
                }
            }
        }
        RobotCommandRouter.attach(webView)
        root.addView(webView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val changeToken = Button(this).apply {
            text = "ИЗМЕНИТЬ ТОКЕН ПОДКЛЮЧЕНИЯ"
            setOnClickListener {
                prefs.edit().remove("collector_token").apply()
                promptToken()
            }
        }
        root.addView(changeToken, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val back = Button(this).apply {
            text = "НАЗАД В SENSEI"
            setOnClickListener { finish() }
        }
        root.addView(back, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        setContentView(root)
    }

    private fun promptToken() {
        val input = EditText(this).apply {
            hint = "COLLECTOR_INGEST_TOKEN из Cloudflare"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Подключение SENSEI MARKET")
            .setMessage("Токен хранится только на этом телефоне и используется для отправки нормализованных рыночных данных. Данные авторизации Pocket Option на сервер не отправляются.")
            .setView(input)
            .setCancelable(false)
            .setPositiveButton("СОХРАНИТЬ И ОТКРЫТЬ") { _, _ ->
                val token = input.text.toString().trim()
                if (token.isEmpty()) {
                    status.text = "Токен не введён. Перезапусти подключение."
                } else {
                    prefs.edit().putString("collector_token", token).apply()
                    loadTerminal()
                }
            }
            .setNegativeButton("НАЗАД") { _, _ -> finish() }
            .show()
    }

    private fun loadTerminal() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            status.text = "Обнови Android System WebView: требуется запуск скрипта до загрузки графика."
            return
        }

        val origins = setOf(
            "https://*.pocketoption.com", "https://pocketoption.com",
            "https://*.po.trade", "https://po.trade"
        )
        val originalRobotBridge = runCatching {
            assets.open("robot-dashboard/page-bridge.js").bufferedReader().use { it.readText() }
        }.getOrNull()
        val robotAdapter = runCatching {
            assets.open("robot-page-bridge-adapter.js").bufferedReader().use { it.readText() }
        }.getOrNull()

        if (!originalRobotBridge.isNullOrBlank() && !robotAdapter.isNullOrBlank()) {
            WebViewCompat.addDocumentStartJavaScript(webView, originalRobotBridge, origins)
            WebViewCompat.addDocumentStartJavaScript(webView, robotAdapter, origins)
            status.text = "Оригинальный page-bridge Robot установлен · ожидаю авторизацию и рыночные события"
        } else {
            val collector = runCatching {
                assets.open("pocket-collector.js").bufferedReader().use { it.readText() }
            }.getOrNull()
            if (collector.isNullOrBlank()) {
                status.text = "Не найден ни оригинальный page-bridge, ни резервный сборщик"
                return
            }
            WebViewCompat.addDocumentStartJavaScript(webView, collector, origins)
            status.text = "Резервный сборщик установлен · оригинальный page-bridge ещё не добавлен в APK"
        }
        webView.loadUrl("https://pocketoption.com/")
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            RobotCommandRouter.detach(webView)
            webView.removeJavascriptInterface("SenseiNative")
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }
}
