// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** What the overview is about, the most important one first. */
enum class Topic {
	/** A call for help of the companion that needs attention, or the own one. */
	SOS,

	/** Nothing arrives from the companion any more. */
	LOST,

	/** The companion still needs help, but the alarm is off on this phone. */
	SOS_RUNNING,

	/** The companion wrote something this rider has not read yet. */
	RECEIVED,

	/** The own message is on its way or has just arrived. */
	SENT,

	/** All is well. */
	NONE;

	companion object {
		fun of(sos: Sos, lostMinutes: Int?, messages: MessageState, now: Long): Topic = when {
			sos.isAlarm || sos.own -> SOS
			lostMinutes != null -> LOST
			sos.companion -> SOS_RUNNING
			messages.isReceivedShown(now) && !messages.isRead -> RECEIVED
			messages.isSentShown(now) -> SENT
			else -> NONE
		}
	}
}
