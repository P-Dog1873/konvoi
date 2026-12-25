// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StampFilterTest {

	private val now = 1_798_000_000_000L
	private val stamp = 1_798_000_000

	@Test
	fun `repeated and older packets are dropped`() {
		val filter = StampFilter()
		assertTrue(filter.isNew(1, stamp, now))
		assertFalse(filter.isNew(1, stamp, now))
		assertFalse(filter.isNew(1, stamp - 1, now))
		assertTrue(filter.isNew(1, stamp + 1, now))
		filter.release()
		assertTrue(filter.isNew(2, stamp, now)) // every phone counts for itself
	}

	@Test
	fun `recordings from another time are dropped`() {
		val filter = StampFilter()
		assertFalse(filter.isNew(1, stamp - 16 * 60, now))
		assertFalse(filter.isNew(1, stamp + 16 * 60, now))
		assertTrue(filter.isNew(1, stamp - 14 * 60, now))
	}

	@Test
	fun `third phone does not mix with the companion`() {
		val filter = StampFilter()
		assertTrue(filter.isNew(1, stamp, now))
		assertNull(filter.problem(now))
		assertFalse(filter.isNew(2, stamp, now))
		assertEquals(StampFilter.Problem.THIRD_PHONE, filter.problem(now))
		assertTrue(filter.isNew(1, stamp + 3, now + 3_000))
		assertNull(filter.problem(now + 4 * 60_000))

		filter.release() // the companion ended the ride
		assertTrue(filter.isNew(2, stamp + 6, now + 6_000))
	}

	@Test
	fun `another phone may take over after a long silence, but never during an alarm`() {
		val filter = StampFilter()
		assertTrue(filter.isNew(1, stamp, now))
		filter.isHeld = true
		assertFalse(filter.isNew(2, stamp + 660, now + 660_000))
		filter.isHeld = false
		assertTrue(filter.isNew(2, stamp + 661, now + 661_000))
	}

	@Test
	fun `wrong clock is noticed until it is right again`() {
		val filter = StampFilter()
		assertFalse(filter.isNew(1, stamp - 3_600, now))
		assertEquals(StampFilter.Problem.CLOCK, filter.problem(now))
		assertTrue(filter.isNew(1, stamp, now))
		assertNull(filter.problem(now))
	}

	@Test
	fun `sending goes on after the clock was set back`() {
		val plan = SendPlan { 3_000 }
		val report = Report(Position(47.5, 11.1, time = now))
		plan.onSent(report, now)
		assertFalse(plan.isDue(report, now + 1_000))
		assertTrue(plan.isDue(report, now - 3_600_000))
	}

	@Test
	fun `check number and name do not depend on the phone`() {
		val key = ByteArray(32) { it.toByte() }
		val before = Locale.getDefault()
		try {
			Locale.setDefault(Locale.GERMANY)
			val expected = ReportCodec.checkNumber(key)
			assertTrue(expected.matches(Regex("[0-9]{4}")))
			Locale.setDefault(Locale.forLanguageTag("ar-EG"))
			assertEquals(expected, ReportCodec.checkNumber(key))
		} finally {
			Locale.setDefault(before)
		}
		val bike = "\uD83C\uDFCD"
		val report = Report(Position(47.5, 11.1, time = now), name = "abc" + bike.repeat(4))
		val received = ReportCodec(key, 2).decode(ReportCodec(key, 1).encode(report, 1, now), now)!!.report
		assertEquals("abc" + bike.repeat(3), received.name)
	}
}
