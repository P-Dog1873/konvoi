// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactGuardTest {

	private val guard = ContactGuard()
	private val minute = 60_000L

	@Test
	fun `silence is noticed after three minutes`() {
		assertNull(guard.lostMinutes(100 * minute, 40_000)) // never met during this ride
		guard.onContact(0)
		assertNull(guard.lostMinutes(3 * minute - 1, 40_000))
		assertEquals(3, guard.lostMinutes(3 * minute, 40_000))
		assertEquals(5, guard.lostMinutes(5 * minute + 59_000, 40_000))
		guard.onContact(6 * minute)
		assertNull(guard.lostMinutes(7 * minute, 40_000))
	}

	@Test
	fun `slow radio gets more time`() {
		guard.onContact(0)
		assertNull(guard.lostMinutes(5 * minute, 2 * minute))
		assertEquals(6, guard.lostMinutes(6 * minute, 2 * minute))
	}

	@Test
	fun `no warning after the companion ended the ride`() {
		guard.onContact(0)
		assertTrue(guard.onFarewell())
		assertFalse(guard.onFarewell())
		assertNull(guard.lostMinutes(10 * minute, 40_000))
	}

	@Test
	fun `standing rider without GPS keeps in touch by radio`() {
		val plan = SendPlan(60_000, { 1.0 }) { 24_000 }
		val report = Report(Position(47.5, 11.1, time = 0))
		val sent = (0..600).filter { second ->
			val now = second * 1000L
			plan.isDue(report, now).also { if (it) plan.onSent(report, now) }
		}
		assertEquals(60, sent.zipWithNext { a, b -> b - a }.max())
	}

	@Test
	fun `goodbye goes out at once and is understood`() {
		val now = 1_798_000_000_000L
		val report = Report(Position(47.5, 11.1, time = now), battery = 63)
		val plan = SendPlan { 24_000 }
		plan.onSent(report, now)
		assertFalse(plan.isDue(report, now + 1_100))
		val goodbye = report.copy(isLeaving = true)
		assertTrue(plan.isDue(goodbye, now + 1_100))

		val key = ByteArray(32) { it.toByte() }
		val received = ReportCodec(key, 2).decode(ReportCodec(key, 1).encode(goodbye, 1, now), now)!!.report
		assertTrue(received.isLeaving)
		assertNull(received.battery)
		assertFalse(ReportCodec(key, 2).decode(ReportCodec(key, 1).encode(report, 2, now), now)!!.report.isLeaving)
	}
}
