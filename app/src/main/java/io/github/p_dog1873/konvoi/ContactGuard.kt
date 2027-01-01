// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Notices when nothing arrives from the companion any more. All times are in milliseconds. */
class ContactGuard {

	private var lastContact: Long? = null

	fun onContact(now: Long) {
		lastContact = now
	}

	/** The companion ended the ride, so silence is fine. Returns false if that was known already. */
	fun onFarewell(): Boolean {
		val wasRiding = lastContact != null
		lastContact = null
		return wasRiding
	}

	/** Milliseconds since something arrived, null if there was nothing yet or the ride is over. */
	fun silence(now: Long): Long? = lastContact?.let { now - it }

	/**
	 * Minutes without contact, null as long as everything is fine or there was none yet.
	 *
	 * @param longestPause between two reports of a companion who is in reach
	 */
	fun lostMinutes(now: Long, longestPause: Long): Int? {
		val silence = now - (lastContact ?: return null)
		return if (silence >= maxOf(LIMIT, longestPause * MISSED_REPORTS)) (silence / 60_000).toInt() else null
	}

	private companion object {
		const val LIMIT = 3 * 60_000L

		/** Single packets get lost by radio all the time. */
		const val MISSED_REPORTS = 3
	}
}
