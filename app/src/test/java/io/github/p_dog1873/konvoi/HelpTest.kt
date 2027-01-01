// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** If one of these fails after a change, [Help] has to explain it. */
class HelpTest {

	private val fields = Help.what + Help.where + Help.others

	private fun contents(folder: String, fields: List<Help.Field>) =
		TestTexts(folder).texts(Units.KILOMETERS_AND_METERS).let { texts -> fields.map { it.content(texts).run { "$value/$note" } } }

	@Test
	fun `every field is explained`() {
		assertEquals(CompanionWidget.entries.toSet(), fields.map { it.widget }.toSet())
	}

	@Test
	fun `everything the overview can be about is explained`() {
		assertTrue(Help.what.all { it.widget == CompanionWidget.OVERVIEW })
		assertEquals(Topic.entries.toSet(), Help.what.map { it.convoy.topic }.toSet())
	}

	/** Buttons with a fixed text are in the layouts, the others get it from the code of the windows. */
	@Test
	fun `every button is explained`() {
		val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }
		val explained = Help.actions.flatMap { it.titles }.map { names.getValue(it) }.toSet()
		val layouts = listOf("overview", "sos").flatMap { layout ->
			Regex("<Button[^>]*android:text=\"@string/(\\w+)\"").findAll(File("src/main/res/layout/$layout.xml").readText()).map { it.groupValues[1] }
		}
		val code = Regex("Triple\\(it\\.number, R\\.string\\.(\\w+)")
			.findAll(File("src/main/java/io/github/p_dog1873/konvoi/OverviewActivity.kt").readText()).map { it.groupValues[1] }.toList()
		assertTrue("$layouts $code", layouts.size >= 7 && code.size == 2)
		assertEquals(emptySet<String>(), (layouts + code + "sos_title").toSet() - explained)
		assertTrue(Help.actions.any { it.titles == QuickMessage.entries.map { message -> message.text } })
	}

	/** The explanations mention names and values, so they have to match. */
	@Test
	fun `samples show what the texts tell`() {
		assertEquals(
			listOf(
				"da/Max", "2 min/still", "840 m/Am weitesten: Tom", "fehlt/Kim · 3 min", "OK/Max · jetzt", "Pause/wird gesendet",
				"SOS/Max · 830 m", "SOS/Max, Tom", "SOS/angekommen", "–/wartet"
			),
			contents("values-de", Help.what)
		)
		assertEquals(
			listOf("830 m/jetzt", "830 m/vor 2 min", "↑2 ↓2/↑MK ↓TE", "↑1 ↓2/?K ↑M ↓TE", "600 m/Eva"),
			contents("values-de", Help.where)
		)
		assertEquals(listOf("SOS/antippen", "–/antippen", "85/km/h", "vor 20 s/Max", "63 %/Max"), contents("values-de", Help.others))
		assertEquals(
			listOf(
				"there/Max", "2 min/quiet", "840 m/Farthest: Tom", "missing/Kim · 3 min", "OK/Max · now", "Break/sending",
				"SOS/Max · 830 m", "SOS/Max, Tom", "SOS/delivered", "–/waiting"
			),
			contents("values", Help.what)
		)
	}
}
