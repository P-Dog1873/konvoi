package io.github.p_dog1873.konvoi

import kotlin.math.abs

/** Drops packets that arrive twice or were recorded and sent again by somebody else. */
class StampFilter {

	private val lastStamps = HashMap<Int, Int>()

	fun isNew(sender: Int, stamp: Int, now: Long): Boolean {
		val last = lastStamps[sender]
		if (abs(now / 1000 - stamp) > MAX_CLOCK_DIFFERENCE || last != null && stamp <= last) {
			return false
		}
		lastStamps[sender] = stamp
		return true
	}

	private companion object {
		const val MAX_CLOCK_DIFFERENCE = 15 * 60
	}
}
