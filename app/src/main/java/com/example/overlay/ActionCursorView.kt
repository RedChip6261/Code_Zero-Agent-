package com.example.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.example.core.ActionCursorEvent

/**
 * Lightweight, non-touchable animated cursor overlay showing exact tap/swipe/scroll targets
 * while Code_Zero interacts with Android apps (Skydive-style visual action feedback).
 */
class ActionCursorView(context: Context) : View(context) {

    private var currentEvent: ActionCursorEvent? = null
    private var progress: Float = 0f
    private var animator: ValueAnimator? = null

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.parseColor("#22D3EE")
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F59E0B")
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#8822D3EE")
    }

    fun showAction(event: ActionCursorEvent) {
        currentEvent = event
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (event.endX != null) 480L else 420L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun clear() {
        animator?.cancel()
        currentEvent = null
        progress = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val ev = currentEvent ?: return
        if (progress >= 1f) return

        val alpha = ((1f - progress) * 255).toInt().coerceIn(0, 255)
        ringPaint.alpha = alpha
        dotPaint.alpha = alpha
        trailPaint.alpha = alpha

        val ex = ev.endX
        val ey = ev.endY
        if (ex != null && ey != null) {
            val cx = ev.x + (ex - ev.x) * progress
            val cy = ev.y + (ey - ev.y) * progress
            canvas.drawLine(ev.x, ev.y, cx, cy, trailPaint)
            canvas.drawCircle(cx, cy, 18f, dotPaint)
            canvas.drawCircle(cx, cy, 28f + progress * 24f, ringPaint)
        } else {
            val ringRadius = 18f + progress * 46f
            canvas.drawCircle(ev.x, ev.y, ringRadius, ringPaint)
            canvas.drawCircle(ev.x, ev.y, 12f * (1f - progress * 0.4f), dotPaint)
        }
    }
}
