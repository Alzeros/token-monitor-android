package dev.tokenmonitor.widget

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

internal class PullRefreshLayout(
    context: Context,
    private val contentScroll: ScrollView,
    private var palette: ThemePalette,
    private val onRefresh: () -> Unit
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).roundToInt()

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerDistance = dp(64).toFloat()
    private val maxPull = dp(104).toFloat()
    private val restingOffset = dp(48).toFloat()

    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var pullOffset = 0f
    private var refreshing = false

    private val pill: LinearLayout
    private val iconView: ImageView
    private val iconDrawable = VectorIconDrawable(UiIcon.REFRESH, palette.accent, 2.1f)
    private val labelView: TextView
    private var spinner: ObjectAnimator? = null

    init {
        clipChildren = false
        addView(contentScroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(7), dp(14), dp(7))
            elevation = dp(4).toFloat()
            alpha = 0f
            translationY = -dp(48).toFloat()
        }
        iconView = ImageView(context).apply {
            setImageDrawable(iconDrawable)
            layoutParams = LinearLayout.LayoutParams(dp(16), dp(16)).apply { marginEnd = dp(6) }
        }
        labelView = TextView(context).apply {
            textSize = 12f
            includeFontPadding = false
            text = "下拉刷新"
        }
        pill.addView(iconView)
        pill.addView(labelView)
        addView(
            pill,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                .apply { topMargin = dp(8) }
        )
        applyPalette(palette)
    }

    fun applyPalette(newPalette: ThemePalette) {
        palette = newPalette
        pill.background = GradientDrawable().apply {
            setColor(palette.surface)
            cornerRadius = dp(99).toFloat()
            setStroke(dp(1), palette.border)
        }
        iconDrawable.setTintColor(palette.accent)
        labelView.setTextColor(palette.textPrimary)
    }

    fun setRefreshing(active: Boolean) {
        if (refreshing == active) return
        refreshing = active
        if (active) {
            labelView.text = "正在同步…"
            pill.animate().cancel()
            pill.animate().alpha(1f).translationY(dp(4).toFloat()).setDuration(180).start()
            contentScroll.animate().translationY(restingOffset).setDuration(180).start()
            startSpin()
        } else {
            stopSpin()
            pullOffset = 0f
            pill.animate().cancel()
            pill.animate().alpha(0f).translationY(-dp(48).toFloat()).setDuration(180).start()
            contentScroll.animate().translationY(0f).setDuration(180).start()
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (refreshing || contentScroll.scrollY > 0) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = ev.x
                startY = ev.y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - startX
                val dy = ev.y - startY
                if (dy > touchSlop && dy > abs(dx) * 1.4f && contentScroll.scrollY == 0) {
                    dragging = true
                    startY = ev.y
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (refreshing) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dy = (ev.y - startY).coerceAtLeast(0f)
                pullOffset = (dy * 0.48f).coerceAtMost(maxPull)
                val progress = (pullOffset / triggerDistance).coerceIn(0f, 1f)
                contentScroll.translationY = pullOffset
                pill.alpha = progress
                pill.translationY = -dp(36) + (dp(40) * progress)
                iconView.rotation = progress * 270f
                labelView.text = if (pullOffset >= triggerDistance) "释放立即刷新" else "下拉刷新"
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                if (pullOffset >= triggerDistance) {
                    setRefreshing(true)
                    onRefresh()
                } else {
                    pullOffset = 0f
                    pill.animate().alpha(0f).translationY(-dp(48).toFloat()).setDuration(160).start()
                    contentScroll.animate().translationY(0f).setDuration(160).start()
                }
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun startSpin() {
        spinner?.cancel()
        spinner = ObjectAnimator.ofFloat(iconView, "rotation", iconView.rotation, iconView.rotation + 360f).apply {
            duration = 800L
            repeatCount = ObjectAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun stopSpin() {
        spinner?.cancel()
        spinner = null
        iconView.rotation = 0f
    }

    override fun onDetachedFromWindow() {
        stopSpin()
        super.onDetachedFromWindow()
    }
}
