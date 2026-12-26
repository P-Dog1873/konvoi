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

	/** Without a [direction] in degrees clockwise from the top it is unknown or the rider stands still. */
	fun draw(look: Look, letter: Int, direction: Float?, size: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		canvas.drawColor(look.color.background)
		canvas.translate(size / 2f, size / 2f)
		canvas.scale(size / EDGE, size / EDGE)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.color.foreground }
		direction?.let { drawTip(canvas, it, paint) }
		when (look.symbol) {
			PinSymbol.TREE -> drawTree(canvas, paint)
			PinSymbol.CARD -> drawCard(canvas, paint, look.color.background)
			PinSymbol.SUN -> drawSun(canvas, paint)
			PinSymbol.MOON -> drawMoon(canvas, paint)
			PinSymbol.HELMET -> drawHelmet(canvas, paint, look.color.background)
			PinSymbol.LETTER -> drawLetter(canvas, letter, paint)
		}
		return bitmap
	}

	/** Round like on the map. */
	fun round(look: Look, name: String, direction: Float?, size: Int): Bitmap {
		val square = draw(look, look.letter(name), direction, size)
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

	/** Direction of travel, the symbol itself stays upright. */
	private fun drawTip(canvas: Canvas, direction: Float, paint: Paint) {
		val tip = Path().apply {
			moveTo(0f, -29f)
			lineTo(8f, -20f)
			lineTo(-8f, -20f)
			close()
		}
		canvas.save()
		canvas.rotate(direction)
		canvas.drawPath(tip, paint)
		canvas.restore()
	}

	private fun drawTree(canvas: Canvas, paint: Paint) {
		canvas.scale(0.92f, 0.92f)
		for ((top, bottom, width) in listOf(Triple(-18f, -6f, 9f), Triple(-11f, 3f, 12f), Triple(-3f, 12f, 15f))) {
			val branches = Path().apply {
				moveTo(0f, top)
				lineTo(width, bottom)
				lineTo(-width, bottom)
				close()
			}
			canvas.drawPath(branches, paint)
		}
		canvas.drawRect(-3f, 11f, 3f, 18f, paint)
	}

	/** Playing card with a spade. */
	private fun drawCard(canvas: Canvas, paint: Paint, background: Int) {
		canvas.scale(0.9f, 0.9f)
		canvas.drawRoundRect(-11.5f, -16f, 11.5f, 16f, 3.5f, 3.5f, paint)
		val spade = Path().apply {
			moveTo(0f, -10f)
			cubicTo(2f, -5f, 8.5f, -3f, 8.5f, 3f)
			cubicTo(8.5f, 7.5f, 3.5f, 8f, 1.2f, 5f)
			lineTo(3.5f, 10f)
			lineTo(-3.5f, 10f)
			lineTo(-1.2f, 5f)
			cubicTo(-3.5f, 8f, -8.5f, 7.5f, -8.5f, 3f)
			cubicTo(-8.5f, -3f, -2f, -5f, 0f, -10f)
			close()
		}
		canvas.drawPath(spade, Paint(paint).apply { color = background })
	}

	private fun drawSun(canvas: Canvas, paint: Paint) {
		canvas.scale(0.9f, 0.9f)
		canvas.drawCircle(0f, 0f, 8f, paint)
		val ray = Paint(paint).apply {
			strokeWidth = 3.5f
			strokeCap = Paint.Cap.ROUND
		}
		repeat(8) {
			canvas.drawLine(0f, -12f, 0f, -16f, ray)
			canvas.rotate(45f)
		}
	}

	private fun drawMoon(canvas: Canvas, paint: Paint) {
		val moon = Path().apply { addCircle(-1f, 0f, 15.5f, Path.Direction.CW) }
		moon.op(Path().apply { addCircle(6f, -4f, 12.5f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
		canvas.drawPath(moon, paint)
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

	/** Only a dot as long as there is no name. */
	private fun drawLetter(canvas: Canvas, letter: Int, paint: Paint) {
		if (letter == 0) {
			canvas.drawCircle(0f, 0f, 9f, paint)
			return
		}
		paint.textSize = 30f
		paint.textAlign = Paint.Align.CENTER
		paint.typeface = Typeface.DEFAULT_BOLD
		canvas.drawText(String(Character.toChars(letter)), 0f, -(paint.ascent() + paint.descent()) / 2, paint)
	}
}
