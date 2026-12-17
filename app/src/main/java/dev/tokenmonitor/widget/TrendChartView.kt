package dev.tokenmonitor.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

internal class TrendChartView(
    context: Context,
    private val values: List<Double?>,
    private val average: Double?,
    private var selectedIndex: Int,
    private val palette: ThemePalette,
    private val style: TrendChartStyle = TrendChartStyle.BAR,
    private val onSelect: (Int) -> Unit
) : View(context) {
    private val density = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val avgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
    }
    private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val areaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        pathEffect = DashPathEffect(floatArrayOf(3.5f * density, 3.5f * density), 0f)
    }
    private val rect = RectF()
    private val linePath = Path()
    private val fillPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val topPad = 12f * density
        val baseline = h - 5f * density
        val usable = (baseline - topPad).coerceAtLeast(1f)
        val max = values.filterNotNull().maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        val step = w / values.size

        // Baseline
        linePaint.color = palette.border
        canvas.drawLine(0f, baseline, w, baseline, linePaint)

        // Average dashed line
        if (average != null && average > 0.0) {
            val avgY = (baseline - (average / max * usable).toFloat()).coerceIn(topPad, baseline - 2f * density)
            avgPaint.color = palette.chartAvgLine
            canvas.drawLine(0f, avgY, w, avgY, avgPaint)
        }

        if (style == TrendChartStyle.LINE) {
            drawLineChart(canvas, topPad, baseline, usable, max, step)
        } else {
            drawBarChart(canvas, topPad, baseline, usable, max, step)
        }
    }

    private fun drawBarChart(
        canvas: Canvas,
        topPad: Float,
        baseline: Float,
        usable: Float,
        max: Double,
        step: Float
    ) {
        val gapRatio = if (values.size > 14) 0.22f else 0.16f
        val corner = if (values.size > 14) 2f * density else 4.5f * density

        values.forEachIndexed { index, value ->
            val left = step * index + step * gapRatio
            val right = step * (index + 1) - step * gapRatio
            val isSelected = index == selectedIndex
            if (value == null) {
                barPaint.color = if (isSelected) palette.accent else palette.chartEmptyBar
                rect.set(left, baseline - 3f * density, right, baseline)
                canvas.drawRoundRect(rect, corner, corner, barPaint)
            } else {
                val barHeight = if (value == 0.0) {
                    4f * density
                } else {
                    (value / max * usable).toFloat().coerceAtLeast(6f * density)
                }
                val top = (baseline - barHeight).coerceAtLeast(topPad)
                barPaint.color = if (isSelected) palette.accent else palette.chartMutedBar
                rect.set(left, top, right, baseline)
                canvas.drawRoundRect(rect, corner, corner, barPaint)
                if (isSelected) {
                    val cx = (left + right) / 2f
                    val dotR = 2.6f * density
                    val dotY = (top - 5f * density).coerceAtLeast(dotR + 1f)
                    canvas.drawCircle(cx, dotY, dotR, barPaint)
                }
            }
        }
    }

    private fun drawLineChart(
        canvas: Canvas,
        topPad: Float,
        baseline: Float,
        usable: Float,
        max: Double,
        step: Float
    ) {
        // Compute coordinates for non-null points grouped into contiguous runs
        val points = arrayOfNulls<Pair<Float, Float>>(values.size)
        values.forEachIndexed { idx, value ->
            if (value != null) {
                val cx = step * idx + step / 2f
                val ratio = (value / max).toFloat().coerceIn(0f, 1f)
                val cy = (baseline - ratio * usable).coerceIn(topPad, baseline - 2f * density)
                points[idx] = cx to cy
            }
        }

        // Selected vertical guide line
        if (selectedIndex in values.indices) {
            val selX = step * selectedIndex + step / 2f
            guidePaint.color = palette.chartAvgLine
            canvas.drawLine(selX, topPad, selX, baseline, guidePaint)
        }

        val topAlpha = if (palette.isDark) 0x55 else 0x42
        val bottomAlpha = 0x05
        areaPaint.shader = LinearGradient(
            0f,
            topPad,
            0f,
            baseline,
            withAlpha(palette.accent, topAlpha),
            withAlpha(palette.accent, bottomAlpha),
            Shader.TileMode.CLAMP
        )
        curvePaint.color = palette.accent

        // Trace each contiguous non-null segment
        var i = 0
        while (i < points.size) {
            if (points[i] == null) {
                i++
                continue
            }
            val start = i
            while (i < points.size && points[i] != null) i++
            val end = i - 1
            if (end > start) {
                linePath.reset()
                fillPath.reset()
                val first = points[start]!!
                linePath.moveTo(first.first, first.second)
                fillPath.moveTo(first.first, baseline)
                fillPath.lineTo(first.first, first.second)
                for (k in start until end) {
                    val p1 = points[k]!!
                    val p2 = points[k + 1]!!
                    val midX = (p1.first + p2.first) / 2f
                    linePath.cubicTo(midX, p1.second, midX, p2.second, p2.first, p2.second)
                    fillPath.cubicTo(midX, p1.second, midX, p2.second, p2.first, p2.second)
                }
                val last = points[end]!!
                fillPath.lineTo(last.first, baseline)
                fillPath.close()
                canvas.drawPath(fillPath, areaPaint)
                canvas.drawPath(linePath, curvePaint)
            }
        }

        // Draw point markers (subtle dots for all active points, highlighted double-ring for selected)
        val regularR = if (values.size > 14) 2.0f * density else 3.0f * density
        points.forEachIndexed { idx, pt ->
            if (pt == null) {
                if (idx == selectedIndex) {
                    val cx = step * idx + step / 2f
                    barPaint.color = palette.accent
                    canvas.drawCircle(cx, baseline - 2f * density, 3.2f * density, barPaint)
                }
                return@forEachIndexed
            }
            val isSel = idx == selectedIndex
            if (isSel) {
                barPaint.color = withAlpha(palette.accent, 0x38)
                canvas.drawCircle(pt.first, pt.second, 7.5f * density, barPaint)
                barPaint.color = palette.accent
                canvas.drawCircle(pt.first, pt.second, 4.4f * density, barPaint)
                barPaint.color = palette.surface
                canvas.drawCircle(pt.first, pt.second, 2.0f * density, barPaint)
            } else {
                barPaint.color = palette.surface
                canvas.drawCircle(pt.first, pt.second, regularR + 1.1f * density, barPaint)
                barPaint.color = palette.accent
                canvas.drawCircle(pt.first, pt.second, regularR, barPaint)
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (values.isEmpty() || width <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                selectAt(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                selectAt(event.x)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    fun setSelectedIndex(index: Int) {
        if (index in values.indices && index != selectedIndex) {
            selectedIndex = index
            invalidate()
        }
    }

    override fun performClick(): Boolean = super.performClick()

    private fun selectAt(x: Float) {
        val index = ((x / width.toFloat()) * values.size).toInt().coerceIn(0, values.lastIndex)
        if (index != selectedIndex) {
            selectedIndex = index
            invalidate()
            onSelect(index)
        }
    }
}

internal class MiniSparkView(
    context: Context,
    private val values: List<Double?>,
    private val palette: ThemePalette,
    private val highlightIndex: Int? = null,
    private val averageValue: Double? = null
) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val avgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 3.5f * density), 0f)
    }
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty() || width <= 0 || height <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val topPad = 2f * density
        val usable = (h - topPad).coerceAtLeast(1f)
        val max = maxOf(
            values.filterNotNull().maxOrNull()?.takeIf { it > 0.0 } ?: 1.0,
            averageValue?.takeIf { it > 0.0 } ?: 0.0
        )

        if (averageValue != null && averageValue > 0.0) {
            val avgY = (h - (averageValue / max * usable).toFloat()).coerceIn(topPad, h - 3f * density)
            avgPaint.color = palette.chartAvgLine
            canvas.drawLine(0f, avgY, w, avgY, avgPaint)
        }

        val fallbackPeak = values.indices.maxByOrNull { values[it] ?: -1.0 } ?: -1
        val fallbackLast = values.indexOfLast { it != null }
        val step = w / values.size
        val gapRatio = when {
            values.size > 16 -> 0.14f
            values.size > 10 -> 0.15f
            else -> 0.16f
        }
        val barWidth = (step * (1f - 2f * gapRatio)).coerceAtMost(28f * density).coerceAtLeast(2f * density)
        val corner = when {
            values.size > 16 -> 1.8f * density
            values.size > 10 -> 2.5f * density
            else -> 3.5f * density
        }

        values.forEachIndexed { idx, v ->
            val cx = step * (idx + 0.5f)
            val left = cx - barWidth / 2f
            val right = cx + barWidth / 2f
            val highlighted = if (highlightIndex != null) {
                idx == highlightIndex
            } else {
                idx == fallbackPeak || idx == fallbackLast
            }
            if (v == null) {
                paint.color = palette.chartEmptyBar
                rect.set(left, h - 3f * density, right, h)
                canvas.drawRoundRect(rect, corner, corner, paint)
            } else {
                val barH = if (v <= 0.0) 4f * density else (v / max * usable).toFloat().coerceAtLeast(5f * density)
                paint.color = if (highlighted) palette.accent else palette.chartMutedBar
                rect.set(left, (h - barH).coerceAtLeast(topPad), right, h)
                canvas.drawRoundRect(rect, corner, corner, paint)
            }
        }
    }
}
