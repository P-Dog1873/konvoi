package io.github.p_dog1873.konvoi

import org.junit.Assert.assertFalse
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
		assertTrue(filter.isNew(2, stamp, now))
	}

	@Test
	fun `recordings from another time are dropped`() {
		val filter = StampFilter()
		assertFalse(filter.isNew(1, stamp - 16 * 60, now))
		assertFalse(filter.isNew(1, stamp + 16 * 60, now))
		assertTrue(filter.isNew(1, stamp - 14 * 60, now))
	}
}
