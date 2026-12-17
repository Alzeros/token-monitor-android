package dev.tokenmonitor.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import kotlin.math.roundToInt

internal object WidgetGraphics {
    private val cache = LruCache<String, Bitmap>(64)

    fun brandBadgeBitmap(
        context: Context,
        spec: BrandSpec,
        palette: WidgetPalette,
        sizeDp: Int = 22,
        iconDp: Int = 13,
        radiusDp: Int = 6
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val key = "badge:${spec.id}:${spec.iconKey}:${spec.monogram}:${palette.isDarkCard}:${palette.textPrimary}:${palette.subCardColorInt}:$sizeDp:$iconDp:$radiusDp:$density"
        cache.get(key)?.let { return it }

        val sizePx = dpPx(density, sizeDp.toFloat())
        val iconPx = dpPx(density, iconDp.toFloat())
        val radiusPx = radiusDp * density
        val strokePx = (0.8f * density).coerceAtLeast(1f)

        val fgColor: Int
        val bgColor: Int
        val strokeColor: Int
        if (spec.adaptiveInk) {
            fgColor = palette.textPrimary
            bgColor = palette.subCardColorInt
            strokeColor = palette.divider
        } else {
            val tint = if (palette.isDarkCard) spec.darkColor else spec.lightColor
            fgColor = tint
            bgColor = withAlpha(tint, if (palette.isDarkCard) 0x36 else 0x20)
            strokeColor = withAlpha(tint, if (palette.isDarkCard) 0x52 else 0x34)
        }

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val halfStroke = strokePx / 2f
        val rect = RectF(halfStroke, halfStroke, sizePx - halfStroke, sizePx - halfStroke)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = bgColor
        }
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = strokeColor
        }
        canvas.drawRoundRect(rect, radiusPx, radiusPx, strokePaint)

        val resId = BrandIcons.resId(spec.iconKey)
        val drawable = resId?.let { runCatching { context.getDrawable(it)?.mutate() }.getOrNull() }
        if (drawable != null) {
            drawable.setTint(fgColor)
            val pad = ((sizePx - iconPx) / 2f).roundToInt()
            drawable.setBounds(pad, pad, pad + iconPx, pad + iconPx)
            drawable.draw(canvas)
        } else {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fgColor
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                textSize = (if (spec.monogram.length <= 1) sizePx * 0.48f else sizePx * 0.38f)
            }
            val fm = textPaint.fontMetrics
            val cy = sizePx / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(spec.monogram, sizePx / 2f, cy, textPaint)
        }

        cache.put(key, bitmap)
        return bitmap
    }

    fun progressBarBitmap(
        context: Context,
        ratio: Float,
        fillColor: Int,
        trackColor: Int,
        widthDp: Int = 240,
        heightDp: Int = 5
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val clamped = ratio.coerceIn(0f, 1f)
        val quantizedRatio = (clamped * 200f).roundToInt()
        val quantizedWidth = ((widthDp.coerceIn(80, 360) + 10) / 20) * 20
        val key = "bar:$quantizedRatio:$fillColor:$trackColor:$quantizedWidth:$heightDp:$density"
        cache.get(key)?.let { return it }

        val w = dpPx(density, quantizedWidth.toFloat())
        val h = dpPx(density, heightDp.toFloat()).coerceAtLeast(3)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val r = h / 2f
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())

        paint.color = trackColor
        canvas.drawRoundRect(rect, r, r, paint)

        if (clamped > 0f) {
            val fillW = (w * clamped).coerceAtLeast(h.toFloat()).coerceAtMost(w.toFloat())
            paint.color = fillColor
            rect.set(0f, 0f, fillW, h.toFloat())
            canvas.drawRoundRect(rect, r, r, paint)
        }

        cache.put(key, bitmap)
        return bitmap
    }

    fun refreshButtonBitmap(
        context: Context,
        bgColor: Int,
        iconColor: Int,
        sizeDp: Int = 24,
        iconDp: Int = 13
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val key = "refresh:$bgColor:$iconColor:$sizeDp:$iconDp:$density"
        cache.get(key)?.let { return it }

        val sizePx = dpPx(density, sizeDp.toFloat())
        val iconPx = dpPx(density, iconDp.toFloat())
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        if (bgColor != 0) {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = bgColor
            }
            val c = sizePx / 2f
            canvas.drawCircle(c, c, c, bgPaint)
        }

        val icon = VectorIconDrawable(UiIcon.REFRESH, iconColor, strokeDp = 2.2f)
        val pad = ((sizePx - iconPx) / 2f).roundToInt()
        icon.setBounds(pad, pad, pad + iconPx, pad + iconPx)
        icon.draw(canvas)

        cache.put(key, bitmap)
        return bitmap
    }

    fun statusDotBitmap(
        context: Context,
        color: Int,
        sizeDp: Int = 6
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val key = "dot:$color:$sizeDp:$density"
        cache.get(key)?.let { return it }

        val sizePx = dpPx(density, sizeDp.toFloat()).coerceAtLeast(4)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }
        val c = sizePx / 2f
        canvas.drawCircle(c, c, c, paint)

        cache.put(key, bitmap)
        return bitmap
    }

    private fun dpPx(density: Float, dp: Float): Int = (dp * density).roundToInt().coerceAtLeast(1)

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha and 0xFF) shl 24)
}
