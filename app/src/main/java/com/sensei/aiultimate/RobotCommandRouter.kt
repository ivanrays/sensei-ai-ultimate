package com.sensei.aiultimate

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Routes dashboard commands to the Pocket Option page WebView. */
object RobotCommandRouter {
    private val main = Handler(Looper.getMainLooper())
    private val sequence = AtomicLong(0)
    private val pending = ConcurrentHashMap<String, (String) -> Unit>()
    @Volatile private var terminalRef: WeakReference<WebView>? = null

    fun attach(webView: WebView) { terminalRef = WeakReference(webView) }

    fun detach(webView: WebView) {
        if (terminalRef?.get() === webView) terminalRef = null
    }

    fun complete(requestId: String, resultJson: String) {
        val callback = pending.remove(requestId) ?: return
        main.post { callback(resultJson) }
    }


    /** Dispatches a Chrome-extension-style message to the isolated content world. */
    fun dispatchContentMessage(messageJson: String, callback: (String) -> Unit) {
        main.post {
            val terminal = terminalRef?.get()
            if (terminal == null) {
                callback(JSONObject().put("ok", false).put("error", "POCKET_WEBVIEW_NOT_ATTACHED").toString())
                return@post
            }
            val requestId = "sensei-content-" + sequence.incrementAndGet()
            val message = runCatching { JSONObject(messageJson) }.getOrElse { JSONObject() }
            pending[requestId] = callback
            main.postDelayed({
                val expired = pending.remove(requestId)
                expired?.invoke(JSONObject().put("ok", false).put("error", "CONTENT_MESSAGE_TIMEOUT").toString())
            }, 17000L)
            val expression = """
                (function() {
                  try {
                    window.postMessage({
                      __SENSEI_CONTENT_RUNTIME__: 'DISPATCH',
                      id: ${JSONObject.quote(requestId)},
                      message: $message
                    }, '*');
                  } catch (error) {
                    window.SenseiContentNative.postContentResponse(
                      ${JSONObject.quote(requestId)},
                      JSON.stringify({ok:false,error:String(error && error.message || error)})
                    );
                  }
                })();
            """.trimIndent()
            terminal.evaluateJavascript(expression, null)
        }
    }

    fun command(command: String, payloadJson: String, callback: (String) -> Unit) {
        main.post {
            val terminal = terminalRef?.get()
            if (terminal == null) {
                callback(JSONObject().put("ok", false).put("error", "POCKET_WEBVIEW_NOT_ATTACHED").toString())
                return@post
            }
            val requestId = "sensei-dashboard-" + sequence.incrementAndGet()
            val payload = runCatching { JSONObject(payloadJson) }.getOrElse { JSONObject() }
            pending[requestId] = callback
            main.postDelayed({
                val expired = pending.remove(requestId)
                expired?.invoke(JSONObject().put("ok", false).put("error", "PAGE_BRIDGE_TIMEOUT").toString())
            }, 17000L)
            val expression = """
                (function() {
                  try {
                    if (!window.SenseiRobot || typeof window.SenseiRobot.command !== 'function') {
                      window.SenseiNative.postDashboardCommandResult(${JSONObject.quote(requestId)}, JSON.stringify({ok:false,error:'PAGE_BRIDGE_NOT_READY'}));
                      return;
                    }
                    window.SenseiRobot.command(${JSONObject.quote(command)}, $payload)
                      .then(function(result) {
                        window.SenseiNative.postDashboardCommandResult(${JSONObject.quote(requestId)}, JSON.stringify(result || {ok:true}));
                      })
                      .catch(function(error) {
                        window.SenseiNative.postDashboardCommandResult(${JSONObject.quote(requestId)}, JSON.stringify({ok:false,error:String(error && error.message || error)}));
                      });
                  } catch (error) {
                    window.SenseiNative.postDashboardCommandResult(${JSONObject.quote(requestId)}, JSON.stringify({ok:false,error:String(error && error.message || error)}));
                  }
                })();
            """.trimIndent()
            terminal.evaluateJavascript(expression, null)
        }
    }
}
