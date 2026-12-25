// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.content.ActivityNotFoundException
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast

/**
 * Lies over the map after a tap on the SOS field, because OsmAnd keeps long presses on its fields
 * for itself. Other apps may open it, but only the finger on the button calls for help.
 */
class SosActivity : Activity() {

	private val statusListener = { show() }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.sos)
		val button = findViewById<HoldButton>(R.id.sos_button)
		button.text = getString(R.string.sos_hold)
		button.contentDescription = "SOS, ${button.text}"
		button.onHeld = { setSos(true) }
		findViewById<Button>(R.id.sos_end).setOnClickListener { setSos(false) }
		findViewById<Button>(R.id.sos_dismiss).setOnClickListener {
			if (CompanionStatus.isRunning) {
				CompanionService.dismissAlarm(this)
			}
		}
		findViewById<Button>(R.id.sos_route).setOnClickListener { rideToCompanion() }
		findViewById<Button>(R.id.sos_close).setOnClickListener { finish() }
	}

	override fun onStart() {
		super.onStart()
		CompanionStatus.listeners.add(statusListener)
		if (CompanionStatus.sos.companion) {
			CompanionService.muteAlarm(this)
		}
		show()
	}

	override fun onStop() {
		CompanionStatus.listeners.remove(statusListener)
		super.onStop()
	}

	private fun setSos(isOn: Boolean) {
		if (CompanionStatus.isRunning) {
			CompanionService.setSos(this, isOn)
		}
	}

	private fun rideToCompanion() {
		val preferences = Preferences(this)
		val place = CompanionStatus.place ?: return
		val target = OsmAndMap.targetPackage(this, preferences.osmandPackage) ?: return
		try {
			startActivity(OsmAndMap.routeTo(target, place, CompanionStatus.companionName, CompanionStatus.profile))
			finish()
		} catch (e: ActivityNotFoundException) {
			Toast.makeText(this, R.string.sos_route_failed, Toast.LENGTH_LONG).show()
		}
	}

	private fun show() {
		val sos = CompanionStatus.sos
		val name = CompanionStatus.companionName
		findViewById<TextView>(R.id.sos_state).text = when {
			!CompanionStatus.isRunning -> getString(R.string.no_ride)
			sos.own && sos.isReceived -> getString(R.string.sos_received, name)
			sos.own -> getString(R.string.sos_sending, name)
			sos.isAlarm -> getString(R.string.sos_alarm, name)
			sos.companion -> getString(R.string.sos_dismissed, name)
			else -> getString(R.string.sos_ready, name)
		}
		val call = findViewById<TextView>(R.id.sos_companion)
		call.text = CompanionStatus.companion
		showIf(call, sos.isAlarm)
		showIf(findViewById(R.id.sos_dismiss), sos.isAlarm)
		showIf(findViewById(R.id.sos_end), sos.own)
		// next to an alarm it looked like the way to switch it off, but called for help as well
		showIf(findViewById(R.id.sos_button), CompanionStatus.isRunning && !sos.own && !sos.isAlarm)
		val route = findViewById<Button>(R.id.sos_route)
		route.text = getString(R.string.sos_route, name)
		showIf(route, CompanionStatus.place != null)
	}

	private fun showIf(view: View, isShown: Boolean) {
		view.visibility = if (isShown) View.VISIBLE else View.GONE
	}
}
