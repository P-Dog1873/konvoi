// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.roundToInt

/**
 * Where all riders of a group are, short enough for one field: arrows with the first letters of
 * the names, riders in the same direction share an arrow.
 *
 * @param room for the large line in font sizes, see [room]
 * @param lineRoom for both lines next to each other in font sizes of the small one, see [lineRoom]
 */
class GroupDirections(riders: List<Rider>, room: Float = USUAL_ROOM, lineRoom: Float = USUAL_LINE_ROOM) {

	/** @property degrees clockwise from the top of the map, null if nobody knows at the moment */
	class Rider(val name: String, val color: PinColor, val degrees: Float?) {

		/** One of eight directions clockwise from the top. */
		val sector: Int? = degrees?.let { (normalizeDegrees(it) * ARROWS.length / 360f).roundToInt() % ARROWS.length }
	}

	/** Color and one of eight directions of every rider whose direction is known. */
	val marks: List<Pair<PinColor, Int>> = riders.mapNotNull { rider -> rider.sector?.let { rider.color to it } }

	/** For the large line, the most exact text that OsmAnd does not cut off. */
	val value: String

	/** For the small line, null if the large one tells everything. Nobody may be missing, so it gets less exact before OsmAnd cuts it off. */
	val details: String?

	init {
		val signs = signs(riders.map { it.name })
		val bySector = riders.indices.groupBy { riders[it].sector }
		// whoever has no direction comes first, because OsmAnd cuts off the end
		val groups = (listOf(null) + ARROWS.indices).mapNotNull { sector ->
			bySector[sector]?.let { (if (sector == null) UNKNOWN else ARROWS[sector].toString()) to it }
		}
		val names = groups.map { (arrow, numbers) -> arrow + numbers.joinToString("") { signs[it] } }
		val counts = groups.map { (arrow, numbers) -> "$arrow${numbers.size}" }
		val ahead = marks.count { (_, sector) -> sector in AHEAD }
		val beside = marks.count { (_, sector) -> sector in BESIDE }
		val behind = marks.size - ahead - beside
		val sides = counted("↑" to ahead, "↔" to beside, "↓" to behind)
		val halves = counted("↑" to ahead + beside, "↓" to behind)
		val texts = spacedAndTight(names, counts, sides, halves)
		value = texts.firstOrNull { width(it) <= room } ?: texts.last()

		fun named(vararg arrows: Pair<String, Set<Int?>>) = arrows.mapNotNull { (arrow, sectors) ->
			riders.indices.filter { riders[it].sector in sectors }.takeIf { it.isNotEmpty() }?.let { found -> arrow + found.joinToString("") { signs[it] } }
		}
		val nameSides = named(UNKNOWN to setOf(null), "↑" to AHEAD, "↔" to BESIDE, "↓" to BEHIND)
		val nameHalves = named(UNKNOWN to setOf(null), "↑" to AHEAD + BESIDE, "↓" to BEHIND)
		val lines = spacedAndTight(names, nameSides, nameHalves)
		details = if (names.joinToString("") == value.replace(" ", "")) null
		else lines.firstOrNull { width(value) * LARGE_TO_SMALL + width(it) <= lineRoom } ?: lines.last()
	}

	companion object {
		/** Old positions would only mislead, so whoever has not reported for a while has no direction. */
		fun of(convoy: Convoy, room: Float = USUAL_ROOM, lineRoom: Float = USUAL_LINE_ROOM, directionTo: (Scene) -> Float?) = GroupDirections(
			convoy.present.map { Rider(it.name, it.look.color, if (it.isFresh) directionTo(it) else null) }, room, lineRoom
		)

		private const val ARROWS = "↑↗→↘↓↙←↖"
		private const val UNKNOWN = "?"

		/** Numbers of the [ARROWS]. */
		private val AHEAD = setOf<Int?>(7, 0, 1)
		private val BESIDE = setOf<Int?>(2, 6)
		private val BEHIND = setOf<Int?>(3, 4, 5)

		/** Every text with and without spaces, the most exact one first. */
		private fun spacedAndTight(vararg texts: List<String>) =
			texts.filter { it.isNotEmpty() }.flatMap { listOf(it.joinToString(" "), it.joinToString("")) }

		private fun counted(vararg counts: Pair<String, Int>) = counts.filter { it.second > 0 }.map { "${it.first}${it.second}" }

		/** On a phone of usual width. */
		val USUAL_ROOM = room(411, 1f)
		val USUAL_LINE_ROOM = lineRoom(411, 1f)
		private const val LETTER_SPACING = 0.04f

		/**
		 * Widest text OsmAnd 5.4 shows in a field of medium size, whatever is longer is cut off. The fields
		 * take up to 45 % of the screen, of which 68 dp go to the edges and the icon. The font has 36 sp.
		 */
		fun room(screenWidthDp: Int, fontScale: Float): Float = (screenWidthDp * 0.45f - 68) / (36 * fontScale)

		/** In a small field both lines are next to each other, the large one in 23 sp and the other one in 15 sp. */
		private const val LARGE_TO_SMALL = 1.5f

		/** Like [room] for a small field, where 41 dp go to the edges, the icon and the gap between the lines. */
		fun lineRoom(screenWidthDp: Int, fontScale: Float): Float = (screenWidthDp * 0.45f - 41) / (15.2f * fontScale)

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
