// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast

/** Lets OsmAnd ride to the last known place of a rider and closes this window over the map. */
fun Activity.rideTo(rider: Scene) {
	val isOpen = openOsmand(rider, R.string.sos_route_failed) { target, place ->
		OsmAndMap.routeTo(target, place, rider.name, CompanionStatus.profile)
	}
	if (isOpen) {
		finish()
	}
}

/** Moves the map of OsmAnd to the last known place of a rider. Returns false if that failed. */
fun Activity.showOnMap(rider: Scene): Boolean = openOsmand(rider, R.string.show_failed) { target, place -> OsmAndMap.showPlace(target, place) }

private fun Activity.openOsmand(rider: Scene, failure: Int, intent: (String, Position) -> Intent): Boolean {
	val place = rider.place ?: return false
	val target = OsmAndMap.targetPackage(this, Preferences(this).osmandPackage) ?: return false
	return try {
		startActivity(intent(target, place))
		true
	} catch (e: ActivityNotFoundException) {
		Toast.makeText(this, failure, Toast.LENGTH_LONG).show()
		false
	}
}
