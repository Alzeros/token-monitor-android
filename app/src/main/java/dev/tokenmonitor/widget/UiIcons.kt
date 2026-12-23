package dev.tokenmonitor.widget

import android.graphics.*
import android.graphics.drawable.Drawable

internal enum class UiIcon {
    OVERVIEW,
    RANKING,
    DEVICES,
    QUOTA,
    TREND,
    REFRESH,
    SETTINGS,
    BACK,
    SORT,
    CHEVRON_DOWN,
    CHEVRON_UP,
    CHEVRON_RIGHT,
    PALETTE,
    SLIDERS,
    WIDGET,
    LINK,
    MERGE,
    UPDATE
}

internal class VectorIconDrawable(
    private val icon: UiIcon,
    color: Int,
    private val strokeDp: Float = 1.9f
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()

    fun setTintColor(color: Int) {
        paint.color = color
        fillPaint.color = color
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val size = minOf(b.width(), b.height()).toFloat()
        val scale = size / 24f
        val ox = b.left + (b.width() - size) / 2f
        val oy = b.top + (b.height() - size) / 2f
        paint.strokeWidth = strokeDp * scale
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(scale, scale)

        when (icon) {
            UiIcon.OVERVIEW -> {
                drawRoundBox(canvas, 3.2f, 3.2f, 10.2f, 10.2f, 2f)
                drawRoundBox(canvas, 13.8f, 3.2f, 20.8f, 10.2f, 2f)
                drawRoundBox(canvas, 3.2f, 13.8f, 10.2f, 20.8f, 2f)
                drawRoundBox(canvas, 13.8f, 13.8f, 20.8f, 20.8f, 2f)
            }
            UiIcon.RANKING -> {
                canvas.drawLine(5f, 19.5f, 5f, 11.5f, paint)
                canvas.drawLine(12f, 19.5f, 12f, 4.5f, paint)
                canvas.drawLine(19f, 19.5f, 19f, 8.5f, paint)
                canvas.drawLine(3f, 19.5f, 21f, 19.5f, paint)
            }
            UiIcon.DEVICES -> {
                drawRoundBox(canvas, 3f, 4.5f, 21f, 16f, 2.2f)
                canvas.drawLine(8.5f, 20f, 15.5f, 20f, paint)
                canvas.drawLine(12f, 16f, 12f, 20f, paint)
            }
            UiIcon.QUOTA -> {
                canvas.drawCircle(12f, 12f, 8.6f, paint)
                canvas.drawLine(12f, 7.2f, 12f, 12f, paint)
                canvas.drawLine(12f, 12f, 15.6f, 14.2f, paint)
            }
            UiIcon.TREND -> {
                path.reset()
                path.moveTo(3.5f, 17f)
                path.lineTo(9f, 11.5f)
                path.lineTo(13.2f, 15f)
                path.lineTo(20.5f, 7.2f)
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo(15.5f, 7.2f)
                path.lineTo(20.5f, 7.2f)
                path.lineTo(20.5f, 12.2f)
                canvas.drawPath(path, paint)
            }
            UiIcon.REFRESH -> {
                rect.set(4.2f, 4.2f, 19.8f, 19.8f)
                canvas.drawArc(rect, -45f, 290f, false, paint)
                path.reset()
                path.moveTo(16.2f, 4.2f)
                path.lineTo(19.6f, 6.2f)
                path.lineTo(17.5f, 9.6f)
                canvas.drawPath(path, paint)
            }
            UiIcon.SETTINGS -> {
                canvas.drawCircle(12f, 12f, 3.2f, paint)
                canvas.drawCircle(12f, 12f, 7.2f, paint)
                for (i in 0 until 8) {
                    val angle = Math.toRadians(i * 45.0)
                    val sx = 12f + (7.2f * Math.cos(angle)).toFloat()
                    val sy = 12f + (7.2f * Math.sin(angle)).toFloat()
                    val ex = 12f + (9.6f * Math.cos(angle)).toFloat()
                    val ey = 12f + (9.6f * Math.sin(angle)).toFloat()
                    canvas.drawLine(sx, sy, ex, ey, paint)
                }
            }
            UiIcon.BACK -> {
                path.reset()
                path.moveTo(15f, 5.5f)
                path.lineTo(8.5f, 12f)
                path.lineTo(15f, 18.5f)
                canvas.drawPath(path, paint)
            }
            UiIcon.SORT -> {
                path.reset()
                path.moveTo(8f, 5f); path.lineTo(8f, 19f)
                path.moveTo(5f, 8.2f); path.lineTo(8f, 5f); path.lineTo(11f, 8.2f)
                path.moveTo(16f, 5f); path.lineTo(16f, 19f)
                path.moveTo(13f, 15.8f); path.lineTo(16f, 19f); path.lineTo(19f, 15.8f)
                canvas.drawPath(path, paint)
            }
            UiIcon.CHEVRON_DOWN -> {
                path.reset()
                path.moveTo(6.5f, 9.5f)
                path.lineTo(12f, 15f)
                path.lineTo(17.5f, 9.5f)
                canvas.drawPath(path, paint)
            }
            UiIcon.CHEVRON_UP -> {
                path.reset()
                path.moveTo(6.5f, 14.5f)
                path.lineTo(12f, 9f)
                path.lineTo(17.5f, 14.5f)
                canvas.drawPath(path, paint)
            }
            UiIcon.CHEVRON_RIGHT -> {
                path.reset()
                path.moveTo(9.5f, 6.5f)
                path.lineTo(15f, 12f)
                path.lineTo(9.5f, 17.5f)
                canvas.drawPath(path, paint)
            }
            UiIcon.PALETTE -> {
                canvas.drawCircle(12f, 12f, 8.5f, paint)
                canvas.drawCircle(9f, 9.5f, 1.3f, fillPaint)
                canvas.drawCircle(14.5f, 9f, 1.3f, fillPaint)
                canvas.drawCircle(8.5f, 14.5f, 1.3f, fillPaint)
                canvas.drawCircle(15f, 14.5f, 1.6f, fillPaint)
            }
            UiIcon.SLIDERS -> {
                canvas.drawLine(4f, 7f, 20f, 7f, paint)
                canvas.drawLine(4f, 12f, 20f, 12f, paint)
                canvas.drawLine(4f, 17f, 20f, 17f, paint)
                canvas.drawCircle(9f, 7f, 2f, fillPaint)
                canvas.drawCircle(15.5f, 12f, 2f, fillPaint)
                canvas.drawCircle(10.5f, 17f, 2f, fillPaint)
            }
            UiIcon.WIDGET -> {
                drawRoundBox(canvas, 3.5f, 4f, 20.5f, 11f, 2.2f)
                drawRoundBox(canvas, 3.5f, 14f, 10.5f, 20f, 2f)
                drawRoundBox(canvas, 13.5f, 14f, 20.5f, 20f, 2f)
            }
            UiIcon.LINK -> {
                drawRoundBox(canvas, 3.5f, 8.5f, 12.5f, 15.5f, 3.5f)
                drawRoundBox(canvas, 11.5f, 8.5f, 20.5f, 15.5f, 3.5f)
            }
            UiIcon.MERGE -> {
                canvas.drawCircle(6.5f, 6.5f, 2.3f, paint)
                canvas.drawCircle(6.5f, 17.5f, 2.3f, paint)
                canvas.drawCircle(18f, 12f, 2.3f, paint)
                path.reset()
                path.moveTo(8.8f, 6.5f)
                path.quadTo(12.5f, 6.5f, 13.2f, 12f)
                path.moveTo(8.8f, 17.5f)
                path.quadTo(12.5f, 17.5f, 13.2f, 12f)
                path.moveTo(13.2f, 12f)
                path.lineTo(15.7f, 12f)
                canvas.drawPath(path, paint)
            }
            UiIcon.UPDATE -> {
                path.reset()
                path.moveTo(12f, 4.5f)
                path.lineTo(12f, 15f)
                path.moveTo(8f, 11.2f)
                path.lineTo(12f, 15.2f)
                path.lineTo(16f, 11.2f)
                path.moveTo(4.5f, 16.5f)
                path.lineTo(4.5f, 18.8f)
                path.quadTo(4.5f, 20f, 5.7f, 20f)
                path.lineTo(18.3f, 20f)
                path.quadTo(19.5f, 20f, 19.5f, 18.8f)
                path.lineTo(19.5f, 16.5f)
                canvas.drawPath(path, paint)
            }
        }
        canvas.restore()
    }

    private fun drawRoundBox(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float) {
        rect.set(l, t, r, b)
        canvas.drawRoundRect(rect, radius, radius, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        fillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        fillPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
