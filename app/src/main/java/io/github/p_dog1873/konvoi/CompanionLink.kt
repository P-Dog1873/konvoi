// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Way to exchange positions with the companion. All calls happen on the main thread. */
interface CompanionLink {

	fun start(listener: Listener)

	fun stop()

	/** Hands over the newest own report. The link decides itself when it sends one. */
	fun offer(own: Report)

	/** The ride is over. Whatever was changed for it goes back before [onDone] is called, then [stop] follows. */
	fun finish(onDone: () -> Unit) = onDone()

	/** Longest regular pause between two reports in milliseconds. */
	val longestPause: Long

	interface Listener {

		/** @param number of the rider, see [Rider.number] */
		fun onReport(report: Report, number: Int = 0)

		fun onStatus(text: String)
	}
}
