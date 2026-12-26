// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast

/** Lets OsmAnd ride to the last known place of the companion and closes this window over the map. */
fun Activity.rideToCompanion() {
	val isOpen = openOsmand(R.string.sos_route_failed) { target, place ->
		OsmAndMap.routeTo(target, place, CompanionStatus.companionName, CompanionStatus.profile)
	}
	if (isOpen) {
		finish()
	}
}

/** Moves the map of OsmAnd to the last known place of the companion. Returns false if that failed. */
fun Activity.showCompanionOnMap(): Boolean = openOsmand(R.string.show_failed) { target, place -> OsmAndMap.showPlace(target, place) }

private fun Activity.openOsmand(failure: Int, intent: (String, Position) -> Intent): Boolean {
	val place = CompanionStatus.place ?: return false
	val target = OsmAndMap.targetPackage(this, Preferences(this).osmandPackage) ?: return false
	return try {
		startActivity(intent(target, place))
		true
	} catch (e: ActivityNotFoundException) {
		Toast.makeText(this, failure, Toast.LENGTH_LONG).show()
		false
	}
}
