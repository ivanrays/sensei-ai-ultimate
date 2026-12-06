package com.sensei.aiultimate

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button

class FloatingControl(private val context: Context, private val onAnalyze: () -> Unit) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var button: Button? = null

    fun show() {
        if (button != null) return
        val b = Button(context).apply {
            text = "SENSEI  •  АНАЛИЗ"
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            setBackgroundColor(Color.rgb(0, 130, 115))
            setPadding(12, 2, 12, 2)
            setOnClickListener {
                text = "SENSEI  •  СЧИТЫВАЮ…"
                isEnabled = false
                onAnalyze()
            }
        }
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 14; y = 190 }
        try { wm.addView(b, p); button = b } catch (_: Exception) { button = null }
    }

    fun setReady(label: String = "SENSEI  •  АНАЛИЗ") {
        button?.post { button?.text = label; button?.isEnabled = true }
    }

    fun remove() {
        val b = button ?: return
        try { wm.removeView(b) } catch (_: Exception) { }
        button = null
    }
}
