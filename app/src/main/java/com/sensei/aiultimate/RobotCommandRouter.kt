package com.sensei.aiultimate

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.json.JSONObject
import java.lang.ref.WeakReference

/** Routes dashboard commands to the Pocket Option page WebView. */
object RobotCommandRouter {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var terminalRef: WeakReference<WebView>? = null

    fun attach(webView: WebView) { terminalRef = WeakReference(webView) }

    fun detach(webView: WebView) {
        if (terminalRef?.get() === webView) terminalRef = null
    }

    fun command(command: String, payloadJson: String, callback: (String) -> Unit) {
        main.post {
            val terminal = terminalRef?.get()
            if (terminal == null) {
                callback(JSONObject().put("ok", false).put("error", "POCKET_WEBVIEW_NOT_ATTACHED").toString())
                return@post
            }
            val safePayload = runCatching { JSONObject(payloadJson) }.getOrElse { JSONObject() }
            val expression = """
                (async function() {
                  try {
                    if (!window.SenseiRobot || typeof window.SenseiRobot.command !== 'function') {
                      return {ok:false,error:'PAGE_BRIDGE_NOT_READY'};
                    }
                    return await window.SenseiRobot.command(\${JSONObject.quote(command)}, \${safePayload});
                  } catch (e) {
                    return {ok:false,error:String(e && e.message || e)};
                  }
                })()
            """.trimIndent()
            terminal.evaluateJavascript(expression) { result ->
                val decoded = result?.takeIf { it != "null" } ?: """{"ok":false,"error":"EMPTY_PAGE_BRIDGE_RESPONSE"}"""
                callback(decoded)
            }
        }
    }
}
