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

/**
 * Symbols a rider can choose, see [PinPainter].
 *
 * @property slot place in the transmitted number. Versions up to 0.9 show 0 as an arrow, 1 as a double
 * arrow, 2 as a helmet and 3 as the first letter of the name.
 */
enum class PinSymbol(val slot: Int, val title: Int) {
	TREE(0, R.string.symbol_tree),
	CARD(1, R.string.symbol_card),
	SUN(3, R.string.symbol_sun),
	MOON(4, R.string.symbol_moon),
	HELMET(2, R.string.symbol_helmet)
}

/** How a rider appears on the map of the other one. */
data class Look(val color: PinColor = PinColor.MAGENTA, val symbol: PinSymbol = PinSymbol.TREE) {

	/** Number from 1 to 25 for transmitting and storing. The first 16 have the same color in version 0.9. */
	val code: Int
		get() = if (symbol.slot < OLD_SYMBOLS) 1 + color.ordinal * OLD_SYMBOLS + symbol.slot else FIRST_NEW + color.ordinal

	companion object {
		private const val OLD_SYMBOLS = 4
		private const val FIRST_NEW = 21
		private val LOOKS = PinColor.entries.flatMap { color -> PinSymbol.entries.map { Look(color, it) } }.associateBy { it.code }

		/** Returns null for numbers this version does not know. */
		fun of(code: Int): Look? = LOOKS[code]
	}
}
