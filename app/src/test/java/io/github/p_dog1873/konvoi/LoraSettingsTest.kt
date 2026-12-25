// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoraSettingsTest {

	private val narrow = LoraSettings(869_618, 62_500, 8, 8)
	private val position = Position(48.0, 11.0)

	@Test
	fun `airtime follows the Semtech formula`() {
		// 11 blocks of 8 symbols + 8 + preamble 36.25 = 132.25 symbols of 4.096 ms
		assertEquals(542, narrow.airtimeMillis(39))
		// SF12 at 125 kHz uses the low data rate mode: 6 blocks of 5 symbols + 8 + 20.25 = 58.25 of 32.768 ms
		assertEquals(1_909, LoraSettings(868_300, 125_000, 12, 5).airtimeMillis(30))
	}

	@Test
	fun `duty cycle depends on the band`() {
		assertEquals(0.10, narrow.legalDutyCycle, 0.0)
		assertEquals(0.01, LoraSettings(868_300, 125_000, 9, 5).legalDutyCycle, 0.0)
		assertEquals(0.001, LoraSettings(868_900, 125_000, 9, 5).legalDutyCycle, 0.0)
		// reaches beyond the 10 % band
		assertEquals(0.001, LoraSettings(869_618, 125_000, 9, 5).legalDutyCycle, 0.0)
		assertEquals(0.01, LoraSettings(923_000, 125_000, 9, 5).legalDutyCycle, 0.0)
	}

	@Test
	fun `interval keeps the limits`() {
		assertEquals(21_680, narrow.sendInterval(39))
		for (frequency in listOf(868_300, 868_900, 869_525, 923_000)) {
			for (factor in 5..12) {
				val radio = LoraSettings(frequency, 125_000, factor, 5)
				val share = radio.airtimeMillis(39).toDouble() / radio.sendInterval(39)
				assertTrue("$radio", share <= radio.legalDutyCycle && share <= 0.025)
			}
		}
	}

	@Test
	fun `standing rider sends rarely`() {
		val plan = SendPlan(random = { 0.0 }) { 20_000 }
		assertTrue(plan.isDue(Report(position), 0))
		plan.onSent(Report(position), 0)
		val moved = position.movedBy(200.0, 90.0)
		assertFalse(plan.isDue(Report(moved), 19_999))
		assertTrue(plan.isDue(Report(moved), 20_000))
		assertFalse(plan.isDue(Report(position), 79_999))
		assertTrue(plan.isDue(Report(position), 80_000))
	}

	@Test
	fun `interval can change on the way`() {
		var interval = 3_000L
		val plan = SendPlan(40_000, { 0.0 }) { interval }
		plan.onSent(Report(position), 0)
		val moved = position.movedBy(200.0, 90.0)
		assertTrue(plan.isDue(Report(moved), 3_000))
		assertTrue(plan.isDue(Report(position), 12_000))
		interval = 30_000
		assertFalse(plan.isDue(Report(moved), 29_999))
		assertTrue(plan.isDue(Report(moved), 30_000))
		// standing, but not silent for so long that the companion seems lost
		assertFalse(plan.isDue(Report(position), 39_999))
		assertTrue(plan.isDue(Report(position), 40_000))
	}

	@Test
	fun `call for help goes out at once and is repeated`() {
		val plan = SendPlan(random = { 0.0 }) { 20_000 }
		val quiet = Report(position)
		val call = Report(position, sos = true)
		plan.onSent(quiet, 0)
		assertFalse(plan.isDue(call, 500))
		assertTrue(plan.isDue(call, 1_000))
		plan.onSent(call, 1_000)
		assertFalse(plan.isDue(call, 20_999))
		repeat(9) {
			assertTrue(plan.isDue(call, 21_000L + it * 20_000))
			plan.onSent(call, 21_000L + it * 20_000)
		}
		// the end of the call may get lost as well, so a standing rider repeats it, then is quiet again
		assertTrue(plan.isDue(quiet, 182_000))
		plan.onSent(quiet, 182_000)
		for (repeat in 1..3) {
			assertTrue(plan.isDue(quiet, 182_000L + repeat * 20_000))
			plan.onSent(quiet, 182_000L + repeat * 20_000)
		}
		assertFalse(plan.isDue(quiet, 262_000))
		// the answer to a call is news, too
		assertTrue(plan.isDue(Report(position, hasSeenSos = true), 262_000))
	}
}
