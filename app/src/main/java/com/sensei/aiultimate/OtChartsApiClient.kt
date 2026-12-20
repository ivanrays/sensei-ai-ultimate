package com.sensei.aiultimate

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

/**
 * Read-only OTCharts REST client.
 * The API key is supplied at runtime and is never persisted or logged.
 */
class OtChartsApiClient {
    fun fetchCandles(
        apiKey: String,
        symbol: String,
        timeframeSeconds: Int,
        limit: Int = 120
    ): List<Candle> {
        require(apiKey.startsWith("otc_live_")) { "Проверь API-ключ OTCharts: он должен начинаться с otc_live_" }
        require(symbol.matches(Regex("[A-Za-z0-9_#-]{3,40}"))) { "Некорректный символ инструмента" }
        require(timeframeSeconds in setOf(60, 180, 300, 900)) { "Поддерживаются таймфреймы 1м, 3м, 5м и 15м" }
        require(limit in 40..500) { "Количество свечей должно быть от 40 до 500" }

        val encodedSymbol = URLEncoder.encode(symbol, "UTF-8")
        val url = URL(
            "https://otcharts.com/v1/candles?venue=otc&symbol=$encodedSymbol" +
                "&tf=$timeframeSeconds&limit=$limit"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "SENSEI-AI-ULTIMATE/0.2")
        }

        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = try {
                    val json = JSONObject(body)
                    json.optString("message").ifBlank { json.optString("error") }
                } catch (_: Exception) { "" }
                throw IllegalStateException(
                    when (status) {
                        401, 403 -> "OTCharts отклонил API-ключ или тариф не открывает Pocket Option OTC. $detail".trim()
                        429 -> "Лимит запросов OTCharts исчерпан. $detail".trim()
                        404 -> "Инструмент не найден в каталоге OTCharts. $detail".trim()
                        else -> "Ошибка OTCharts HTTP $status. $detail".trim()
                    }
                )
            }

            val json = JSONObject(body)
            if (json.has("open") && !json.isNull("open") && !json.optBoolean("open", true)) {
                throw IllegalStateException("Эта пара сейчас закрыта брокером. Не анализирую закрытый инструмент.")
            }
            val array = json.optJSONArray("candles")
                ?: throw IllegalStateException("OTCharts вернул ответ без массива candles")
            val candles = buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    if (!item.has("open") || !item.has("high") || !item.has("low") ||
                        !item.has("close") || !item.has("time")) continue
                    val candle = Candle(
                        open = item.optDouble("open", Double.NaN),
                        high = item.optDouble("high", Double.NaN),
                        low = item.optDouble("low", Double.NaN),
                        close = item.optDouble("close", Double.NaN),
                        timestamp = item.optLong("time", 0L)
                    )
                    if (candle.isValid() && candle.timestamp > 0L) add(candle)
                }
            }.sortedBy { it.timestamp }

            // Pocket Option candle timestamps use its clock (UTC+2). Exclude
            // the still-forming bar so a changing candle cannot drive the signal.
            val brokerNow = System.currentTimeMillis() / 1000L + 7_200L
            val closedCandles = candles.filter { it.timestamp + timeframeSeconds <= brokerNow }

            if (closedCandles.size < 40) {
                throw IllegalStateException(
                    "Получено только ${closedCandles.size} закрытых корректных свечей. Для оценки нужно минимум 40."
                )
            }
            return closedCandles
        } finally {
            connection.disconnect()
        }
    }
}
