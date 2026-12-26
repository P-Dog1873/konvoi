// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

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
		findViewById<Button>(R.id.sos_close).setOnClickListener { finish() }
	}

	override fun onStart() {
		super.onStart()
		CompanionStatus.listeners.add(statusListener)
		if (CompanionStatus.convoy?.sos?.companion == true) {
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

	private fun show() {
		val convoy = CompanionStatus.convoy
		val sos = convoy?.sos ?: Sos()
		findViewById<TextView>(R.id.sos_state).text = if (convoy == null) getString(R.string.no_ride) else describe(convoy)
		val calls = findViewById<TextView>(R.id.sos_companion)
		calls.text = if (convoy != null && convoy.isGroup) describeCalls(convoy) else CompanionStatus.companion
		showIf(calls, sos.isAlarm)
		showIf(findViewById(R.id.sos_dismiss), sos.isAlarm)
		showIf(findViewById(R.id.sos_end), sos.own)
		// next to an alarm it looked like the way to switch it off, but called for help as well
		showIf(findViewById(R.id.sos_button), convoy != null && !sos.own && !sos.isAlarm)
		showRoutes(convoy)
	}

	/** In a group only to those who call for help. */
	private fun showRoutes(convoy: Convoy?) {
		val riders = (if (convoy?.isGroup == true) convoy.callers else convoy?.present).orEmpty().filter { it.place != null }
		val height = (ROUTE_HEIGHT * resources.displayMetrics.density).toInt()
		findViewById<LinearLayout>(R.id.sos_routes).showEntries(riders.map { it.number to it.name }) { (number, name) ->
			Button(this).apply {
				text = getString(R.string.sos_route, name)
				layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height)
				setOnClickListener { CompanionStatus.convoy?.present?.find { it.number == number }?.let { rideTo(it) } }
			}
		}
	}

	private fun describeCalls(convoy: Convoy): String {
		val texts = Texts(this)
		return convoy.alarms.joinToString("\n\n") { "${getString(R.string.needs_help, it.name)}\n${it.line(texts)}" }
	}

	private fun describe(convoy: Convoy): String {
		val sos = convoy.sos
		if (!convoy.isGroup) {
			val name = convoy.present.first().name
			return when {
				sos.own && sos.isReceived -> getString(R.string.sos_received, name)
				sos.own -> getString(R.string.sos_sending, name)
				sos.isAlarm -> getString(R.string.sos_alarm, name)
				sos.companion -> getString(R.string.sos_dismissed, name)
				else -> getString(R.string.sos_ready, name)
			}
		}
		val (reached, others) = convoy.present.partition { it.sos.isReceived }
		return when {
			sos.own -> listOfNotNull(
				if (reached.isEmpty()) null else getString(R.string.sos_reached, Convoy.names(reached)),
				if (others.isEmpty()) null else getString(R.string.sos_not_reached, Convoy.names(others))
			).joinToString("\n")
			convoy.alarms.size > 1 -> getString(R.string.sos_alarm_many)
			sos.isAlarm -> getString(R.string.sos_alarm, Convoy.names(convoy.alarms))
			sos.companion -> getString(R.string.sos_dismissed, Convoy.names(convoy.callers))
			else -> getString(R.string.sos_ready, getString(R.string.everybody))
		}
	}

	private fun showIf(view: View, isShown: Boolean) {
		view.visibility = if (isShown) View.VISIBLE else View.GONE
	}

	private companion object {
		const val ROUTE_HEIGHT = 64 // dp, for gloves
	}
}
