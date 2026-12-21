package com.sensei.aiultimate

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/**
 * Hosts the original extension dashboard and the Pocket Option page in separate
 * WebViews. The dashboard talks to the broker page only through the native router.
 */
class RobotDashboardActivity : Activity() {
    private lateinit var dashboard: WebView
    private lateinit var terminal: WebView
    private lateinit var status: TextView
    private lateinit var stage: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 13, 24)
        window.navigationBarColor = Color.rgb(9, 13, 24)
        buildLayout()
        loadDashboard()
        loadPocketTerminal()
    }

    private fun buildLayout() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(9, 13, 24))
        }
        val header = TextView(this).apply {
            text = "SENSEI · ROBOT EDITION"
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(16, 14, 16, 10)
        }
        root.addView(header)
        status = TextView(this).apply {
            text = "Подготовка Android-моста…"
            textSize = 12f
            setTextColor(Color.rgb(80, 210, 190))
            setPadding(16, 4, 16, 10)
        }
        root.addView(status)

        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        nav.addView(navButton("ПАНЕЛЬ") { showDashboard() }, weightedButton())
        nav.addView(navButton("POCKET OPTION") { showTerminal() }, weightedButton())
        nav.addView(navButton("СТРАТЕГИИ") {
            startActivity(android.content.Intent(this@RobotDashboardActivity, StrategyStudioActivity::class.java))
        }, weightedButton())
        root.addView(nav)

        stage = FrameLayout(this)
        dashboard = WebView(this).apply {
            configureWebView()
            addJavascriptInterface(SenseiSharedStorageBridge(this@RobotDashboardActivity), "SenseiStorage")
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        }
        terminal = WebView(this).apply {
            configureWebView()
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(
                SenseiCollectorBridge(this@RobotDashboardActivity) { message ->
                    runOnUiThread { status.text = message }
                },
                "SenseiNative"
            )
            addJavascriptInterface(
                RobotContentRuntimeBridge { requestId, resultJson ->
                    val id = org.json.JSONObject.quote(requestId)
                    val result = runCatching { org.json.JSONObject(resultJson).toString() }
                        .getOrElse { org.json.JSONObject().put("ok", false).put("error", "INVALID_NATIVE_RESPONSE").toString() }
                    runOnUiThread {
                        evaluateJavascript(
                            "window.postMessage({__SENSEI_CONTENT_RUNTIME__:'RESPONSE',id:$id,response:$result},'*');",
                            null
                        )
                    }
                },
                "SenseiContentNative"
            )
        }
        dashboard.addJavascriptInterface(
            SenseiDashboardNativeBridge { requestId, resultJson ->
                runOnUiThread {
                    val id = org.json.JSONObject.quote(requestId)
                    val result = org.json.JSONObject.quote(resultJson)
                    dashboard.evaluateJavascript(
                        "window.__SENSEI_DASHBOARD_RESULT__ && window.__SENSEI_DASHBOARD_RESULT__($id,$result);",
                        null
                    )
                }
            },
            "SenseiDashboardNative"
        )
        stage.addView(dashboard, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        stage.addView(terminal, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        terminal.visibility = View.GONE
        root.addView(stage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun WebView.configureWebView() {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadsImagesAutomatically = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.userAgentString = settings.userAgentString.replace("; wv", "")
        CookieManager.getInstance().setAcceptCookie(true)
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                if (message.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                    runOnUiThread {
                        status.text = "WebView JS: ${message.message().take(145)}"
                    }
                }
                return true
            }
        }
        webViewClient = object : WebViewClient() {
            override fun onReceivedError(
                view: WebView, request: android.webkit.WebResourceRequest,
                error: android.webkit.WebResourceError
            ) {
                if (request.isForMainFrame) {
                    runOnUiThread {
                        status.text = "Ошибка загрузки ${request.url.host}: ${error.description}".take(180)
                    }
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (view === terminal) RobotCommandRouter.replayStorageSnapshot()
                if (view === terminal && (
                    status.text.isNullOrBlank() ||
                    status.text.startsWith("Подготовка") ||
                    status.text.startsWith("Открываю")
                )) {
                    status.text = "Pocket Option открыт · ожидание авторизации и потока"
                }
            }
        }
    }

    private fun loadDashboard() {
        val html = runCatching {
            assets.open("robot-dashboard/dashboard.html").bufferedReader().use { it.readText() }
        }.getOrNull()
        if (html == null) {
            dashboard.loadDataWithBaseURL(
                "file:///android_asset/",
                """
                <!doctype html><html lang="ru"><meta name="viewport" content="width=device-width,initial-scale=1">
                <style>
                *{box-sizing:border-box}body{margin:0;background:#090d18;color:#edf4ff;font:16px Arial;padding:24px}
                .panel{max-width:620px;margin:12vh auto;background:#141c2c;border:1px solid #26364d;border-radius:20px;padding:24px}
                h1{font-size:22px;color:#50d2be}p{line-height:1.55;color:#bdc9dc}
                </style><div class="panel"><h1>SENSEI · ROBOT EDITION</h1>
                <p>Android-мост и локальное хранилище подготовлены. Оригинальная панель Pocket TRADE ROBOT ещё не включена в APK.</p>
                <p>После добавления исходных файлов здесь откроется оригинальный интерфейс со стилями, стратегиями и настройками.</p>
                </div></html>
                """.trimIndent(),
                "text/html", "UTF-8", null
            )
            status.text = "Хост панели готов · исходные dashboard-файлы ещё не включены"
            return
        }
        val bootstrap = """
            <script src="../robot-android-chrome-compat.js"></script>
            <script>
              window.addEventListener('load', function () {
                try {
                  window.SenseiDashboardNative?.syncStorageSnapshot(JSON.stringify({
                    local: JSON.parse(window.SenseiStorage.getAll('local') || '{}'),
                    session: JSON.parse(window.SenseiStorage.getAll('session') || '{}')
                  }));
                } catch (error) { console.warn('[SENSEI] initial storage sync failed', error); }
              });
            </script>
            <link rel="stylesheet" href="../robot-dashboard-mobile.css">
        """.trimIndent()
        // Inject compatibility first in the head, but append mobile CSS at the END
        // of the head so it wins over the original desktop dashboard styles.
        val headEnd = Regex("</head\\s*>", RegexOption.IGNORE_CASE).find(html)
        val patched = if (headEnd != null) {
            html.replaceRange(headEnd.range, bootstrap + headEnd.value)
        } else html + bootstrap
        dashboard.loadDataWithBaseURL(
            "file:///android_asset/robot-dashboard/",
            patched,
            "text/html",
            "UTF-8",
            null
        )
        status.text = "Оригинальная панель SENSEI загружена · Android runtime подключён"
    }

    private fun loadPocketTerminal() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            status.text = "WebView не поддерживает запуск моста до загрузки страницы"
            return
        }
        val origins = setOf(
            "https://*.pocketoption.com", "https://pocketoption.com",
            "https://*.po.trade", "https://po.trade"
        )
        val bridge = runCatching {
            assets.open("robot-dashboard/page-bridge.js").bufferedReader().use { it.readText() }
        }.getOrNull()
        val adapter = runCatching {
            assets.open("robot-page-bridge-adapter.js").bufferedReader().use { it.readText() }
        }.getOrNull()
        if (!bridge.isNullOrBlank() && !adapter.isNullOrBlank()) {
            // The original page bridge runs in the broker page world.
            WebViewCompat.addDocumentStartJavaScript(terminal, bridge, origins)
            WebViewCompat.addDocumentStartJavaScript(terminal, adapter, origins)

            val contentRuntime = runCatching {
                assets.open("robot-content-runtime.js").bufferedReader().use { it.readText() }
            }.getOrNull()
            val contentController = runCatching {
                assets.open("robot-dashboard/content.js").bufferedReader().use { it.readText() }
            }.getOrNull()
            val isolatedWorldSupported =
                WebViewFeature.isFeatureSupported(WebViewFeature.JS_INJECTION_IN_FRAME_AND_WORLD)
            if (isolatedWorldSupported && !contentRuntime.isNullOrBlank() && !contentController.isNullOrBlank()) {
                val world = WebViewCompat.getExecutionWorld(terminal, "SENSEI_CONTENT")
                WebViewCompat.addJavaScriptOnEvent(
                    terminal, contentRuntime, WebViewCompat.INJECTION_EVENT_DOCUMENT_START, origins, world
                )
                WebViewCompat.addJavaScriptOnEvent(
                    terminal, contentController, WebViewCompat.INJECTION_EVENT_DOCUMENT_START, origins, world
                )
                status.text = "Оригинальные page-bridge и content.js подключены · Android runtime активен"
            } else {
                status.text = when {
                    !isolatedWorldSupported -> "Page-bridge установлен · WebView не поддерживает отдельный мир content.js"
                    contentController.isNullOrBlank() -> "Page-bridge установлен · оригинальный content.js ещё не включён в APK"
                    else -> "Page-bridge установлен · runtime content.js не найден"
                }
            }
        } else {
            val fallback = runCatching {
                assets.open("pocket-collector.js").bufferedReader().use { it.readText() }
            }.getOrNull()
            if (!fallback.isNullOrBlank()) WebViewCompat.addDocumentStartJavaScript(terminal, fallback, origins)
            status.text = "Ожидаю включения оригинального page-bridge в APK"
        }
        RobotCommandRouter.attach(terminal)
        terminal.loadUrl("https://pocketoption.com/")
    }

    private fun showDashboard() {
        dashboard.visibility = View.VISIBLE
        terminal.visibility = View.GONE
    }

    private fun showTerminal() {
        dashboard.visibility = View.GONE
        terminal.visibility = View.VISIBLE
    }

    private fun navButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun weightedButton() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    override fun onDestroy() {
        if (::terminal.isInitialized) {
            RobotCommandRouter.detach(terminal)
            terminal.removeJavascriptInterface("SenseiNative")
            terminal.removeJavascriptInterface("SenseiContentNative")
            terminal.stopLoading()
            terminal.destroy()
        }
        if (::dashboard.isInitialized) {
            dashboard.removeJavascriptInterface("SenseiDashboardNative")
            dashboard.stopLoading()
            dashboard.destroy()
        }
        super.onDestroy()
    }
}
