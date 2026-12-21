package com.sensei.aiultimate

import android.content.Context
import android.webkit.JavascriptInterface
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Shared local storage for the dashboard WebView and Pocket Option content world.
 * Values are JSON strings and remain on-device; no broker credentials are stored here.
 */
class SenseiSharedStorageBridge(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "sensei_robot_shared_storage", Context.MODE_PRIVATE
    )

    @JavascriptInterface
    fun getAll(area: String): String {
        val prefix = prefix(area)
        val result = JSONObject()
        preferences.all.forEach { (key, value) ->
            if (key.startsWith(prefix) && value is String) {
                runCatching { result.put(key.removePrefix(prefix), JSONTokener(value).nextValue()) }
                    .onFailure { result.put(key.removePrefix(prefix), value) }
            }
        }
        return result.toString()
    }

    @JavascriptInterface
    fun put(area: String, key: String, valueJson: String) {
        if (!validKey(key)) return
        val safeValue = valueJson.take(256_000)
        preferences.edit().putString(prefix(area) + key, safeValue).apply()
    }

    @JavascriptInterface
    fun remove(area: String, key: String) {
        if (!validKey(key)) return
        preferences.edit().remove(prefix(area) + key).apply()
    }

    @JavascriptInterface
    fun clear(area: String) {
        val prefix = prefix(area)
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith(prefix) }.forEach(editor::remove)
        editor.apply()
    }

    private fun prefix(area: String): String =
        "sensei.robot.shared." + if (area == "session") "session." else "local."

    private fun validKey(key: String): Boolean = key.isNotBlank() && key.length <= 256 && !key.contains("..")
}
