// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * OsmAnd can only open a window after a tap on a field. This one never becomes visible, it just lets
 * the fields show the next rider of the group. With two riders it moves the map to the other one.
 */
class NextRiderActivity : Activity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val convoy = CompanionStatus.convoy
		if (convoy?.isGroup == false) {
			val isShown = convoy.shown?.let { showOnMap(it) } ?: false
			if (!isShown) {
				startActivity(Intent(this, OverviewActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
			}
		} else if (CompanionStatus.isRunning) {
			CompanionService.showNext(this)
		}
		finish()
	}
}
