// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.roundToInt

/**
 * Where all riders of a group are, short enough for one field: arrows with the first letters of
 * the names, riders in the same direction share an arrow.
 *
 * @param room for the large line in font sizes, see [room]
 */
class GroupDirections(riders: List<Rider>, room: Float = USUAL_ROOM) {

	/** @property degrees clockwise from the top of the map, null if nobody knows at the moment */
	class Rider(val name: String, val color: PinColor, val degrees: Float?) {

		/** One of eight directions clockwise from the top. */
		val sector: Int? = degrees?.let { (normalizeDegrees(it) * ARROWS.length / 360f).roundToInt() % ARROWS.length }
	}

	/** Color and one of eight directions of every rider whose direction is known. */
	val marks: List<Pair<PinColor, Int>> = riders.mapNotNull { rider -> rider.sector?.let { rider.color to it } }

	/** Everybody with their direction, whoever has none is behind a question mark. */
	private val everybody: String

	/** For the large line, the most exact text that OsmAnd does not cut off. */
	val value: String

	init {
		val signs = signs(riders.map { it.name })
		val bySector = riders.indices.groupBy { riders[it].sector }
		val groups = (ARROWS.indices + null).mapNotNull { sector ->
			bySector[sector]?.let { (if (sector == null) UNKNOWN else ARROWS[sector].toString()) to it }
		}
		val names = groups.map { (arrow, numbers) -> arrow + numbers.joinToString("") { signs[it] } }
		val counts = groups.map { (arrow, numbers) -> "$arrow${numbers.size}" }
		val ahead = marks.count { (_, sector) -> sector in setOf(7, 0, 1) }
		val beside = marks.count { (_, sector) -> sector in setOf(2, 6) }
		val behind = marks.size - ahead - beside
		val sides = counted("↑" to ahead, "↔" to beside, "↓" to behind)
		val halves = counted("↑" to ahead + beside, "↓" to behind)
		everybody = names.joinToString(" ")
		val texts = listOf(names, counts, sides, halves).filter { it.isNotEmpty() }.flatMap { listOf(it.joinToString(" "), it.joinToString("")) }
		value = texts.firstOrNull { width(it) <= room } ?: texts.last()
	}

	/** For the small line, null if the large one tells everything. */
	val details: String? = everybody.takeIf { it.replace(" ", "") != value.replace(" ", "") }

	companion object {
		/** Old positions would only mislead, so whoever has not reported for a while has no direction. */
		fun of(convoy: Convoy, room: Float = USUAL_ROOM, directionTo: (Scene) -> Float?) = GroupDirections(
			convoy.present.map { Rider(it.name, it.look.color, if (it.isFresh) directionTo(it) else null) }, room
		)

		private const val ARROWS = "↑↗→↘↓↙←↖"
		private const val UNKNOWN = "?"

		private fun counted(vararg counts: Pair<String, Int>) = counts.filter { it.second > 0 }.map { "${it.first}${it.second}" }

		/** On a phone of usual width. */
		val USUAL_ROOM = room(411, 1f)
		private const val LETTER_SPACING = 0.04f

		/**
		 * Widest text OsmAnd 5.4 shows in a field of medium size, whatever is longer is cut off. The fields
		 * take up to 45 % of the screen, of which 68 dp go to the edges and the icon. The font has 36 sp.
		 */
		fun room(screenWidthDp: Int, fontScale: Float): Float = (screenWidthDp * 0.45f - 68) / (36 * fontScale)

		/** Roughly as wide as in the fonts of Android, never less. */
		fun width(text: String): Float = text.fold(0f) { sum, char ->
			sum + LETTER_SPACING + when (char) {
				' ' -> 0.25f
				'↑', '↓', '?' -> 0.5f
				'←', '→', '↔' -> 1f
				'↗', '↘', '↙', '↖' -> 0.75f
				'M', 'm' -> 0.875f
				'W' -> 0.89f
				'T' -> 0.6f
				'E', 'F', 'I', 'J', 'L' -> 0.57f
				'S', 'Z', 'Y', 'X', 'B', 'P', 'R', 'K' -> 0.63f
				else -> if (char.isLowerCase() || char.isDigit()) 0.57f else 0.7f
			}
		}

		/** First letter of every name, two letters where the first ones are the same. */
		fun signs(names: List<String>): List<String> {
			val first = names.map { sign(it, 1) }
			return names.indices.map { index -> if (first.count { it == first[index] } > 1) sign(names[index], 2) else first[index] }
		}

		private fun sign(name: String, length: Int): String {
			val text = name.trim()
			if (text.isEmpty()) {
				return UNKNOWN
			}
			val start = text.offsetByCodePoints(0, 1)
			return text.substring(0, start).uppercase() + text.substring(start, minOf(text.length, start + length - 1)).lowercase()
		}
	}
}
