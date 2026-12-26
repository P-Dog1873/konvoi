// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FarthestRiderTest {

	private val rider = FarthestRider()
	private val distances = mapOf(1 to 1_400.0, 2 to 1_000.0, 3 to 640.0, 4 to 1_900.0)

	private fun tap(clock: Long, distances: Map<Int, Double> = this.distances): Int? {
		rider.next(distances, clock)
		return rider.current(distances, clock)
	}

	@Test
	fun `taps go from the farthest to the closest and over again`() {
		assertEquals(4, rider.current(distances, 0))
		assertEquals(listOf(1, 2, 3, 4, 1), (1..5).map { tap(it * 1_000L) })
	}

	@Test
	fun `the farthest one returns a little after the last tap`() {
		assertEquals(1, tap(1_000))
		assertEquals(2, tap(7_000))
		assertEquals(2, rider.current(distances, 14_999))
		assertEquals(4, rider.current(distances, 15_000))
		assertEquals(1, tap(20_000))
	}

	@Test
	fun `the order stays while tapping`() {
		assertEquals(1, tap(0))
		val moved = mapOf(1 to 900.0, 2 to 1_000.0, 3 to 640.0, 4 to 1_900.0)
		assertEquals(listOf(2, 3, 4), (1..3).map { tap(it * 1_000L, moved) })
	}

	@Test
	fun `riders next to each other do not take turns`() {
		assertEquals(1, rider.current(mapOf(1 to 500.0, 2 to 490.0), 0))
		assertEquals(1, rider.current(mapOf(1 to 500.0, 2 to 540.0), 0))
		assertEquals(2, rider.current(mapOf(1 to 500.0, 2 to 560.0), 0))
		assertEquals(2, rider.current(mapOf(1 to 590.0, 2 to 560.0), 0))
	}

	@Test
	fun `whoever has left is not shown any more`() {
		assertEquals(1, tap(0))
		assertEquals(4, rider.current(distances - 1, 1_000))
		assertEquals(2, tap(2_000, distances - 1))
		assertEquals(3, rider.current(mapOf(3 to 640.0), 3_000))
		assertEquals(3, tap(4_000, mapOf(3 to 640.0)))
		assertNull(tap(5_000, emptyMap()))
		assertNull(rider.current(emptyMap(), 6_000))
	}
}
