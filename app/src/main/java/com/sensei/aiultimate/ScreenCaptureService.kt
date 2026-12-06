package com.sensei.aiultimate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
        const val EXTRA_DIAGNOSTIC_MESSAGE = "diagnostic_message"
        private const val CHANNEL_ID = "sensei_capture"
        private const val NOTIFICATION_ID = 731
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var lastAnalysisAt = 0L
    private var lastOcrAt = 0L
    private var ocrInFlight = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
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

            imageReader = ImageReader.newInstance(
                metrics.widthPixels,
                metrics.heightPixels,
                PixelFormat.RGBA_8888,
                2
            )
            imageReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val now = System.currentTimeMillis()
                    if (now - lastAnalysisAt >= 1200L) {
                        lastAnalysisAt = now
                        analyzeImage(image)
                    }
                } catch (_: Exception) {
                    publishDiagnostic("Не удалось прочитать кадр. Перезапусти захват экрана.")
                } finally {
                    image.close()
                }
            }, Handler(Looper.getMainLooper()))

            virtualDisplay = projection?.createVirtualDisplay(
                "SENSEI-screen-capture",
                metrics.widthPixels,
                metrics.heightPixels,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                Handler(Looper.getMainLooper())
            )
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
        fullBitmap.copyPixelsFromBuffer(buffer)
        val frame = Bitmap.createBitmap(fullBitmap, 0, 0, image.width, image.height)
        fullBitmap.recycle()

        val result = FrameAnalyzer.inspect(frame)
        val footprint = FootprintAnalyzer.inspect(frame)
        val footprintText = if (footprint.detected) {
            "Footprint: ${footprint.bias} | зелёные ${(footprint.buyPressure * 100).toInt()}% / " +
                "красные ${(footprint.sellPressure * 100).toInt()}% | " +
                "строк ${footprint.activeRows}, дисбалансов ${footprint.imbalanceRows}"
        } else {
            "Footprint: визуальная структура не подтверждена"
        }
        publishDiagnostic(
            "${result.message} | ${result.width}×${result.height} | " +
                "контраст ${"%.1f".format(result.contrast)} | " +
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
                val barDetails = if (ocr.liveDataPaused) {
                    " | СИГНАЛЫ ЗАБЛОКИРОВАНЫ: LIVE DATA PAUSED"
                } else if (ocr.pairedBarSummaries.isNotEmpty()) {
                    " | ПАРЫ Bid/Ask: " + ocr.pairedBarSummaries.joinToString(" ; ")
                } else ""
                publishDiagnostic(
                    "Footprint OCR: ${ocr.summary} | чисел: ${ocr.numericTokens} | ${ocr.geometrySummary}" +
                        (if (found.isNotEmpty()) " | заголовки: ${found.joinToString()}" else "") + barDetails
                )
                }
            } catch (_: Exception) {
                if (!ocrBitmap.isRecycled) ocrBitmap.recycle()
                ocrInFlight = false
                publishDiagnostic("OCR не запустился: повторим на следующем кадре")
            }
        }
        frame.recycle()
    }

    private fun publishDiagnostic(message: String) {
        getSharedPreferences("sensei_diagnostics", MODE_PRIVATE).edit()
            .putString("latest_message", message)
            .putLong("latest_time", System.currentTimeMillis())
            .apply()
        sendBroadcast(Intent(ACTION_FRAME_DIAGNOSTICS).apply {
            setPackage(packageName)
            putExtra(EXTRA_DIAGNOSTIC_MESSAGE, message)
        })
    }

    private fun buildNotification(): Notification {
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("SENSEI AI ULTIMATE")
                .setContentText("Захват экрана активен")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("SENSEI AI ULTIMATE")
                .setContentText("Захват экрана активен")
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
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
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
