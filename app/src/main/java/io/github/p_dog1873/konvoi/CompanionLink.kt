// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Way to exchange positions with the companion. All calls happen on the main thread. */
interface CompanionLink {

	fun start(listener: Listener)

	fun stop()

	/** Hands over the newest own report. The link decides itself when it sends one. */
	fun offer(own: Report)

	/** Longest regular pause between two reports in milliseconds. */
	val longestPause: Long

	interface Listener {

		fun onReport(report: Report)

		fun onStatus(text: String)
	}
}
