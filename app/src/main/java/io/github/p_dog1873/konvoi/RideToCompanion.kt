// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.content.ActivityNotFoundException
import android.widget.Toast

/** Lets OsmAnd ride to the last known place of the companion and closes this window over the map. */
fun Activity.rideToCompanion() {
	val place = CompanionStatus.place ?: return
	val target = OsmAndMap.targetPackage(this, Preferences(this).osmandPackage) ?: return
	try {
		startActivity(OsmAndMap.routeTo(target, place, CompanionStatus.companionName, CompanionStatus.profile))
		finish()
	} catch (e: ActivityNotFoundException) {
		Toast.makeText(this, R.string.sos_route_failed, Toast.LENGTH_LONG).show()
	}
}
