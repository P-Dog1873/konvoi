// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FarthestRiderTest {

	private val rider = FarthestRider()

	@Test
	fun `riders next to each other do not take turns`() {
		assertEquals(1, rider.current(mapOf(1 to 500.0, 2 to 490.0)))
		assertEquals(1, rider.current(mapOf(1 to 500.0, 2 to 540.0)))
		assertEquals(2, rider.current(mapOf(1 to 500.0, 2 to 560.0)))
		assertEquals(2, rider.current(mapOf(1 to 590.0, 2 to 560.0)))
	}

	@Test
	fun `whoever has left is not shown any more`() {
		val distances = mapOf(1 to 1_400.0, 2 to 1_000.0, 3 to 640.0, 4 to 1_900.0)
		assertEquals(4, rider.current(distances))
		assertEquals(1, rider.current(distances - 4))
		assertEquals(3, rider.current(mapOf(3 to 640.0)))
		assertNull(rider.current(emptyMap()))
	}
}
