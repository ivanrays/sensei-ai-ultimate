package com.sensei.aiultimate

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.text.InputType

class StrategyStudioActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("sensei_strategy", MODE_PRIVATE) }
    private val bg = Color.rgb(9, 13, 24)
    private val card = Color.rgb(20, 28, 44)
    private val accent = Color.rgb(80, 210, 190)
    private val white = Color.WHITE
    private val muted = Color.rgb(170, 183, 202)
    private val fields = linkedMapOf<String, EditText>()
    private val selectors = linkedMapOf<String, Spinner>()
    private var autoTradeSwitch: Switch? = null
    private var martingaleCheck: CheckBox? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        render()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 22)
            setBackgroundColor(bg)
        }
        val title = TextView(this).apply {
            text = "SENSEI · STRATEGY STUDIO"
            textSize = 21f
            setTextColor(white)
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(title, matchWrap())
        val subtitle = TextView(this).apply {
            text = "Настройки стратегий · таймфрейм анализа отдельно от экспирации"
            textSize = 12f
            setTextColor(accent)
            setPadding(0, 7, 0, 16)
        }
        root.addView(subtitle, matchWrap())

        section(root, "01 · СТРАТЕГИЯ И РЫНОК")
        selector(root, "strategy", "Стратегия", listOf(
            "Trend + Pullback", "RSI Reversal", "Breakout PRO", "OTC Fast",
            "Impulse Hunter", "Levels + Retest", "Heiken + Keltner", "Своя стратегия"
        ), "Trend + Pullback")
        selector(root, "direction", "Направление", listOf("BUY и SELL", "Только BUY / CALL", "Только SELL / PUT"), "BUY и SELL")
        selector(root, "market", "Рынок", listOf("Обычный + OTC", "Только OTC", "Только обычный рынок"), "Обычный + OTC")
        selector(root, "assetMode", "Активы", listOf("Выбранные активы", "Все доступные OTC", "Список вручную"), "Выбранные активы")
        field(root, "assets", "Список активов (если выбран вручную)", "EURUSD_otc, GBPUSD_otc", "EURUSD_otc, GBPUSD_otc", false)

        section(root, "02 · АНАЛИЗ СВЕЧЕЙ")
        selector(root, "timeframe", "Таймфрейм анализа", listOf(
            "5 секунд", "15 секунд", "30 секунд", "1 минута", "3 минуты", "5 минут", "15 минут"
        ), "1 минута")
        selector(root, "candleOffset", "Свеча подтверждения", listOf(
            "Текущая свеча (быстрее)", "Последняя закрытая (−1)", "Предыдущая закрытая (−2)"
        ), "Последняя закрытая (−1)")
        selector(root, "logic", "Логика условий", listOf(
            "AND · все условия", "OR · любое условие", "Score · балльная модель", "Группы A/B/C"
        ), "AND · все условия")
        selector(root, "mtf", "Подтверждение старшим TF", listOf(
            "Выключено", "На один уровень выше", "На два уровня выше"
        ), "Выключено")
        field(root, "minConfidence", "Минимальная сила сигнала (баллы 0–100)", "70", "70", true)

        section(root, "03 · ФИЛЬТРЫ И ИНДИКАТОРЫ")
        listOf(
            "EMA 5 / 13 / 21", "RSI 14", "MACD", "ATR 14",
            "ADX / сила тренда", "Bollinger Bands", "Stochastic",
            "Свечные модели", "Поддержка / сопротивление", "Пробой и ретест",
            "Фильтр волатильности", "Фильтр выплаты (payout)"
        ).forEachIndexed { index, label ->
            val key = "filter_$index"
            val check = CheckBox(this).apply {
                text = label
                textSize = 14f
                setTextColor(white)
                buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                isChecked = prefs.getBoolean(key, index < 6)
                setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
            }
            panel(root).addView(check, matchWrap())
        }

        section(root, "04 · ЭКСПИРАЦИЯ И РИСК")
        selector(root, "expiry", "Экспирация сделки (независимо от TF)", listOf(
            "5 секунд", "15 секунд", "30 секунд", "1 минута", "2 минуты", "3 минуты", "5 минут"
        ), "1 минута")
        field(root, "amount", "Базовая сумма сделки", "1", "1", true)
        field(root, "minPayout", "Минимальная выплата, %", "75", "75", true)
        field(root, "maxTrades", "Максимум сделок за сессию", "10", "10", true)
        field(root, "stopLoss", "Лимит убытка за сессию", "10", "10", true)
        field(root, "takeProfit", "Цель прибыли за сессию", "10", "10", true)
        val martingale = CheckBox(this).apply {
            text = "Разрешить Мартингейл"
            setTextColor(white)
            isChecked = prefs.getBoolean("martingale", false)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        martingaleCheck = martingale
        panel(root).addView(martingale)
        field(root, "martingaleMultiplier", "Множитель Мартингейла", "2.0", "2.0", true)
        field(root, "martingaleSteps", "Количество шагов", "2", "2", true)

        section(root, "05 · АВТОМАТИЧЕСКОЕ ИСПОЛНЕНИЕ")
        val note = TextView(this).apply {
            text = "Интерфейс и параметры риска уже подготовлены. Автоисполнение пока не включено: сейчас подключается локальный исполнитель Pocket Option из исходного проекта. До проверки на DEMO приложение не должно отправлять реальные ордера."
            textSize = 13f
            setTextColor(muted)
            setPadding(14, 14, 14, 14)
            setBackgroundColor(card)
        }
        root.addView(note, matchWrap())
        autoTradeSwitch = Switch(this).apply {
            text = "Автоматически открывать сделки"
            setTextColor(white)
            isChecked = false
            isEnabled = false
            alpha = 0.55f
        }
        root.addView(autoTradeSwitch, matchWrap())

        val save = Button(this).apply {
            text = "СОХРАНИТЬ НАСТРОЙКИ"
            setOnClickListener { saveSettings() }
        }
        root.addView(save, matchWrap())
        val back = Button(this).apply {
            text = "НАЗАД В SENSEI"
            setOnClickListener { finish() }
        }
        root.addView(back, matchWrap())

        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)
    }

    private fun section(root: LinearLayout, label: String) {
        val text = TextView(this).apply {
            this.text = label
            textSize = 13f
            setTextColor(accent)
            setPadding(4, 18, 4, 9)
        }
        root.addView(text, matchWrap())
    }

    private fun panel(root: LinearLayout): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(13, 10, 13, 10)
            setBackgroundColor(card)
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 8 }
        root.addView(box, params)
        return box
    }

    private fun selector(root: LinearLayout, key: String, label: String, options: List<String>, default: String) {
        val box = panel(root)
        val heading = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(muted)
        }
        box.addView(heading, matchWrap())
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@StrategyStudioActivity, android.R.layout.simple_spinner_dropdown_item, options)
            val saved = prefs.getString(key, default) ?: default
            val index = options.indexOf(saved).let { if (it >= 0) it else options.indexOf(default).coerceAtLeast(0) }
            setSelection(index)
        }
        selectors[key] = spinner
        box.addView(spinner, matchWrap())
    }

    private fun field(root: LinearLayout, key: String, label: String, hint: String, default: String, numeric: Boolean) {
        val box = panel(root)
        val heading = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(muted)
        }
        box.addView(heading, matchWrap())
        val edit = EditText(this).apply {
            this.hint = hint
            setSingleLine(true)
            setText(prefs.getString(key, default) ?: default)
            setTextColor(white)
            setHintTextColor(muted)
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT
        }
        fields[key] = edit
        box.addView(edit, matchWrap())
    }

    private fun saveSettings() {
        val editor = prefs.edit()
        selectors.forEach { (key, spinner) -> editor.putString(key, spinner.selectedItem?.toString().orEmpty()) }
        fields.forEach { (key, edit) -> editor.putString(key, edit.text.toString().trim()) }
        editor.putBoolean("martingale", martingaleCheck?.isChecked == true)
        editor.apply()
        AlertDialog.Builder(this)
            .setTitle("Настройки сохранены")
            .setMessage("Параметры стратегии и риска сохранены на этом устройстве. Автоисполнение пока заблокировано до завершения и проверки торгового модуля.")
            .setPositiveButton("ОК", null)
            .show()
    }


    private fun matchWrap() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )
}