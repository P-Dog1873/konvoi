// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupDirectionsTest {

	/** Riders with their direction, null for unknown. */
	private fun of(vararg riders: Pair<String, Int?>) = GroupDirections(riders.mapIndexed { index, (name, degrees) ->
		GroupDirections.Rider(name, PinColor.entries[index], degrees?.toFloat())
	})

	private fun text(vararg riders: Pair<String, Int?>) = of(*riders).run { listOfNotNull(value, details).joinToString("/") }

	@Test
	fun `riders in the same direction share an arrow`() {
		assertEquals("↑MTE", text("Max" to 0, "Tom" to 10, "Eva" to 350))
		assertEquals("↑T ↓E", text("Tom" to 0, "Eva" to 180))
		assertEquals("↑MT↓E", text("Max" to 0, "Tom" to 0, "Eva" to 180))
	}

	@Test
	fun `every direction has its arrow`() {
		val arrows = (0 until 360 step 45).joinToString("") { text("Max" to it).removeSuffix("M") }
		assertEquals("↑↗→↘↓↙←↖", arrows)
		assertEquals("↑M", text("Max" to 22))
		assertEquals("↗M", text("Max" to 23))
		assertEquals("↑M", text("Max" to 338))
		assertEquals("↑M", text("Max" to 360))
		assertEquals("↑M", text("Max" to -10))
	}

	@Test
	fun `scattered riders are counted and listed in the small line`() {
		assertEquals("↑1 ↓2/↑M ↘T ↓E", text("Max" to 0, "Tom" to 135, "Eva" to 180))
		assertEquals("↑3 ↓1/↑M ↔TK ↓E", text("Max" to 0, "Tom" to 90, "Eva" to 180, "Kim" to 270))
		assertEquals("↑4/↑MTEK", text("Max" to 0, "Tom" to 0, "Eva" to 0, "Kim" to 0))
		// whoever is beside is neither ahead nor behind
		assertEquals("↔2/→M ←T", text("Max" to 90, "Tom" to 270))
		assertEquals("↑1 ↔2/↑M→T←E", text("Max" to 0, "Tom" to 90, "Eva" to 270))
		// two directions keep their arrows
		assertEquals("?1 →2/?E →MT", text("Max" to 90, "Tom" to 90, "Eva" to null))
		assertEquals("↗2 ↓2/↗MT ↓EK", text("Max" to 45, "Tom" to 45, "Eva" to 180, "Kim" to 180))
	}

	@Test
	fun `small line gets less exact before somebody is cut off`() {
		fun details(screen: Int, vararg riders: Pair<String, Int?>) = GroupDirections(riders.mapIndexed { index, (name, degrees) ->
			GroupDirections.Rider(name, PinColor.entries[index], degrees?.toFloat())
		}, GroupDirections.room(screen, 1f), GroupDirections.lineRoom(screen, 1f)).details
		val scattered = arrayOf<Pair<String, Int?>>("Max" to 0, "Tom" to 90, "Eva" to 180, "Kim" to 270)
		assertEquals("↑M→T↓E←K", details(540, *scattered))
		assertEquals("↑MTK ↓E", details(375, *scattered))
		assertEquals("?K↑M↗T↓E", details(411, "Max" to 0, "Tom" to 45, "Eva" to 180, "Kim" to null))
	}

	@Test
	fun `nobody gets lost and nothing is cut off`() {
		val names = listOf("Max", "Mia", "Wim", "Walter")
		val directions = listOf<Int?>(null) + (0 until 360 step 45)
		for (a in directions) for (b in directions) for (c in directions) for (d in directions) {
			val group = of(names[0] to a, names[1] to b, names[2] to c, names[3] to d)
			val all = group.details ?: group.value
			for (sign in listOf("Ma", "Mi", "Wi", "Wa")) {
				assertTrue("$sign missing in $all", sign in all)
			}
			assertTrue("${group.value} is too wide", GroupDirections.width(group.value) <= GroupDirections.USUAL_ROOM)
		}
	}

	@Test
	fun `narrow screens and large fonts get the short text`() {
		fun value(screen: Int, fontScale: Float) = GroupDirections(listOf(
			GroupDirections.Rider("Max", PinColor.MAGENTA, 0f), GroupDirections.Rider("Tom", PinColor.TEAL, 0f),
			GroupDirections.Rider("Eva", PinColor.ORANGE, 180f)
		), GroupDirections.room(screen, fontScale)).value
		assertEquals("↑MT↓E", value(411, 1f))
		assertEquals("↑2 ↓1", value(360, 1f))
		assertEquals("↑2 ↓1", value(411, 1.15f))
		assertEquals("↑MT ↓E", value(800, 1f))
	}

	@Test
	fun `whoever has no direction is behind a question mark`() {
		assertEquals("?T ↑M", text("Max" to 0, "Tom" to null))
		assertEquals("?MT", text("Max" to null, "Tom" to null))
		assertEquals(1, of("Max" to 0, "Tom" to null).marks.size)
	}

	@Test
	fun `same first letters get a second one`() {
		assertEquals(listOf("Ma", "Mi", "T"), GroupDirections.signs(listOf("Max", "Mia", "Tom")))
		assertEquals(listOf("M", "?"), GroupDirections.signs(listOf(" max", "")))
		assertEquals(listOf("Al", "A"), GroupDirections.signs(listOf("Alex", "A")))
		assertEquals(listOf("Ö", "😀"), GroupDirections.signs(listOf("ömer", "😀x")))
	}

	@Test
	fun `dots have the color of the rider`() {
		val (first, second) = PinColor.entries
		assertEquals(listOf(first to 2, second to 4), of("Max" to 90, "Tom" to 180).marks)
		assertNull(of("Max" to 90).details)
	}
}
