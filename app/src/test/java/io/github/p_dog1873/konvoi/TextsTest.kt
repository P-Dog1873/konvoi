// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextsTest {

	private val english = TestTexts("values")
	private val german = TestTexts("values-de")
	private val place = DestinationMark.of(52.3, 13.57)

	@Test
	fun `both languages have the same texts with the same values`() {
		assertEquals(english.all.keys - "app_name", german.all.keys)
		fun values(text: String) = Regex("%\\d\\$[.\\d]*[a-z]").findAll(text).map { it.value }.toSortedSet()
		for ((name, text) in german.all) {
			assertEquals(name, values(text), values(english.all.getValue(name)))
		}
	}

	@Test
	fun `distances and speeds follow the units`() {
		fun distances(units: Units) = listOf(100.0, 347.0, 1_234.0, 12_345.0, 40_000.0).map { english.texts(units).distance(it) }
		assertEquals(listOf("100 m", "350 m", "1.2 km", "12 km", "40 km"), distances(Units.KILOMETERS_AND_METERS))
		assertEquals(listOf("330 ft", "0.2 mi", "0.8 mi", "7.7 mi", "25 mi"), distances(Units.MILES_AND_FEET))
		assertEquals(listOf("110 yd", "0.2 mi", "0.8 mi", "7.7 mi", "25 mi"), distances(Units.MILES_AND_YARDS))
		assertEquals("85", english.texts(Units.KILOMETERS_AND_METERS).speed(23.6f))
		assertEquals("53", english.texts(Units.MILES_AND_METERS).speed(23.6f))
	}

	@Test
	fun `units come from OsmAnd or else from the country`() {
		assertEquals(Units.MILES_AND_FEET, Units.ofOsmand("MILES_AND_FEET"))
		assertEquals(Units.KILOMETERS_AND_METERS, Units.ofOsmand("NAUTICAL_MILES_AND_METERS"))
		assertNull(Units.ofOsmand(null))
		assertEquals(Units.MILES_AND_FEET, Units.ofCountry("US"))
		assertEquals(Units.KILOMETERS_AND_METERS, Units.ofCountry("DE"))
	}

	@Test
	fun `fields are in English`() {
		val now = 1_000_000L
		val start = Position(48.0, 11.0, 20f, 90f, 0)
		val companion = start.movedBy(1_234.0, 90.0).copy(speed = 23.6f, time = now - 47_000)
		val scene = Scene("Alex", Report(companion, Arrival(420, place), battery = 63), emptyMap(), start, null, now)
		val texts = english.texts(Units.MILES_AND_FEET)
		assertEquals(
			listOf("0.8 mi/40 s ago", "53/mph", "3 min/ahead of you", "40 s ago/Alex", "SOS/tap", "–/tap", "63%/Alex", "0.8 mi/Alex"),
			CompanionWidget.entries.map { it.content(scene, Arrival(600, place), texts).run { "$value/$note" } }
		)
		assertEquals("Alex arrives about 3 min before you", texts.arrival("Alex", Arrival(600, place), Arrival(420, place)))
		assertEquals("You arrive about 2 min before Alex", texts.arrival("Alex", Arrival(600, place), Arrival(710, place)))
	}
}
