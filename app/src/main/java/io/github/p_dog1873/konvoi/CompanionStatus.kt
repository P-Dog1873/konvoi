// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Texts of the running service for the main screen. Used on the main thread only. */
object CompanionStatus {

	var isRunning = false

	/** OsmAnd does not let this extension draw yet. */
	var isLocked = false
	var osmand = ""
	var link = ""
	var companion = ""

	var companionName = ""
	var sos = Sos()
	var messages = MessageState()

	/** Minutes without contact, null as long as everything is fine. */
	var lostMinutes: Int? = null

	/** Last known place of the companion. */
	var place: Position? = null

	/** Profile in use in OsmAnd, null if OsmAnd does not share it. */
	var profile: String? = null

	val listeners = LinkedHashSet<() -> Unit>()

	fun notifyChanged() {
		listeners.toList().forEach { it() }
	}
}
