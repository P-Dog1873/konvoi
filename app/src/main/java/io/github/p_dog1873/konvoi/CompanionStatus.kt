// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Texts of the running service for the main screen. Used on the main thread only. */
object CompanionStatus {

	var isRunning = false

	/** The others are being told that the ride is over, which takes a while by radio. */
	var isLeaving = false

	/** OsmAnd does not let this extension draw yet. */
	var isLocked = false
	var osmand = ""
	var link = ""
	var companion = ""

	/** All other riders, null without a ride. */
	var convoy: Convoy? = null

	/** Profile in use in OsmAnd, null if OsmAnd does not share it. */
	var profile: String? = null

	val listeners = LinkedHashSet<() -> Unit>()

	fun notifyChanged() {
		listeners.toList().forEach { it() }
	}
}
