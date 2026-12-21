package com.sensei.aiultimate

import android.webkit.JavascriptInterface
import org.json.JSONObject

/**
 * Narrow message boundary for the original isolated-world content controller.
 * Only explicit broker-page commands are forwarded. No cookies, auth payloads,
 * session tokens, or vendor server credentials cross this boundary.
 */
class RobotContentRuntimeBridge(
    private val dispatchResult: (String, String) -> Unit
) {
    @JavascriptInterface
    fun postContentResponse(requestId: String, responseJson: String) {
        RobotCommandRouter.complete(requestId.take(100), responseJson.take(20000))
    }

    @JavascriptInterface
    fun postContentMessage(messageJson: String, requestId: String) {
        val message = runCatching { JSONObject(messageJson) }.getOrElse { JSONObject() }
        val type = message.optString("type")
        val id = requestId.take(100)
        when (type) {
            "PO_CONNECT" -> route("CONNECT", message.optJSONObject("payload") ?: JSONObject(), id)
            "PO_DISCONNECT" -> route("DISCONNECT", JSONObject(), id)
            "PO_SUBSCRIBE" -> route("SUBSCRIBE", message.optJSONObject("payload") ?: JSONObject(), id)
            "PO_HISTORY" -> route("HISTORY", message.optJSONObject("payload") ?: JSONObject(), id)
            "PO_TRADE" -> {
                // Deliberately blocked until SENSEI-owned authorization and DEMO reconciliation exist.
                respond(id, JSONObject().put("ok", false).put("disabled", true)
                    .put("error", "AUTO_TRADE_NOT_ENABLED: SENSEI trade gate and DEMO verification are not complete"))
            }
            "PO_GET_STATE", "PO_GET_LAST_STATE" -> route("GET_STATE", JSONObject(), id)
            "PO_GET_ACCESS_STATE" -> respond(id, JSONObject().put("ok", true)
                .put("access", JSONObject().put("tier", "FREE").put("premium", false).put("authenticated", false).put("localOnly", true))
                .put("entitlement", JSONObject()
                    .put("tier", "FREE").put("premium", false).put("maxAssets", 3)
                    .put("features", JSONObject()
                        .put("strategyBuilder", true).put("strategyTester", false).put("autoTrading", false)))
                .put("limits", JSONObject().put("maxAssets", 3).put("autoTrading", false)).put("localOnly", true))
            "PO_FIND_TAB", "PO_ENSURE_TAB_BRIDGE", "PO_FOCUS_TAB" ->
                respond(id, JSONObject().put("ok", true).put("tabId", 1).put("platform", "android-webview"))
            "PO_RELOAD_TAB" -> respond(id, JSONObject().put("ok", false).put("error", "RELOAD_REQUIRES_USER_ACTION"))
            else -> respond(id, JSONObject().put("ok", false).put("disabled", true)
                .put("error", "ANDROID_MESSAGE_NOT_PORTED").put("type", type.take(100)))
        }
    }

    private fun route(command: String, payload: JSONObject, requestId: String) {
        RobotCommandRouter.command(command, payload.toString()) { result ->
            dispatchResult(requestId, result)
        }
    }

    private fun respond(requestId: String, result: JSONObject) {
        dispatchResult(requestId, result.toString())
    }
}
