// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface

/** Draws riders the way they look on the map. OsmAnd cuts a circle out of the picture. */
object PinPainter {

	/** Edge of the picture in the units of the drawings, whose origin is the center. */
	private const val EDGE = 62f
	private const val BEHIND = 140 // of 255

	/** Sign for a rider with [name] if the look shows a letter, otherwise 0. */
	fun letter(look: Look, name: String): Int {
		val text = name.trim()
		return if (look.symbol != PinSymbol.LETTER || text.isEmpty()) 0 else Character.toUpperCase(text.codePointAt(0))
	}

	/** Without a [direction] in degrees clockwise from the top it is unknown or the rider stands still. */
	fun draw(look: Look, letter: Int, direction: Float?, size: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		canvas.drawColor(look.color.background)
		canvas.translate(size / 2f, size / 2f)
		canvas.scale(size / EDGE, size / EDGE)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.color.foreground }
		when (look.symbol) {
			PinSymbol.ARROW -> if (direction == null) drawDot(canvas, paint) else turned(canvas, direction) {
				canvas.drawPath(arrow(EDGE * 0.62f), paint)
			}
			PinSymbol.DOUBLE_ARROW -> if (direction == null) drawDot(canvas, paint) else turned(canvas, direction) {
				canvas.save()
				canvas.translate(-10f, 8f)
				canvas.drawPath(arrow(EDGE * 0.4f), Paint(paint).apply { alpha = BEHIND })
				canvas.restore()
				canvas.translate(7f, -4f)
				canvas.drawPath(arrow(EDGE * 0.52f), paint)
			}
			PinSymbol.HELMET -> {
				direction?.let { drawTip(canvas, it, paint) }
				drawHelmet(canvas, paint, look.color.background)
			}
			PinSymbol.LETTER -> {
				direction?.let { drawTip(canvas, it, paint) }
				drawLetter(canvas, letter, paint)
			}
		}
		return bitmap
	}

	/** Round like on the map. */
	fun round(look: Look, name: String, direction: Float?, size: Int): Bitmap {
		val square = draw(look, letter(look, name), direction, size)
		val round = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
		Canvas(round).drawCircle(size / 2f, size / 2f, size / 2f, paint)
		return round
	}

	/** Arrow upwards around the origin. */
	fun arrow(length: Float) = Path().apply {
		moveTo(0f, -length * 0.5f)
		lineTo(length * 0.3f, length * 0.42f)
		lineTo(0f, length * 0.24f)
		lineTo(-length * 0.3f, length * 0.42f)
		close()
	}

	private fun turned(canvas: Canvas, direction: Float, draw: () -> Unit) {
		canvas.save()
		canvas.rotate(direction)
		draw()
		canvas.restore()
	}

	private fun drawDot(canvas: Canvas, paint: Paint) = canvas.drawCircle(0f, 0f, EDGE * 0.2f, paint)

	/** Direction of a symbol that stays upright. */
	private fun drawTip(canvas: Canvas, direction: Float, paint: Paint) = turned(canvas, direction) {
		val tip = Path().apply {
			moveTo(0f, -29f)
			lineTo(8f, -20f)
			lineTo(-8f, -20f)
			close()
		}
		canvas.drawPath(tip, paint)
	}

	private fun drawHelmet(canvas: Canvas, paint: Paint, background: Int) {
		canvas.scale(0.9f, 0.9f)
		val shell = Path().apply {
			moveTo(-15f, 9f)
			cubicTo(-18f, -10f, -6f, -15f, 2f, -14f)
			cubicTo(12f, -13f, 16f, -5f, 15f, 3f)
			lineTo(15f, 9f)
			quadTo(15f, 12f, 12f, 12f)
			lineTo(-10f, 12f)
			quadTo(-14f, 12f, -15f, 9f)
			close()
		}
		canvas.drawPath(shell, paint)
		val visor = Path().apply {
			moveTo(1f, -5f)
			lineTo(14f, -5f)
			quadTo(16f, 0f, 15f, 4f)
			lineTo(4f, 4f)
			quadTo(0f, 3f, 1f, -5f)
			close()
		}
		canvas.drawPath(visor, Paint(paint).apply { color = background })
	}

	private fun drawLetter(canvas: Canvas, letter: Int, paint: Paint) {
		if (letter == 0) {
			drawDot(canvas, paint)
			return
		}
		paint.textSize = 30f
		paint.textAlign = Paint.Align.CENTER
		paint.typeface = Typeface.DEFAULT_BOLD
		canvas.drawText(String(Character.toChars(letter)), 0f, -(paint.ascent() + paint.descent()) / 2, paint)
	}
}
