package dev.tokenmonitor.widget

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

internal open class UiComponents(
    protected val activity: Activity,
    var palette: ThemePalette
) {
    fun dp(n: Int): Int = (n * activity.resources.displayMetrics.density).roundToInt()

    fun shape(
        fill: Int,
        radiusDp: Int = 14,
        strokeColor: Int = Color.TRANSPARENT,
        strokeDp: Int = 0
    ) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeDp > 0 && strokeColor != Color.TRANSPARENT) {
            setStroke(dp(strokeDp), strokeColor)
        }
    }

    fun rippleShape(
        fill: Int,
        radiusDp: Int = 12,
        strokeColor: Int = Color.TRANSPARENT,
        strokeDp: Int = 0
    ): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(palette.ripple),
        shape(fill, radiusDp, strokeColor, strokeDp),
        shape(Color.WHITE, radiusDp)
    )

    fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }

    fun row() = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun stretch(weight: Float = 1f) = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)

    fun stretchMatch(weight: Float = 1f) = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight)

    fun stretchFixed(heightDp: Int, weight: Float = 1f) = LinearLayout.LayoutParams(0, dp(heightDp), weight)

    fun pad(view: View, hDp: Int, vDp: Int) = view.setPadding(dp(hDp), dp(vDp), dp(hDp), dp(vDp))

    fun gap(parent: LinearLayout, hDp: Int) = parent.addView(View(activity), 1, dp(hDp))

    fun hGap(parent: LinearLayout, wDp: Int) = parent.addView(View(activity), dp(wDp), 1)

    fun divider(parent: LinearLayout) = parent.addView(
        View(activity).apply { setBackgroundColor(palette.border) },
        LinearLayout.LayoutParams.MATCH_PARENT,
        dp(1).coerceAtLeast(1)
    )

    fun label(
        value: String,
        sizeSp: Float,
        color: Int = palette.textPrimary,
        bold: Boolean = false,
        singleLine: Boolean = false,
        tabular: Boolean = false
    ) = TextView(activity).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        includeFontPadding = false
        if (tabular) fontFeatureSettings = "tnum"
        if (singleLine) {
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    fun autoSizeLabel(
        value: String,
        minSp: Int,
        maxSp: Int,
        color: Int = palette.textPrimary,
        bold: Boolean = false,
        tabular: Boolean = false,
        gravity: Int = Gravity.START or Gravity.CENTER_VERTICAL
    ) = TextView(activity).apply {
        text = value
        setTextColor(color)
        if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        includeFontPadding = false
        if (tabular) fontFeatureSettings = "tnum"
        maxLines = 1
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        this.gravity = gravity
        setAutoSizeTextTypeUniformWithConfiguration(minSp, maxSp, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    fun card(
        parent: LinearLayout,
        hPadDp: Int = 16,
        vPadDp: Int = 15,
        addBottomGap: Boolean = true,
        onClick: (() -> Unit)? = null
    ): LinearLayout {
        val box = column().apply {
            background = if (onClick != null) {
                rippleShape(palette.surface, 16, palette.border, 1)
            } else {
                shape(palette.surface, 16, palette.border, 1)
            }
            pad(this, hPadDp, vPadDp)
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
        }
        parent.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (addBottomGap) gap(parent, 12)
        return box
    }

    fun heroCard(parent: LinearLayout): LinearLayout {
        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(palette.heroStart, palette.heroEnd)
        ).apply {
            cornerRadius = dp(18).toFloat()
            if (palette.heroBorder != Color.TRANSPARENT) {
                setStroke(dp(1), palette.heroBorder)
            }
        }
        val box = column().apply {
            background = bg
            pad(this, 18, 17)
            if (!palette.isDark) elevation = dp(3).toFloat()
        }
        parent.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        gap(parent, 12)
        return box
    }

    fun sectionHeading(parent: LinearLayout, title: String, trailing: String? = null, onTrailingClick: (() -> Unit)? = null) {
        val header = row().apply {
            setPadding(dp(2), dp(2), dp(2), dp(8))
        }
        header.addView(label(title, 15f, palette.textPrimary, bold = true, singleLine = true), stretch())
        if (trailing != null) {
            val action = label(trailing, 12.5f, palette.accent, bold = true, singleLine = true).apply {
                if (onTrailingClick != null) {
                    pad(this, 6, 4)
                    background = rippleShape(Color.TRANSPARENT, 8)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { onTrailingClick() }
                }
            }
            header.addView(action)
        }
        parent.addView(header)
    }

    /**
     * Responsive single-line, equal-height segmented control.
     * Uses TextView with AutoSizeText (API 26+) so labels NEVER wrap or distort height across resolutions/font scales.
     */
    fun segmentedBar(
        labels: List<String>,
        selectedIndex: Int,
        heightDp: Int = 38,
        minSp: Int = 10,
        maxSp: Int = 13,
        itemPadDp: Int = 6,
        onSelect: (Int) -> Unit
    ): LinearLayout {
        val bar = row().apply {
            background = shape(
                palette.segBg,
                11,
                if (palette.isDark) palette.border else Color.TRANSPARENT,
                if (palette.isDark) 1 else 0
            )
            pad(this, 3, 3)
            minimumHeight = dp(heightDp)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp))
        }
        labels.forEachIndexed { idx, text ->
            val active = idx == selectedIndex
            val item = autoSizeLabel(
                value = text,
                minSp = minSp,
                maxSp = maxSp,
                color = if (active) palette.segActiveText else palette.segInactiveText,
                bold = active,
                gravity = Gravity.CENTER
            ).apply {
                setPadding(dp(itemPadDp), 0, dp(itemPadDp), 0)
                background = rippleShape(if (active) palette.segActiveBg else Color.TRANSPARENT, 8)
                if (active && !palette.isDark) elevation = dp(1).toFloat()
                isClickable = true
                isFocusable = true
                isSelected = active
                setOnClickListener { onSelect(idx) }
            }
            bar.addView(item, stretchMatch())
        }
        return bar
    }

    fun compactActionPill(
        text: String,
        icon: UiIcon? = null,
        heightDp: Int = 38,
        onClick: () -> Unit
    ): LinearLayout {
        val pill = row().apply {
            gravity = Gravity.CENTER
            background = rippleShape(palette.surface, 10, palette.border, 1)
            setPadding(dp(11), 0, dp(11), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(heightDp))
        }
        val tv = label(text, 12.5f, palette.accent, bold = true, singleLine = true)
        pill.addView(tv)
        if (icon != null) {
            hGap(pill, 4)
            pill.addView(
                ImageView(activity).apply { setImageDrawable(VectorIconDrawable(icon, palette.accent, 2.0f)) },
                LinearLayout.LayoutParams(dp(14), dp(14))
            )
        }
        return pill
    }

    fun iconButton(
        icon: UiIcon,
        contentDescription: String,
        sizeDp: Int = 36,
        iconSizeDp: Int = 18,
        tint: Int = palette.accent,
        fillColor: Int = palette.surfaceSubtle,
        onClick: () -> Unit
    ): FrameLayout {
        val drawable = VectorIconDrawable(icon, tint, 2.0f)
        val image = ImageView(activity).apply {
            setImageDrawable(drawable)
            layoutParams = FrameLayout.LayoutParams(dp(iconSizeDp), dp(iconSizeDp), Gravity.CENTER)
        }
        return FrameLayout(activity).apply {
            this.contentDescription = contentDescription
            background = rippleShape(fillColor, 10, if (palette.isDark) palette.border else Color.TRANSPARENT, if (palette.isDark) 1 else 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            addView(image)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    fun primaryButton(text: String, onClick: () -> Unit): TextView =
        autoSizeLabel(text, 12, 15, if (palette.isDark) 0xFF0A1414.toInt() else Color.WHITE, bold = true, gravity = Gravity.CENTER).apply {
            background = rippleShape(palette.accent, 11)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
        }

    fun secondaryButton(text: String, onClick: () -> Unit): TextView =
        autoSizeLabel(text, 11, 14, palette.accent, bold = true, gravity = Gravity.CENTER).apply {
            background = rippleShape(palette.surfaceSubtle, 11, palette.border, 1)
            setPadding(dp(8), 0, dp(8), 0)
            minimumHeight = dp(44)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(44))
        }

    fun statusBadge(
        text: String,
        textColor: Int,
        bgColor: Int,
        dotColor: Int? = null
    ): LinearLayout {
        val pill = row().apply {
            background = shape(bgColor, 99)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        if (dotColor != null) {
            val dot = View(activity).apply {
                background = shape(dotColor, 99)
            }
            pill.addView(dot, LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(5) })
        }
        pill.addView(label(text, 11f, textColor, bold = true, singleLine = true))
        return pill
    }

    fun brandBadge(
        spec: BrandSpec,
        sizeDp: Int = 26,
        iconDp: Int = 15,
        radiusDp: Int = 7,
        tintOverride: Int? = null
    ): FrameLayout {
        val fgColor = if (tintOverride != null) {
            ensureBadgeInkContrast(tintOverride)
        } else {
            when {
                spec.adaptiveInk -> palette.textPrimary
                palette.isDark -> spec.darkColor
                else -> spec.lightColor
            }
        }
        val bgColor = when {
            tintOverride != null -> withAlpha(tintOverride, if (palette.isDark) 0x34 else 0x1E)
            spec.adaptiveInk -> palette.surfaceSubtle
            else -> withAlpha(fgColor, if (palette.isDark) 0x2E else 0x1A)
        }
        val strokeColor = when {
            tintOverride != null -> withAlpha(tintOverride, if (palette.isDark) 0x5C else 0x3D)
            spec.adaptiveInk -> palette.border
            else -> withAlpha(fgColor, if (palette.isDark) 0x45 else 0x28)
        }

        return FrameLayout(activity).apply {
            background = shape(bgColor, radiusDp, strokeColor, 1)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            val resId = BrandIcons.resId(spec.iconKey)
            val drawable = resId?.let { runCatching { activity.getDrawable(it)?.mutate() }.getOrNull() }
            if (drawable != null) {
                drawable.setTint(fgColor)
                addView(
                    ImageView(activity).apply {
                        setImageDrawable(drawable)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER)
                    }
                )
            } else {
                val minSp = if (sizeDp <= 20) 7 else 9
                val maxSp = if (sizeDp <= 20) 10 else 12
                addView(
                    autoSizeLabel(spec.monogram, minSp, maxSp, fgColor, bold = true, gravity = Gravity.CENTER),
                    FrameLayout.LayoutParams(dp((sizeDp - 4).coerceAtLeast(10)), dp((sizeDp - 4).coerceAtLeast(10)), Gravity.CENTER)
                )
            }
        }
    }

    fun otherDotBadge(
        dotColor: Int,
        sizeDp: Int = 18,
        radiusDp: Int = 5
    ): FrameLayout {
        val bgColor = withAlpha(dotColor, if (palette.isDark) 0x2E else 0x1A)
        val strokeColor = withAlpha(dotColor, if (palette.isDark) 0x52 else 0x36)
        return FrameLayout(activity).apply {
            background = shape(bgColor, radiusDp, strokeColor, 1)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            addView(
                View(activity).apply { background = shape(dotColor, 99) },
                FrameLayout.LayoutParams(dp(6), dp(6), Gravity.CENTER)
            )
        }
    }

    private fun ensureBadgeInkContrast(color: Int): Int {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val luma = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return when {
            palette.isDark && luma < 0.36 -> blendRgb(r, g, b, 255, 255, 255, 0.34f)
            !palette.isDark && luma > 0.56 -> blendRgb(r, g, b, 0, 0, 0, 0.28f)
            else -> color
        }
    }

    private fun blendRgb(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int, factor: Float): Int {
        val inv = 1f - factor
        return Color.rgb(
            (r1 * inv + r2 * factor).toInt().coerceIn(0, 255),
            (g1 * inv + g2 * factor).toInt().coerceIn(0, 255),
            (b1 * inv + b2 * factor).toInt().coerceIn(0, 255)
        )
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)

    fun progressBar(ratio: Float, fillColor: Int, trackColor: Int = palette.surfaceSubtle, heightDp: Int = 6): CapsuleBarView =
        CapsuleBarView(activity, ratio.coerceIn(0f, 1f), fillColor, trackColor).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp))
        }

    fun emptyCard(parent: LinearLayout, title: String, subtitle: String? = null) {
        val box = card(parent)
        box.addView(label(title, 15f, palette.textPrimary, bold = true))
        if (subtitle != null) {
            gap(box, 5)
            box.addView(label(subtitle, 13f, palette.textSecondary))
        }
    }

    fun metricColorForRatio(ratio: Float?): Int = when {
        ratio == null -> palette.textSecondary
        ratio < 0.20f -> palette.errorColor
        ratio < 0.50f -> palette.warnColor
        else -> palette.okColor
    }

    fun severityColors(severity: AccountSeverity): Pair<Int, Int> = when (severity) {
        AccountSeverity.OK -> palette.okColor to palette.okBg
        AccountSeverity.WARN -> palette.warnColor to palette.warnBg
        AccountSeverity.ERROR -> palette.errorColor to palette.errorBg
        AccountSeverity.MUTED -> palette.textSecondary to palette.surfaceSubtle
    }

    fun buildBottomNav(
        container: LinearLayout,
        labels: List<String>,
        icons: List<UiIcon>,
        selected: Int,
        onSelect: (Int) -> Unit
    ) {
        container.removeAllViews()
        container.setBackgroundColor(palette.navBg)
        labels.forEachIndexed { i, name ->
            val active = i == selected
            val color = if (active) palette.accent else palette.navInactive
            val item = column().apply {
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                background = rippleShape(Color.TRANSPARENT, 12)
                setPadding(dp(2), dp(6), dp(2), dp(6))
                setOnClickListener { onSelect(i) }
            }
            val pill = FrameLayout(activity).apply {
                background = if (active) shape(palette.accentSoft, 99) else null
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(28))
            }
            pill.addView(
                ImageView(activity).apply {
                    setImageDrawable(VectorIconDrawable(icons[i], color, if (active) 2.1f else 1.8f))
                },
                FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
            )
            item.addView(pill)
            gap(item, 3)
            item.addView(
                autoSizeLabel(name, 9, 11, color, bold = active, gravity = Gravity.CENTER),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(16))
            )
            container.addView(item, stretchMatch())
        }
    }
}

internal class CapsuleBarView(
    context: android.content.Context,
    initialRatio: Float,
    private val fillColor: Int,
    private val trackColor: Int
) : View(context) {
    private var ratio: Float = initialRatio.coerceIn(0f, 1f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun setRatio(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        if (clamped != ratio) {
            ratio = clamped
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        paint.color = trackColor
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, paint)
        if (ratio > 0f) {
            val fillW = (w * ratio).coerceAtLeast(h)
            paint.color = fillColor
            rect.set(0f, 0f, fillW.coerceAtMost(w), h)
            canvas.drawRoundRect(rect, r, r, paint)
        }
    }
}
