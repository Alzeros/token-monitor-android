package dev.tokenmonitor.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.time.LocalDate
import kotlin.math.hypot
import kotlin.math.roundToInt

internal class ActivityHeatmapView(
    context: Context,
    private val heatmap: ActivityHeatmap,
    private val palette: ThemePalette,
    private var selectedDate: LocalDate?,
    private val onSelectDate: (LocalDate?) -> Unit
) : View(context) {
    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private val cellSize = 11.5f * density
    private val cellGap = 3.5f * density
    private val step = cellSize + cellGap
    private val corner = 2.5f * density
    private val padLeft = 2f * density
    private val padRight = 8f * density
    private val padTop = 2f * density
    private val labelGap = 6f * density
    private val labelBand = 15f * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.textSecondary
        textSize = (10.5f * scaledDensity).coerceAtMost(13f * density)
    }
    private val rect = RectF()

    private var downX = 0f
    private var downY = 0f
    private var moved = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val cols = heatmap.columns.size.coerceAtLeast(1)
        val desiredW = (padLeft + cols * cellSize + (cols - 1) * cellGap + padRight).roundToInt()
        val gridH = 7f * cellSize + 6f * cellGap
        val desiredH = (padTop + gridH + labelGap + labelBand + 2f * density).roundToInt()
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            resolveSize(desiredH, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (heatmap.columns.isEmpty()) return

        val levels = palette.heatmapLevels
        val selectedStrokeColor = if (palette.isDark) Color.WHITE else palette.textPrimary

        heatmap.columns.forEachIndexed { colIdx, week ->
            val left = padLeft + colIdx * step
            week.cells.forEachIndexed { rowIdx, cell ->
                if (cell.isFuture) return@forEachIndexed
                val top = padTop + rowIdx * step
                rect.set(left, top, left + cellSize, top + cellSize)
                fillPaint.color = levels[cell.level.coerceIn(0, levels.lastIndex)]
                canvas.drawRoundRect(rect, corner, corner, fillPaint)

                if (cell.date == selectedDate) {
                    strokePaint.color = selectedStrokeColor
                    rect.inset(-0.5f * density, -0.5f * density)
                    canvas.drawRoundRect(rect, corner + 0.5f * density, corner + 0.5f * density, strokePaint)
                }
            }
        }

        // Draw month labels aligned beneath corresponding week columns
        val gridBottom = padTop + 7f * cellSize + 6f * cellGap
        val baseline = gridBottom + labelGap - labelPaint.ascent()
        val maxX = width.toFloat() - 2f * density
        for (marker in heatmap.monthLabels) {
            val rawX = padLeft + marker.weekIndex * step
            val textWidth = labelPaint.measureText(marker.label)
            val drawX = rawX.coerceAtMost((maxX - textWidth).coerceAtLeast(0f))
            canvas.drawText(marker.label, drawX, baseline, labelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(event.x - downX, event.y - downY) > touchSlop) {
                    moved = true
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    val tapped = hitTestCell(event.x, event.y)
                    if (tapped != null) {
                        val next = if (selectedDate == tapped.date) null else tapped.date
                        selectedDate = next
                        invalidate()
                        performClick()
                        onSelectDate(next)
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                moved = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun hitTestCell(x: Float, y: Float): HeatmapCell? {
        val rx = x - padLeft
        val ry = y - padTop
        if (rx < 0f || ry < 0f) return null
        val col = (rx / step).toInt()
        val row = (ry / step).toInt()
        if (col !in heatmap.columns.indices || row !in 0 until 7) return null
        val localX = rx - col * step
        val localY = ry - row * step
        if (localX > cellSize + cellGap * 0.5f || localY > cellSize + cellGap * 0.5f) return null
        val cell = heatmap.columns[col].cells[row]
        return cell.takeIf { !it.isFuture }
    }
}
