// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.os.Bundle

/**
 * OsmAnd can only open a window after a tap on a field. This one never becomes visible, it just lets
 * the fields, or only the overview, show the next rider of the group.
 */
class NextRiderActivity : Activity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		if (CompanionStatus.isRunning) {
			CompanionService.showNext(this, intent.getBooleanExtra(EXTRA_OVERVIEW, false))
		}
		finish()
	}

	companion object {
		/** Only the overview goes on, and only for a moment. */
		const val EXTRA_OVERVIEW = "overview"
	}
}
