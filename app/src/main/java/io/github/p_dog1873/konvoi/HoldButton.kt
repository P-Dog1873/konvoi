// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * Button that reacts only after it was held for [HOLD_TIME]. It measures the time itself,
 * because animations end at once on phones where they are switched off.
 */
class HoldButton(context: Context, attributes: AttributeSet?) : View(context, attributes) {

	var onHeld: (() -> Unit)? = null

	var text = ""
		set(value) {
			field = value
			invalidate()
		}

	/** Fills the whole view like a normal button instead of a circle. */
	var isFlat = false
		set(value) {
			field = value
			invalidate()
		}

	private var pressTime: Long? = null
	private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PinImages.SOS_COLOR }
	private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = Color.WHITE
		style = Paint.Style.STROKE
		strokeCap = Paint.Cap.ROUND
	}
	private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }
	private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = Color.WHITE
		textAlign = Paint.Align.CENTER
		isFakeBoldText = true
	}

	override fun onTouchEvent(event: MotionEvent): Boolean {
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				parent.requestDisallowInterceptTouchEvent(true) // a shaking hand should not scroll
				performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
				pressTime = SystemClock.elapsedRealtime()
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pressTime = null
		}
		invalidate()
		return true
	}

	override fun onDetachedFromWindow() {
		pressTime = null
		super.onDetachedFromWindow()
	}

	override fun onDraw(canvas: Canvas) {
		val progress = pressTime?.let { (SystemClock.elapsedRealtime() - it).toFloat() / HOLD_TIME }
		if (isFlat) drawFlat(canvas, progress) else drawRound(canvas, progress)
		if (progress == null) {
			return
		} else if (progress < 1f) {
			postInvalidateOnAnimation()
		} else {
			pressTime = null
			performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
			post { onHeld?.invoke() }
		}
	}

	/** The inset is the one of the normal buttons next to it. */
	private fun drawFlat(canvas: Canvas, progress: Float?) {
		val density = resources.displayMetrics.density
		val left = 4 * density
		val top = 6 * density
		val right = width - left
		val bottom = height - top
		canvas.drawRoundRect(left, top, right, bottom, 2 * density, 2 * density, fill)
		if (progress != null) {
			canvas.drawRect(left, top, left + (right - left) * progress.coerceAtMost(1f), bottom, shine)
		}
		label.textSize = height * 0.32f
		canvas.drawText("SOS", width / 2f, height * 0.5f, label)
		label.textSize = height * 0.18f
		canvas.drawText(text, width / 2f, height * 0.76f, label)
	}

	private fun drawRound(canvas: Canvas, progress: Float?) {
		val size = minOf(width, height).toFloat()
		val x = width / 2f
		val y = height / 2f
		canvas.drawCircle(x, y, size * 0.46f, fill)

		label.textSize = size * 0.26f
		canvas.drawText("SOS", x, y + size * 0.05f, label)
		label.textSize = size * 0.07f
		canvas.drawText(text, x, y + size * 0.2f, label)

		if (progress == null) {
			return
		}
		ring.strokeWidth = size * 0.06f
		val radius = size * 0.43f
		canvas.drawArc(x - radius, y - radius, x + radius, y + radius, -90f, 360f * progress.coerceAtMost(1f), false, ring)
	}

	private companion object {
		const val HOLD_TIME = 3_000L
	}
}
