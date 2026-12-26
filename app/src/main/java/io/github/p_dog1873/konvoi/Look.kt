// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Colors a rider can choose. Red is missing because it stands for SOS, blue and green because they
 * get lost on the map. New ones go to the end, the place in the list is transmitted.
 */
enum class PinColor(val background: Int, val foreground: Int, val title: Int) {
	MAGENTA(0xFFC2185B.toInt(), 0xFFFFFFFF.toInt(), R.string.color_magenta),
	VIOLET(0xFF6A1B9A.toInt(), 0xFFFFFFFF.toInt(), R.string.color_violet),
	TEAL(0xFF00707F.toInt(), 0xFFFFFFFF.toInt(), R.string.color_teal),
	BLACK(0xFF212121.toInt(), 0xFFFFD600.toInt(), R.string.color_black),
	ORANGE(0xFFFF8F00.toInt(), 0xFF212121.toInt(), R.string.color_orange)
}

/** Symbols a rider can choose, see [PinPainter]. */
enum class PinSymbol(val title: Int) {
	ARROW(R.string.symbol_arrow),
	DOUBLE_ARROW(R.string.symbol_double_arrow),
	HELMET(R.string.symbol_helmet),
	LETTER(R.string.symbol_letter)
}

/** How a rider appears on the map of the other one. */
data class Look(val color: PinColor = PinColor.MAGENTA, val symbol: PinSymbol = PinSymbol.ARROW) {

	/** Number from 1 to 20 for transmitting and storing. */
	val code: Int
		get() = 1 + color.ordinal * SYMBOLS + symbol.ordinal

	companion object {
		private const val SYMBOLS = 4

		/** Returns null for numbers this version does not know. */
		fun of(code: Int): Look? {
			if (code < 1) {
				return null
			}
			val color = PinColor.entries.getOrNull((code - 1) / SYMBOLS) ?: return null
			return Look(color, PinSymbol.entries[(code - 1) % SYMBOLS])
		}
	}
}
