package com.sensei.aiultimate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import java.nio.ByteBuffer

class ScreenCaptureService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "projection_data"
        const val ACTION_FRAME_DIAGNOSTICS = "com.sensei.aiultimate.FRAME_DIAGNOSTICS"
        const val ACTION_ANALYZE_NOW = "com.sensei.aiultimate.ANALYZE_NOW"
        const val EXTRA_DIAGNOSTIC_MESSAGE = "diagnostic_message"
        private const val CHANNEL_ID = "sensei_capture"
        private const val SIGNAL_CHANNEL_ID = "sensei_signals"
        private const val NOTIFICATION_ID = 731
        private const val SIGNAL_NOTIFICATION_ID = 732
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    @Volatile private var analysisRequested = false
    private var lastOcrAt = 0L
    private var ocrInFlight = false
    private var floatingControl: FloatingControl? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_ANALYZE_NOW) {
            if (projection == null || imageReader == null) {
                publishDiagnostic("Захват не активен. Открой SENSEI и заново подключи захват экрана.")
            } else {
                analysisRequested = true
                floatingControl?.setReady("SENSEI  •  ЖДУ КАДР…")
                publishDiagnostic("Команда получена. Жду новый кадр Pocket Option…")
                Handler(Looper.getMainLooper()).postDelayed({
                    if (analysisRequested) {
                        analysisRequested = false
                        floatingControl?.setReady()
                        publishDiagnostic("Кадр не поступил. Проверь, что Pocket Option открыт и захват активен.")
                    }
                }, 8000L)
            }
            return START_NOT_STICKY
        }
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = intent?.let {
            if (Build.VERSION.SDK_INT >= 33) it.getParcelableExtra(EXTRA_DATA, Intent::class.java)
            else @Suppress("DEPRECATION") it.getParcelableExtra(EXTRA_DATA)
        }

        if (data == null || resultCode == 0) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    releaseCapture()
                    stopSelf()
                }
            }, Handler(Looper.getMainLooper()))

            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)

            // Pixel scanning is CPU-heavy. Keep it off Android's main thread so
            // chart capture cannot freeze the app UI or delay system callbacks.
            if (captureThread == null) {
                captureThread = HandlerThread("SENSEI-frame-analysis").also { it.start() }
                captureHandler = Handler(captureThread!!.looper)
            }
            val workerHandler = captureHandler ?: throw IllegalStateException("Capture worker unavailable")

            imageReader = ImageReader.newInstance(
                metrics.widthPixels,
                metrics.heightPixels,
                PixelFormat.RGBA_8888,
                2
            )
            imageReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    if (analysisRequested) {
                        analysisRequested = false
                        analyzeImage(image)
                        Handler(Looper.getMainLooper()).post { floatingControl?.setReady() }
                    }
                } catch (_: Exception) {
                    publishDiagnostic("Не удалось прочитать кадр. Перезапусти захват экрана.")
                } finally {
                    image.close()
                }
            }, workerHandler)

            virtualDisplay = projection?.createVirtualDisplay(
                "SENSEI-screen-capture",
                metrics.widthPixels,
                metrics.heightPixels,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                workerHandler
            )
            if (Build.VERSION.SDK_INT < 23 || android.provider.Settings.canDrawOverlays(this)) {
                floatingControl = FloatingControl(this) {
                    startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_ANALYZE_NOW))
                }.also { it.show() }
                publishDiagnostic("Захват активен. Плавающая кнопка SENSEI добавлена поверх приложений.")
            } else {
                publishDiagnostic("Нет разрешения «Поверх других окон». Вернись в SENSEI и выдай разрешение.")
            }
        } catch (_: Exception) {
            publishDiagnostic("Ошибка запуска захвата экрана")
            releaseCapture()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun analyzeImage(image: Image) {
        val plane = image.planes.firstOrNull() ?: return
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0 || rowStride <= 0) return

        val paddedWidth = rowStride / pixelStride
        val buffer: ByteBuffer = plane.buffer
        buffer.rewind()
        val fullBitmap = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        val frame = try {
            fullBitmap.copyPixelsFromBuffer(buffer)
            Bitmap.createBitmap(fullBitmap, 0, 0, image.width, image.height)
        } finally {
            if (!fullBitmap.isRecycled) fullBitmap.recycle()
        }

        try {
        val result = FrameAnalyzer.inspect(frame)
        val candles = CandleVisionAnalyzer.inspect(frame)
        val visualContext = CandleVisualContextAnalyzer.assess(candles.candleGeometry)
        val candlePatterns = CandlePatternAnalyzer.assess(candles.candleGeometry)
        val visualLevels = VisualLevelAnalyzer.assess(candles.candleGeometry)
        val footprint = FootprintAnalyzer.inspect(frame)
        val footprintText = if (footprint.detected) {
            "ЦВЕТОВАЯ СТРУКТУРА (не Bid/Ask): зелёные ${(footprint.buyPressure * 100).toInt()}% / " +
                "красные ${(footprint.sellPressure * 100).toInt()}% | " +
                "активных строк ${footprint.activeRows}, цветовых перекосов ${footprint.imbalanceRows}; " +
                "это не давление покупателей/продавцов и не Delta"
        } else {
            "Цветовая структура: панель Footprint не подтверждена"
        }
        publishDiagnostic(
            "${result.message} | ${result.width}×${result.height} | " +
                "контраст ${"%.1f".format(result.contrast)} | " +
                "Свечи: " + candles.message + " | " +
                "ВИЗУАЛЬНЫЙ КОНТЕКСТ: " + visualContext.explanation + " | " +
                "СВЕЧНЫЕ МОДЕЛИ: " + candlePatterns.explanation + " | " +
                "ВИЗУАЛЬНЫЕ УРОВНИ: " + visualLevels.explanation + " | " +
                footprintText + " | " + footprint.note
        )

        val now = System.currentTimeMillis()
        if (!ocrInFlight && now - lastOcrAt >= 5000L) {
            lastOcrAt = now
            ocrInFlight = true
            val scale = minOf(1f, 1600f / maxOf(frame.width, frame.height).toFloat())
            val ocrBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1),
                    (frame.height * scale).toInt().coerceAtLeast(1), true)
            } else {
                frame.copy(Bitmap.Config.ARGB_8888, false)
            }
            try {
                FootprintOcrAnalyzer.analyze(ocrBitmap) { ocr ->
                    if (!ocrBitmap.isRecycled) ocrBitmap.recycle()
                    ocrInFlight = false
                val found = listOfNotNull(
                    if (ocr.bidHeader) "Bid" else null,
                    if (ocr.askHeader) "Ask" else null,
                    if (ocr.deltaHeader) "Delta/CVD" else null,
                    if (ocr.volumeHeader) "Volume" else null
                )
                // Screen OCR currently cannot prove the true Bid/Ask side assignment,
                // trade aggressor, or exchange-level volume source. Keep directional alerts
                // disabled until a validated feed/parser is available; retain diagnostics.
                val signalText = when {
                    ocr.liveDataPaused -> "СИГНАЛ: NO TRADE — поток данных остановлен"
                    else -> "СИГНАЛ: NO TRADE — экранное распознавание пока диагностическое; " +
                        "OHLC и рыночное направление не подтверждены"
                }
                val barDetails = if (ocr.liveDataPaused) {
                    " | РАСЧЁТЫ ЗАБЛОКИРОВАНЫ: LIVE DATA PAUSED"
                } else if (ocr.pairedBarSummaries.isNotEmpty()) {
                    " | ПАРЫ Bid/Ask: " + ocr.pairedBarSummaries.joinToString(" ; ")
                } else ""
                val sourceCalibration = ocr.priceAxisCalibration?.toSourceCoordinates(scale)
                val mappedCandidates = if (sourceCalibration != null) {
                    CandlePriceCandidateMapper.map(candles.candleGeometry, sourceCalibration)
                } else emptyList()
                val reconstruction = OhlcCandidateReconstructor.reconstruct(mappedCandidates)
                val sequenceAssessment = if (reconstruction.readyForAnalysis) {
                    CandleSequenceAnalyzer.assess(mappedCandidates)
                } else null
                val trendLabel = when (sequenceAssessment?.marketTrend) {
                    MarketTrend.UPTREND -> "ВОСХОДЯЩАЯ HH/HL"
                    MarketTrend.DOWNTREND -> "НИСХОДЯЩАЯ LH/LL"
                    MarketTrend.RANGE -> "ДИАПАЗОН"
                    MarketTrend.UNCLEAR, null -> "НЕ ОПРЕДЕЛЕНА"
                }
                val sequenceDetails = if (sequenceAssessment != null) {
                    " | СТРУКТУРА: $trendLabel; свингов H/L " +
                        "${sequenceAssessment.swingHighCount}/${sequenceAssessment.swingLowCount}; " +
                        "равномерность шага ${sequenceAssessment.spacingConsistency}%; " +
                        sequenceAssessment.notes.joinToString("; ")
                } else {
                    " | СТРУКТУРА: не рассчитывается — OHLC не прошли строгую проверку"
                }
                val candlePriceDetails = when {
                    sourceCalibration == null ->
                        " | PRICE-MAPPED CANDLES: 0 — ценовая шкала не прошла проверку"
                    mappedCandidates.isEmpty() ->
                        " | PRICE-MAPPED CANDLES: 0 — геометрия вне откалиброванного диапазона"
                    else ->
                        " | PRICE-MAPPED CANDLES: ${mappedCandidates.size} кандидатов; " +
                            "предварительно OHLC принято ${reconstruction.accepted}, " +
                            "отклонено ${reconstruction.rejected}; ${reconstruction.explanation}"
                }
                val unifiedReport = AnalysisReportComposer.compose(
                    candleDetection = candles.message +
                        " | OCR: ${ocr.summary}; чисел: ${ocr.numericTokens}; ${ocr.geometrySummary}" +
                        (if (found.isNotEmpty()) "; заголовки: ${found.joinToString()}" else "") +
                        "; PRICE AXIS: ${ocr.priceAxisSummary}; ${candlePriceDetails}",
                    visualContext = visualContext.explanation,
                    candlePatterns = candlePatterns.explanation,
                    visualLevels = visualLevels.explanation,
                    footprintDiagnostics = "${footprintText}; OCR: ${ocr.summary}; ${barDetails}; ${signalText}",
                    priceAxisCalibrated = sourceCalibration != null,
                    mappedCandidateCount = mappedCandidates.size,
                    sequenceAccepted = sequenceAssessment?.accepted == true,
                    structureSummary = sequenceDetails
                )
                publishDiagnostic(unifiedReport.render())
                notifyPreliminarySignal(signalText)
                }
            } catch (_: Exception) {
                if (!ocrBitmap.isRecycled) ocrBitmap.recycle()
                ocrInFlight = false
                publishDiagnostic("OCR не запустился: повторим на следующем кадре")
            }
        }
        } finally {
            if (!frame.isRecycled) frame.recycle()
        }
    }

 
    private fun publishDiagnostic(message: String) {
        val now = System.currentTimeMillis()
        val prefs = getSharedPreferences("sensei_diagnostics", MODE_PRIVATE)
        val edit = prefs.edit()
            .putString("latest_message", message)
            .putLong("latest_time", now)
        // Keep the last actual OCR decision separate from ordinary frame diagnostics.
        // This prevents a 1.2-second frame update from erasing the signal card.
        if (message.contains("СИГНАЛ:")) {
            edit.putString("latest_signal", message.substring(message.indexOf("СИГНАЛ:")))
                .putLong("latest_signal_time", now)
        }
        edit.apply()
        sendBroadcast(Intent(ACTION_FRAME_DIAGNOSTICS).apply {
            setPackage(packageName)
            putExtra(EXTRA_DIAGNOSTIC_MESSAGE, message)
        })
    }

    /**
     * Reserved for a future validated order-flow path. The current screen OCR pipeline
     * emits NO TRADE only, so this method intentionally produces no directional alerts.
     */
    private fun notifyPreliminarySignal(signal: String) {
        val direction = when {
            signal.contains("ПРЕДВАРИТЕЛЬНЫЙ CALL") -> "CALL"
            signal.contains("ПРЕДВАРИТЕЛЬНЫЙ PUT") -> "PUT"
            else -> return
        }

        // Persist cooldown across service restarts. A single global cooldown also prevents
        // alternating OCR guesses (CALL/PUT/CALL) from spamming the user.
        val now = System.currentTimeMillis()
        val prefs = getSharedPreferences("sensei_alerts", MODE_PRIVATE)
        val lastAt = prefs.getLong("last_preliminary_alert_at", 0L)
        if (lastAt > 0L && now - lastAt < 90_000L) return

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!manager.areNotificationsEnabled()) {
            publishDiagnostic(
                "Уведомления отключены в настройках Android. " +
                    "Предварительное давление $direction обнаружено, но оповещение не показано."
            )
            return
        }

        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                SIGNAL_CHANNEL_ID,
                "SENSEI — предупреждения анализа",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Предварительные предупреждения по экранному Footprint OCR"
            }
            manager.createNotificationChannel(channel)
        }

        val openApp = PendingIntent.getActivity(
            this,
            732,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, SIGNAL_CHANNEL_ID)
                .setContentTitle("SENSEI: предварительное давление $direction")
                .setContentText("Footprint OCR заметил перевес. Это ещё не сигнал на вход.")
                .setStyle(Notification.BigTextStyle().bigText(
                    "Распознан предварительный перевес $direction по экранным Bid/Ask. " +
                        "Цена не подтверждена, OHLC не извлечён, экспирация не рассчитывается. " +
                        "Не открывай сделку только по этому уведомлению — дождись подтверждения графиком."
                ))
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("SENSEI: предварительное давление $direction")
                .setContentText("Это не сигнал на вход — дождись подтверждения цены.")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .build()
        }

        manager.notify(SIGNAL_NOTIFICATION_ID, notification)
        prefs.edit()
            .putLong("last_preliminary_alert_at", now)
            .putString("last_preliminary_alert_direction", direction)
            .apply()
    }

    private fun buildNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("SENSEI AI ULTIMATE")
                .setContentText("Нажми «АНАЛИЗИРОВАТЬ» на экране графика")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .addAction(
                    android.R.drawable.ic_menu_search,
                    "АНАЛИЗИРОВАТЬ",
                    if (Build.VERSION.SDK_INT >= 26) {
                        PendingIntent.getForegroundService(
                            this, 733,
                            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_ANALYZE_NOW),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                    } else {
                        PendingIntent.getService(
                            this, 733,
                            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_ANALYZE_NOW),
                            PendingIntent.FLAG_UPDATE_CURRENT or
                                (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
                        )
                    }
                )
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("SENSEI AI ULTIMATE")
                .setContentText("Захват экрана активен — анализ по запросу")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SENSEI screen capture",
                NotificationManager.IMPORTANCE_LOW
            )
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(channel)
        }
    }

    private fun releaseCapture() {
        floatingControl?.remove()
        floatingControl = null
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        val activeProjection = projection
        projection = null
        activeProjection?.stop()
    }

    override fun onDestroy() {
        releaseCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
