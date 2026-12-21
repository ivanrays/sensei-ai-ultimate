package com.sensei.aiultimate

import android.content.Context
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.LinkedHashSet
import java.util.concurrent.Executors

class SenseiCollectorBridge(
    context: Context,
    private val statusCallback: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val sentRobotTicks = Collections.synchronizedSet(LinkedHashSet<String>())

    @JavascriptInterface
    fun postTicks(json: String) {
        CollectorUploader.enqueue(appContext, json, statusCallback)
    }

    @JavascriptInterface
    fun postStatus(message: String) {
        saveStatus(message)
    }

    /**
     * Receives only public market/account state emitted by the local page bridge.
     * Pocket Option auth payloads, cookies and session tokens are never accepted here.
     */
    @JavascriptInterface
    fun postRobotEvent(json: String) {
        try {
            val event = JSONObject(json)
            when (event.optString("type")) {
                "PAGE_STATE" -> {
                    val state = event.optJSONObject("state") ?: return
                    val login = state.optJSONObject("login")
                    val connection = state.optJSONObject("connection")
                    val authenticated = login?.optBoolean("authenticated", false) == true
                    val connected = connection?.optBoolean("connected", false) == true
                    val reconnecting = connection?.optBoolean("reconnecting", false) == true
                    val message = when {
                        authenticated && connected -> "Pocket Option подтвердил авторизацию · торговый поток подключён"
                        authenticated -> "Pocket Option подтвердил авторизацию · подключаю торговый поток"
                        reconnecting -> "Мост Robot активен · ожидаю подтверждение авторизации Pocket Option"
                        else -> "Мост Robot установлен · ожидаю авторизацию Pocket Option"
                    }
                    saveStatus(message)
                    appContext.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
                        .edit().putString("robot_page_state", state.toString()).apply()
                }
                "PAGE_MARKET_DATA" -> forwardRobotTicks(event.optJSONObject("snapshot"))
            }
        } catch (error: Exception) {
            saveStatus("Ошибка чтения события Robot: ${error.message}".take(170))
        }
    }

    @JavascriptInterface
    fun postDashboardCommandResult(requestId: String, resultJson: String) {
        RobotCommandRouter.complete(requestId.take(100), resultJson.take(20000))
    }

    private fun forwardRobotTicks(snapshot: JSONObject?) {
        if (snapshot == null) return
        val asset = snapshot.optString("asset").trim().uppercase()
        val ticks = snapshot.optJSONArray("recentTicks") ?: return
        val batch = JSONArray()
        for (i in 0 until ticks.length()) {
            val tick = ticks.optJSONObject(i) ?: continue
            val symbol = tick.optString("asset", asset).trim().uppercase()
            val rawTime = tick.optLong("time", 0L)
            val timestampMs = when {
                rawTime <= 0L -> 0L
                rawTime < 10_000_000_000L -> rawTime * 1000L
                rawTime > 10_000_000_000_000L -> rawTime / 1000L
                else -> rawTime
            }
            val price = tick.optDouble("price", Double.NaN)
            if (symbol.isBlank() || timestampMs <= 0L || !price.isFinite() || price <= 0.0) continue
            val key = "$symbol|$timestampMs|$price"
            if (!sentRobotTicks.add(key)) continue
            val source = tick.optString("source", "pocket-option-live")
                .takeIf { it.isNotBlank() && it != "null" } ?: "pocket-option-live"
            batch.put(JSONObject().apply {
                put("symbol", symbol)
                put("timestamp", timestampMs)
                put("price", price)
                put("volume", 0)
                put("source", source)
            })
        }
        while (sentRobotTicks.size > 12000) {
            synchronized(sentRobotTicks) {
                val iterator = sentRobotTicks.iterator()
                if (iterator.hasNext()) { iterator.next(); iterator.remove() }
            }
        }
        if (batch.length() > 0) {
            CollectorUploader.enqueue(appContext, batch.toString(), statusCallback)
            appContext.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
                .edit().putLong("robot_last_market_event", System.currentTimeMillis()).apply()
        }
    }

    private fun saveStatus(message: String) {
        val safe = message.take(180)
        appContext.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
            .edit().putString("last_status", safe).apply()
        statusCallback(safe)
    }
}

object CollectorUploader {
    private const val ENDPOINT = "https://sensei-market.ivanrayspocket.workers.dev/api/internal/ticks"
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var lastUiStatusAt = 0L

    fun enqueue(context: Context, json: String, statusCallback: (String) -> Unit) {
        val app = context.applicationContext
        executor.execute {
            val token = app.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
                .getString("collector_token", null)?.trim().orEmpty()
            if (token.isEmpty()) return@execute
            try {
                val input = JSONArray(json)
                var offset = 0
                while (offset < input.length()) {
                    val batch = JSONArray()
                    val end = minOf(offset + 120, input.length())
                    for (i in offset until end) batch.put(input.getJSONObject(i))
                    val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 8000
                        readTimeout = 8000
                        doOutput = true
                        setRequestProperty("Authorization", "Bearer $token")
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        setRequestProperty("Cache-Control", "no-store")
                    }
                    try {
                        connection.outputStream.use {
                            it.write(batch.toString().toByteArray(Charsets.UTF_8))
                        }
                        val code = connection.responseCode
                        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                            ?.bufferedReader()?.use { it.readText() }.orEmpty()
                        app.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
                            .edit().putString("last_upload", "HTTP $code · ${body.take(120)}").apply()
                        val now = System.currentTimeMillis()
                        if (code !in 200..299 || now - lastUiStatusAt >= 5000L) {
                            lastUiStatusAt = now
                            val message = when (code) {
                                in 200..299 -> "SENSEI MARKET принял пакет котировок"
                                401 -> "HTTP 401 — проверь COLLECTOR_INGEST_TOKEN"
                                400 -> "HTTP 400 — сервер отклонил формат данных"
                                else -> "Ошибка отправки котировок: HTTP $code"
                            }
                            statusCallback(message)
                        }
                        if (code !in 200..299) break
                    } finally {
                        connection.disconnect()
                    }
                    offset = end
                }
            } catch (error: Exception) {
                val message = "Ошибка отправки: ${error.message}".take(160)
                app.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
                    .edit().putString("last_upload", message).apply()
                statusCallback(message)
            }
        }
    }
}
