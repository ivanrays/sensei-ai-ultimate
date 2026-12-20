package com.sensei.aiultimate

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.text.InputType
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Color

class MainActivity : Activity() {
    private val captureRequest = 4101
    private lateinit var status: TextView
    private lateinit var signalStatus: TextView
    private lateinit var apiKeyInput: EditText
    private lateinit var symbolInput: EditText
    private lateinit var timeframeInput: Spinner
    private var receiverRegistered = false

    private val diagnosticsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val message = intent?.getStringExtra(ScreenCaptureService.EXTRA_DIAGNOSTIC_MESSAGE)
            if (!message.isNullOrBlank() && ::status.isInitialized) {
                status.text = "АНАЛИЗ КАДРА: $message"
                if (message.contains("СИГНАЛ:")) updateSignalCard(message, System.currentTimeMillis())
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(9, 13, 24)
        window.navigationBarColor = Color.rgb(9, 13, 24)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4102)
        }
        render()
    }

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("sensei_diagnostics", MODE_PRIVATE)
        val saved = prefs.getString("latest_message", null)
        val savedAt = prefs.getLong("latest_time", 0L)
        if (!saved.isNullOrBlank()) {
            val ageSeconds = ((System.currentTimeMillis() - savedAt).coerceAtLeast(0L) / 1000L)
            status.text = "ПОСЛЕДНЯЯ ДИАГНОСТИКА (${ageSeconds} сек. назад): $saved"
        }
        val savedSignal = prefs.getString("latest_signal", null)
        val signalAt = prefs.getLong("latest_signal_time", 0L)
        if (!savedSignal.isNullOrBlank() && signalAt > 0L) {
            updateSignalCard(savedSignal, signalAt)
        } else {
            showNoTrade("NO TRADE — подключи захват и нажми «АНАЛИЗИРОВАТЬ СКРИНШОТ»")
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(ScreenCaptureService.ACTION_FRAME_DIAGNOSTICS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(diagnosticsReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(diagnosticsReceiver, filter)
        }
        receiverRegistered = true
    }

    override fun onStop() {
        if (receiverRegistered) {
            unregisterReceiver(diagnosticsReceiver)
            receiverRegistered = false
        }
        super.onStop()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 34, 24, 24)
            setBackgroundColor(Color.rgb(9, 13, 24))
        }

        val title = TextView(this).apply {
            text = "SENSEI AI ULTIMATE"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        root.addView(title, matchWrap())

        val subtitle = TextView(this).apply {
            text = "VISUAL MARKET ANALYSIS"
            textSize = 12f
            letterSpacing = 0.18f
            setTextColor(Color.rgb(80, 210, 190))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 28)
        }
        root.addView(subtitle, matchWrap())

        val apiTitle = TextView(this).apply {
            text = "ИСТОЧНИК ДАННЫХ OTCHARTS"
            textSize = 14f
            setTextColor(Color.rgb(80, 210, 190))
            setPadding(0, 4, 0, 8)
        }
        root.addView(apiTitle, matchWrap())

        apiKeyInput = EditText(this).apply {
            hint = "API-ключ OTCharts (otc_live_...)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        root.addView(apiKeyInput, matchWrap())

        symbolInput = EditText(this).apply {
            setText("EURUSD_otc")
            hint = "Инструмент, например EURUSD_otc"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
        }
        root.addView(symbolInput, matchWrap())

        timeframeInput = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("График 1 минута", "График 3 минуты", "График 5 минут", "График 15 минут")
            )
        }
        root.addView(timeframeInput, matchWrap())

        val apiAnalyze = Button(this).apply {
            text = "ЗАГРУЗИТЬ СВЕЧИ И АНАЛИЗИРОВАТЬ"
            isAllCaps = false
            setOnClickListener { fetchAndAnalyzeApiCandles() }
        }
        root.addView(apiAnalyze, matchWrap())

        val start = Button(this).apply {
            text = "ПОДКЛЮЧИТЬ ЗАХВАТ ЭКРАНА"
            setOnClickListener { requestScreenCapture() }
        }
        root.addView(start, matchWrap())

        val analyze = Button(this).apply {
            text = "АНАЛИЗИРОВАТЬ СКРИНШОТ"
            isAllCaps = false
            setOnClickListener {
                val request = Intent(this@MainActivity, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_ANALYZE_NOW
                }
                startService(request)
                status.text = "Запрос отправлен. Считываю текущий экран…"
            }
        }
        root.addView(analyze, matchWrap())

        val stop = Button(this).apply {
            text = "ОСТАНОВИТЬ АНАЛИЗ"
            setOnClickListener {
                stopService(Intent(this@MainActivity, ScreenCaptureService::class.java))
                status.text = "Статус: захват экрана остановлен"
            }
        }
        root.addView(stop, matchWrap())

        status = TextView(this).apply {
            text = "Статус: ожидание разрешения"
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(0, 24, 0, 18)
        }
        root.addView(status, matchWrap())

        signalStatus = TextView(this).apply {
            text = "NO TRADE — ожидаю подтверждённые данные графика"
            textSize = 19f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(16, 20, 16, 20)
            setBackgroundColor(Color.rgb(38, 48, 65))
        }
        root.addView(signalStatus, matchWrap())

        val info = TextView(this).apply {
            text = "ЧТО УЖЕ РАБОТАЕТ\n\n" +
                "✓ Непрерывный захват изображения экрана Android\n" +
                "✓ Поиск цветных свечных тел и кандидатов теней\n" +
                "✓ OCR ценовой шкалы и диагностическая проверка Footprint\n\n" +
                "ЧТО ЕЩЁ НЕ ГОТОВО\n" +
                "Проверка распознавания на реальных скриншотах Pocket Option и надёжное восстановление OHLC. " +
                "Экранные Bid/Ask, Delta и цвет ячеек пока не подтверждают реальный поток ордеров. " +
                "Поэтому приложение не выдаёт CALL/PUT: NO TRADE означает, что входные данные ещё не прошли проверку. " +
                "Любой будущий сигнал будет оценкой условий, а не вероятностью выигрыша или гарантией результата."
            textSize = 14f
            setTextColor(Color.rgb(194, 203, 220))
            setPadding(18, 18, 18, 18)
            setBackgroundColor(Color.rgb(20, 28, 44))
        }
        root.addView(info, matchWrap())
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun fetchAndAnalyzeApiCandles() {
        val key = apiKeyInput.text.toString().trim()
        val symbol = symbolInput.text.toString().trim()
        val timeframeSeconds = when (timeframeInput.selectedItemPosition) {
            1 -> 180
            2 -> 300
            3 -> 900
            else -> 60
        }
        if (key.isBlank() || symbol.isBlank()) {
            status.text = "Введи API-ключ OTCharts и символ пары."
            return
        }
        status.text = "Запрашиваю 120 свечей OTCharts… Ключ не сохраняется."
        Thread {
            try {
                val candles = OtChartsApiClient().fetchCandles(
                    apiKey = key,
                    symbol = symbol,
                    timeframeSeconds = timeframeSeconds,
                    limit = 120
                )
                val assessment = SignalEngine.assess(candles)
                val structure = MarketStructureAnalyzer.analyze(candles)
                val expiry = MarketStructureAnalyzer.suggestExpiry(candles, timeframeSeconds)
                runOnUiThread {
                    val direction = when (assessment.decision) {
                        TradeDecision.CALL -> "CALL / ВВЕРХ"
                        TradeDecision.PUT -> "PUT / ВНИЗ"
                        TradeDecision.NO_TRADE -> "NO TRADE"
                    }
                    val expiryText = expiry.seconds?.let { "${it / 60} мин." } ?: "не рекомендована"
                    status.text = "OTCharts: получено ${candles.size} корректных свечей. Таймфрейм графика: ${timeframeSeconds / 60} мин."
                    signalStatus.text = "ОЦЕНКА НАПРАВЛЕНИЯ: $direction\n" +
                        "Совпадение факторов: ${assessment.score}/85 (не вероятность выигрыша)\n" +
                        "Тренд: ${structure.trend}\n" +
                        "Экспирация: $expiryText\n" +
                        "${(assessment.reasons + assessment.warnings + listOf(expiry.explanation)).take(5).joinToString("\n")}"
                    signalStatus.setBackgroundColor(
                        when (assessment.decision) {
                            TradeDecision.CALL -> Color.rgb(13, 92, 67)
                            TradeDecision.PUT -> Color.rgb(132, 43, 48)
                            TradeDecision.NO_TRADE -> Color.rgb(38, 48, 65)
                        }
                    )
                }
            } catch (error: Exception) {
                runOnUiThread {
                    status.text = "OTCharts: ${error.message ?: "не удалось получить данные"}"
                    showNoTrade("NO TRADE — нет подтверждённых данных API")
                }
            }
        }.start()
    }

    private fun requestScreenCapture() {
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(this)) {
            status.text = "Разреши SENSEI показываться поверх других приложений, затем снова нажми подключение."
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(manager.createScreenCaptureIntent(), captureRequest)
    }

    @Deprecated("Deprecated in Android API; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequest) {
            if (resultCode == RESULT_OK && data != null) {
                val service = Intent(this, ScreenCaptureService::class.java).apply {
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(ScreenCaptureService.EXTRA_DATA, data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service)
                else startService(service)
                status.text = "Захват подключён. Открой Pocket Option — на экране появится плавающая кнопка SENSEI."
            } else {
                status.text = "Статус: разрешение на захват не выдано"
            }
        }
    }


    private fun updateSignalCard(message: String, signalAt: Long) {
        if (!::signalStatus.isInitialized) return
        val start = message.indexOf("СИГНАЛ:")
        if (start < 0) return
        val ageSeconds = ((System.currentTimeMillis() - signalAt).coerceAtLeast(0L) / 1000L)
        if (ageSeconds > 15L) {
            showNoTrade("NO TRADE — сигнал устарел (${ageSeconds} сек.). Нужны новые данные")
            return
        }
        val pipeEnd = message.indexOf(" | ", start).takeIf { it >= 0 } ?: Int.MAX_VALUE
        val lineEnd = message.indexOf("\n", start).takeIf { it >= 0 } ?: Int.MAX_VALUE
        val end = minOf(pipeEnd, lineEnd)
        val signal = if (end > start && end != Int.MAX_VALUE) message.substring(start, end) else message.substring(start)
        signalStatus.text = "$signal\nОбновлено: ${ageSeconds} сек. назад"
        val bg = when {
            signal.contains("CALL") -> Color.rgb(13, 92, 67)
            signal.contains("PUT") -> Color.rgb(132, 43, 48)
            else -> Color.rgb(38, 48, 65)
        }
        signalStatus.setBackgroundColor(bg)
    }

    private fun showNoTrade(message: String) {
        if (!::signalStatus.isInitialized) return
        signalStatus.text = message
        signalStatus.setBackgroundColor(Color.rgb(38, 48, 65))
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
}
