package com.sensei.aiultimate

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Color

class MainActivity : Activity() {
    private val captureRequest = 4101
    private lateinit var status: TextView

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

        status = TextView(this).apply {
            text = "Статус: ожидание разрешения"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(0, 24, 0, 18)
        }
        root.addView(status, matchWrap())

        val info = TextView(this).apply {
            text = "ПЛАН МОДУЛЕЙ\n\n" +
                "01  Захват видимой области экрана\n" +
                "02  Распознавание свечей и элементов Footprint\n" +
                "03  Рыночная структура: BOS / CHoCH / FVG\n" +
                "04  Ордер-флоу: Delta / Bid × Ask / дисбалансы\n" +
                "05  Решение: CALL / PUT / NO TRADE\n" +
                "06  История и статистика сигналов\n\n" +
                "Важно: приложение пока проверяет захват экрана. " +
                "Торговые сигналы не формируются, пока распознавание не проверено на реальных скриншотах."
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
                status.text = "Статус: разрешение получено, запускаю захват…"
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
