// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * What this phone knows about one other rider during a ride. It only keeps and judges the news,
 * [CompanionService] shows them.
 *
 * A parameter called clock is the time since the phone started, as the time of day may be corrected
 * during a ride. All times are in milliseconds.
 *
 * @property number place in the [Room], always 0 if only two ride together
 */
class Rider(name: String, look: Look, val number: Int = 0) {

	var name = name
		private set

	var look = look
		private set

	/** The rider told the name during this ride and need not repeat it so often. */
	var hasToldName = false
		private set

	/** The rider ended the ride, or this rider does not expect them any more. */
	var hasLeft = false
		private set

	/** The phone of the rider told that the ride is over. */
	var hasSaidGoodbye = false
		private set

	/** Calls for help between this rider and the other one. */
	var sos = Sos()

	/** Messages between this rider and the other one. */
	val messages = MessageBox()

	/** Text of the notification about lost contact or the end of the ride, null if there is none. */
	var contactText: String? = null

	private val track = CompanionTrack()
	private val contactGuard = ContactGuard()
	private val distanceGuard = DistanceGuard()
	private var arrivalClock: Long? = null
	private var longestGap = 0L

	val report: Report?
		get() = track.latest

	val place: Position?
		get() = track.latest?.position

	/** Returns true if the rider has just ended the ride. */
	fun onReport(report: Report, clock: Long): Boolean {
		track.add(report)
		arrivalClock?.let { longestGap = maxOf(longestGap, clock - it) }
		arrivalClock = clock
		report.name?.let {
			name = it
			hasToldName = true
		}
		report.look?.let { look = it }
		hasSaidGoodbye = report.isLeaving
		if (report.isLeaving) {
			return leave()
		}
		hasLeft = false
		contactGuard.onContact(clock)
		return false
	}

	/** Silence is fine from now on, until the next report. Returns false if that was known already. */
	fun leave(): Boolean {
		hasLeft = true
		return contactGuard.onFarewell()
	}

	/** See [CompanionTrack.trail]. */
	fun trail(now: Long): Map<Int, Position> = track.trail(now)

	/** See [ContactGuard.silence]. */
	fun silence(clock: Long): Long? = contactGuard.silence(clock)

	/** See [ContactGuard.lostMinutes]. */
	fun lostMinutes(clock: Long, longestPause: Long): Int? = contactGuard.lostMinutes(clock, longestPause)

	/**
	 * Distance to the nearest of the [others] in meters if it is time to warn that this rider loses
	 * them, otherwise null.
	 *
	 * @param limit see [DistanceGuard.isLosing]
	 */
	fun losingDistance(others: List<Position>, now: Long, staleAge: Long, limit: Int): Double? =
		place?.let { distanceGuard.losingDistance(it, others, now, staleAge, limit) }

	/** Longest time between two reports since the last call. */
	fun takeLongestGap(): Long = longestGap.also { longestGap = 0 }
}
