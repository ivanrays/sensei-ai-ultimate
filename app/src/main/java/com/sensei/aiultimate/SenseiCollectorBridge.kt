package com.sensei.aiultimate

import android.content.Context
import android.webkit.JavascriptInterface
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class SenseiCollectorBridge(
    context: Context,
    private val statusCallback: (String) -> Unit
) {
    private val appContext = context.applicationContext

    @JavascriptInterface
    fun postTicks(json: String) {
        CollectorUploader.enqueue(appContext, json)
    }

    @JavascriptInterface
    fun postStatus(message: String) {
        val safe = message.take(180)
        appContext.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
            .edit().putString("last_status", safe).apply()
        statusCallback(safe)
    }
}

object CollectorUploader {
    private const val ENDPOINT = "https://sensei-market.ivanrayspocket.workers.dev/api/internal/ticks"
    private val executor = Executors.newSingleThreadExecutor()

    fun enqueue(context: Context, json: String) {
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
                        if (code !in 200..299) break
                    } finally {
                        connection.disconnect()
                    }
                    offset = end
                }
            } catch (error: Exception) {
                app.getSharedPreferences("sensei_collector", Context.MODE_PRIVATE)
                    .edit().putString("last_upload", "Ошибка отправки: ${error.message}".take(160)).apply()
            }
        }
    }
}