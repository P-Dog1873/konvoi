// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout

/** One row with the symbols, always black, and one with the chosen symbol in every color, the way the other rider sees it. */
class LookPicker(context: Context, attributes: AttributeSet?) : LinearLayout(context, attributes) {

	var onPicked: (Look) -> Unit = {}

	private val density = resources.displayMetrics.density
	private var look = Look()
	private var name = ""
	private val symbols = PinSymbol.entries.associateWith { symbol ->
		Tile(context, context.getString(symbol.title)) { pick(look.copy(symbol = symbol)) }
	}
	private val colors = PinColor.entries.associateWith { color ->
		Tile(context, context.getString(color.title)) { pick(look.copy(color = color)) }
	}

	init {
		orientation = VERTICAL
		addRow(symbols.values)
		addRow(colors.values)
	}

	/** @param name of this rider, for the letter */
	fun show(look: Look, name: String) {
		this.look = look
		this.name = name
		symbols.forEach { (symbol, tile) -> tile.show(Look(PinColor.BLACK, symbol), symbol == look.symbol) }
		colors.forEach { (color, tile) -> tile.show(look.copy(color = color), color == look.color) }
	}

	private fun pick(look: Look) {
		show(look, name)
		onPicked(look)
	}

	private fun addRow(tiles: Collection<Tile>) {
		val row = LinearLayout(context)
		row.weightSum = PinSymbol.entries.size.toFloat() // the longer row, so the tiles are the same size in both
		for (tile in tiles) {
			row.addView(tile, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = (GAP * density).toInt() })
		}
		addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = (GAP * density).toInt() })
	}

	private inner class Tile(context: Context, description: String, onClick: () -> Unit) : View(context) {

		private val picture = Paint(Paint.ANTI_ALIAS_FLAG)
		private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = 0xFFFFFFFF.toInt() // like the frame OsmAnd puts around it
		}
		private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = context.getColor(R.color.brand)
			style = Paint.Style.STROKE
			strokeWidth = RING * density
		}

		init {
			contentDescription = description
			setOnClickListener { onClick() }
		}

		fun show(look: Look, isChosen: Boolean) {
			isSelected = isChosen
			val size = ((TILE - 2 * INSET) * density).toInt()
			val bitmap = PinPainter.draw(look, look.letter(name), DIRECTION, size)
			picture.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
			invalidate()
		}

		/** Shrinks on narrow screens. */
		override fun onMeasure(widthSpec: Int, heightSpec: Int) {
			val size = minOf(MeasureSpec.getSize(widthSpec), (TILE * density).toInt())
			setMeasuredDimension(size, size)
		}

		override fun onDraw(canvas: Canvas) {
			val center = width / 2f
			val inset = INSET * density
			val radius = center - inset
			val full = (TILE / 2f - INSET) * density
			if (isSelected) {
				canvas.drawCircle(center, center, center - ring.strokeWidth / 2, ring)
			}
			canvas.drawCircle(center, center, radius + RIM * density, rim)
			canvas.save()
			canvas.translate(inset, inset)
			canvas.scale(radius / full, radius / full)
			canvas.drawCircle(full, full, full, picture)
			canvas.restore()
		}
	}

	private companion object {
		const val TILE = 60
		const val GAP = 4
		const val INSET = 7
		const val RING = 3
		const val RIM = 1.5f
		const val DIRECTION = 45f
	}
}
