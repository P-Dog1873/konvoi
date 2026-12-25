// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Latest report of the companion and where they came from during the last minutes. */
class CompanionTrack {

	private val crumbs = LinkedHashMap<Int, Position>()
	private var crumbCount = 0

	var latest: Report? = null
		private set

	fun add(report: Report) {
		val previous = latest
		if (previous != null && report.position.time <= previous.position.time) {
			return // late or repeated
		}
		latest = report
		if (previous != null) {
			val lastCrumb = crumbs.values.lastOrNull()
			if (lastCrumb == null || lastCrumb.distanceTo(previous.position) >= CRUMB_DISTANCE) {
				val slot = crumbCount++ % MAX_CRUMBS
				crumbs.remove(slot)
				crumbs[slot] = previous.position
			}
		}
	}

	/** Trail points by their slot, oldest first. A slot is reused once its point is outdated. */
	fun trail(now: Long): Map<Int, Position> {
		crumbs.values.removeAll { now - it.time > TRAIL_DURATION }
		return LinkedHashMap(crumbs)
	}

	private companion object {
		const val CRUMB_DISTANCE = 60.0
		const val MAX_CRUMBS = 40
		const val TRAIL_DURATION = 5 * 60_000L
	}
}
