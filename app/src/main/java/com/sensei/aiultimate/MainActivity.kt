package com.sensei.aiultimate

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Color

class MainActivity : Activity() {
    private val captureRequest = 4101
    private lateinit var status: TextView
    private var receiverRegistered = false

    private val diagnosticsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val message = intent?.getStringExtra(ScreenCaptureService.EXTRA_DIAGNOSTIC_MESSAGE)
            if (!message.isNullOrBlank() && ::status.isInitialized) {
                status.text = "АНАЛИЗ КАДРА: $message"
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

        val start = Button(this).apply {
            text = "ЗАХВАТИТЬ ЭКРАН ГРАФИКА"
            setOnClickListener { requestScreenCapture() }
        }
        root.addView(start, matchWrap())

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

        val info = TextView(this).apply {
            text = "ТЕКУЩИЕ ВОЗМОЖНОСТИ\n\n" +
                "✓ Захват изображения экрана с разрешения пользователя\n" +
                "✓ Проверка размера и контрастности кадра\n" +
                "✓ Поиск цветовых областей Footprint\n" +
                "✓ Предварительный поиск цветовых областей Footprint\n" +
                "✓ OCR на устройстве: поиск заголовков Bid, Ask, Delta/CVD и Volume\n\n" +
                "ЧТО ЕЩЁ НЕ ГОТОВО\n" +
                "Привязка распознанных чисел к колонкам и ценовым уровням, " +
                "затем проверка дисбалансов, поглощения и CVD.\n\n" +
                "Важно: OCR пока только находит подписи и числовые фрагменты. " +
                "Цветовой перевес на скриншоте не равен реальному объёму покупателей и продавцов. " +
                "ВАЖНО: в этой версии нет готового генератора сигналов. Выбор другого приложения для захвата не означает, что оно уже анализируется как трейдер. Сейчас собираются только диагностические данные. До проверки распознавания колонок результат должен быть NO TRADE."
            textSize = 14f
            setTextColor(Color.rgb(194, 203, 220))
            setPadding(18, 18, 18, 18)
            setBackgroundColor(Color.rgb(20, 28, 44))
        }
        root.addView(info, matchWrap())
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun requestScreenCapture() {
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
                status.text = "Статус: разрешение получено, запускаю анализ кадров…"
            } else {
                status.text = "Статус: разрешение на захват не выдано"
            }
        }
    }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
}
