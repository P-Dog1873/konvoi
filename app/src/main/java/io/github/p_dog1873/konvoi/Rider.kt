// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * What this phone knows about one other rider during a ride. It only keeps and judges the news,
 * [CompanionService] shows them. Calls for help and messages are not in here, because they belong
 * to both sides, see [Sos] and [MessageBox].
 *
 * A parameter called clock is the time since the phone started, as the time of day may be corrected
 * during a ride. All times are in milliseconds.
 */
class Rider(name: String, look: Look) {

	var name = name
		private set

	var look = look
		private set

	/** The rider told the name during this ride and need not repeat it so often. */
	var hasToldName = false
		private set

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
		if (report.isLeaving) {
			return contactGuard.onFarewell()
		}
		contactGuard.onContact(clock)
		return false
	}

	/** See [CompanionTrack.trail]. */
	fun trail(now: Long): Map<Int, Position> = track.trail(now)

	/** See [ContactGuard.lostMinutes]. */
	fun lostMinutes(clock: Long, longestPause: Long): Int? = contactGuard.lostMinutes(clock, longestPause)

	/**
	 * Distance in meters if it is time to warn that the riders lose each other, otherwise null.
	 *
	 * @param staleAge with older positions nobody knows where the riders are by now
	 * @param limit see [DistanceGuard.isLosing]
	 */
	fun losingDistance(own: Position, now: Long, staleAge: Long, limit: Int): Double? {
		val place = place ?: return null
		if (now - minOf(own.time, place.time) > staleAge) {
			return null
		}
		return own.distanceTo(place).takeIf { distanceGuard.isLosing(it, limit) }
	}

	/** Longest time between two reports since the last call. */
	fun takeLongestGap(): Long = longestGap.also { longestGap = 0 }
}
