// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiderTest {

	private val start = Position(48.0, 11.0, 20f, 90f, 0)
	private val magenta = Look()
	private val teal = Look(PinColor.TEAL, PinSymbol.HELMET)
	private val rider = Rider("Mitfahrer", magenta)

	private fun report(meters: Double = 0.0, time: Long = 0) = Report(start.movedBy(meters, 90.0).copy(time = time))

	@Test
	fun `name and look last until new ones arrive`() {
		rider.onReport(report(), 0)
		assertEquals("Mitfahrer", rider.name)
		assertFalse(rider.hasToldName)
		rider.onReport(report().copy(name = "Alex", look = teal), 0)
		rider.onReport(report(), 0)
		assertEquals("Alex", rider.name)
		assertEquals(teal, rider.look)
		assertTrue(rider.hasToldName)
	}

	@Test
	fun `late reports do not move the rider back`() {
		assertNull(rider.place)
		rider.onReport(report(500.0, 10_000), 0)
		rider.onReport(report(0.0, 5_000).copy(name = "Alex"), 0)
		assertEquals(10_000L, rider.place?.time)
		assertEquals("Alex", rider.name)
	}

	@Test
	fun `leaving is told once and silence is fine afterwards`() {
		assertFalse(rider.onReport(report(), 0))
		assertEquals(5, rider.lostMinutes(5 * 60_000, 0))
		assertTrue(rider.onReport(report().copy(isLeaving = true), 5 * 60_000))
		assertFalse(rider.onReport(report().copy(isLeaving = true), 5 * 60_000 + 1_100))
		assertNull(rider.lostMinutes(60 * 60_000, 0))
		// back again
		assertFalse(rider.onReport(report(), 60 * 60_000))
		assertEquals(3, rider.lostMinutes(63 * 60_000, 0))
	}

	@Test
	fun `distance counts only while both places are fresh`() {
		val own = start.copy(time = 100_000)
		assertNull(rider.losingDistance(listOf(own), 100_000, 60_000, 2_000)) // nobody there yet
		rider.onReport(report(100.0, 100_000), 0)
		assertNull(rider.losingDistance(listOf(own), 100_000, 60_000, 2_000))
		rider.onReport(report(3_000.0, 110_000), 0)
		assertNull(rider.losingDistance(listOf(own), 160_001, 60_000, 2_000)) // the own place is too old
		assertEquals(3_000.0, rider.losingDistance(listOf(own), 160_000, 60_000, 2_000)!!, 5.0)
		assertNull(rider.losingDistance(listOf(own), 160_000, 60_000, 2_000)) // warned already
	}

	@Test
	fun `longest gap starts anew after it was taken`() {
		for (clock in listOf(50_000L, 53_000L, 65_000L, 68_000L)) {
			rider.onReport(report(), clock)
		}
		assertEquals(12_000, rider.takeLongestGap())
		assertEquals(0, rider.takeLongestGap())
		rider.onReport(report(), 72_000)
		assertEquals(4_000, rider.takeLongestGap())
	}
}
