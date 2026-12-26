// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.File
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogFileTest {

	@get:Rule
	val folder = TemporaryFolder()

	private val file by lazy { File(folder.root, "log.txt") }

	@Test
	fun `states are noted once and counts once a minute`() {
		val log = LogFile(file, zone = ZoneOffset.UTC)
		log.change("internet", "connecting", 0)
		log.change("internet", "connecting", 1_000)
		log.change("internet", "ready", 2_000)
		log.count("sent")
		log.count("received")
		log.count("sent")
		log.summarize("battery 63 %", 60_000)
		log.summarize("battery 62 %", 120_000)
		assertEquals(
			listOf(
				"1970-01-01 00:00:00 internet: connecting",
				"1970-01-01 00:00:02 internet: ready",
				"1970-01-01 00:01:00 battery 63 %, received 1x, sent 2x",
				"1970-01-01 00:02:00 battery 62 %"
			),
			file.readLines()
		)
	}

	@Test
	fun `long log keeps the newest lines`() {
		val log = LogFile(file, 1_000, ZoneOffset.UTC)
		repeat(200) { log.note("event $it", it * 1_000L) }
		val lines = file.readLines()
		assertTrue(file.length() < 1_100)
		assertTrue(lines.last().endsWith("event 199"))
		assertTrue(lines.all { it.startsWith("1970-01-01 ") })
	}

	@Test
	fun `crash is described without its message`() {
		val text = RideLog.describe(IllegalStateException("48.123, 11.456", IllegalArgumentException("Alex")))
		assertTrue(text.startsWith("crash: java.lang.IllegalStateException\n\tat "))
		assertTrue("caused by java.lang.IllegalArgumentException" in text)
		assertFalse("48.123" in text)
		assertFalse("Alex" in text)
	}
}
