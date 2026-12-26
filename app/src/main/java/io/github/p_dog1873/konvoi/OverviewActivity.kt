// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView

/**
 * Lies over the map after a tap on the overview field: what is going on, what helps now, and big
 * buttons for messages and SOS. Other apps may open it, but nothing is sent without a tap.
 */
class OverviewActivity : Activity() {

	private val statusListener = { show() }

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.overview)
		for ((id, message) in MESSAGE_BUTTONS) {
			val button = findViewById<Button>(id)
			button.setText(message.text)
			button.setOnClickListener { send(message) }
		}
		findViewById<HoldButton>(R.id.overview_sos).apply {
			isFlat = true
			text = getString(R.string.sos_hold)
			contentDescription = "SOS, $text"
			onHeld = { setSos(true) }
		}
		onClick(R.id.overview_route) { rideToCompanion() }
		onClick(R.id.overview_show) {
			if (showCompanionOnMap()) {
				finish()
			}
		}
		onClick(R.id.overview_dismiss) {
			if (CompanionStatus.isRunning) {
				CompanionService.dismissAlarm(this)
			}
		}
		onClick(R.id.overview_end) { setSos(false) }
		onClick(R.id.overview_read) {
			if (CompanionStatus.isRunning) {
				CompanionService.markRead(this)
			}
			finish()
		}
		onClick(R.id.overview_reset) { send(null) }
		onClick(R.id.overview_close) { finish() }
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

	private fun send(message: QuickMessage?) {
		if (CompanionStatus.isRunning) {
			CompanionService.sendMessage(this, message)
		}
		finish()
	}

	private fun setSos(isOn: Boolean) {
		if (CompanionStatus.isRunning) {
			CompanionService.setSos(this, isOn)
		}
	}

	private fun show() {
		val isRunning = CompanionStatus.isRunning
		val sos = CompanionStatus.sos
		val name = CompanionStatus.companionName
		val now = System.currentTimeMillis()
		val topic = Topic.of(sos, CompanionStatus.lostMinutes, CompanionStatus.messages, now)

		val headline = findViewById<TextView>(R.id.overview_headline)
		headline.text = if (isRunning) headline(topic, now) else getString(R.string.no_ride)
		showIf(headline, headline.text.isNotEmpty())
		val isAlert = isRunning && (topic == Topic.SOS || topic == Topic.LOST)
		if (isAlert) headline.setBackgroundResource(R.color.sos) else headline.background = null
		val padding = if (isAlert) (ALERT_PADDING * resources.displayMetrics.density).toInt() else 0
		headline.setPadding(padding, padding, padding, padding)
		headline.setTextColor(if (isAlert) getColor(android.R.color.white) else findViewById<TextView>(R.id.overview_companion).currentTextColor)

		// the alarm shows it already
		val companion = findViewById<TextView>(R.id.overview_companion)
		companion.text = CompanionStatus.companion
		showIf(companion, isRunning && !sos.isAlarm)

		val route = findViewById<Button>(R.id.overview_route)
		route.text = getString(R.string.sos_route, name)
		val needsRoute = sos.companion || topic == Topic.LOST || topic == Topic.RECEIVED
		showIf(route, isRunning && needsRoute && CompanionStatus.place != null)
		showIf(findViewById(R.id.overview_show), isRunning && CompanionStatus.place != null)
		showIf(findViewById(R.id.overview_dismiss), sos.isAlarm)
		showIf(findViewById(R.id.overview_end), sos.own)
		showIf(findViewById(R.id.overview_note), sos.own)
		showIf(findViewById(R.id.overview_read), isRunning && topic == Topic.RECEIVED)
		showIf(findViewById(R.id.overview_reset), isRunning && topic == Topic.SENT)

		showIf(findViewById(R.id.overview_messages), isRunning)
		// next to an alarm it would look like the way to switch it off, but call for help as well
		findViewById<View>(R.id.overview_sos).visibility = if (sos.own || sos.isAlarm) View.INVISIBLE else View.VISIBLE
	}

	private fun headline(topic: Topic, now: Long): String {
		val sos = CompanionStatus.sos
		val messages = CompanionStatus.messages
		val name = CompanionStatus.companionName
		return when (topic) {
			Topic.SOS -> listOfNotNull(
				if (sos.isAlarm) CompanionStatus.companion else null,
				if (sos.own) getString(if (sos.isReceived) R.string.sos_received else R.string.sos_sending, name) else null
			).joinToString("\n")
			Topic.LOST -> getString(R.string.contact_lost, name, CompanionStatus.lostMinutes)
			Topic.SOS_RUNNING -> getString(R.string.sos_dismissed, name)
			Topic.RECEIVED -> messages.received?.let {
				getString(R.string.message_last, name, getString(it.text), Texts(this).age(now - messages.receivedTime))
			}.orEmpty()
			Topic.SENT -> messages.sent?.let {
				getString(R.string.message_sent, getString(it.text), getString(messages.progress(now)))
			}.orEmpty()
			Topic.NONE -> ""
		}
	}

	private fun onClick(id: Int, action: () -> Unit) = findViewById<Button>(id).setOnClickListener { action() }

	private fun showIf(view: View, isShown: Boolean) {
		view.visibility = if (isShown) View.VISIBLE else View.GONE
	}

	private companion object {
		const val ALERT_PADDING = 12 // dp

		val MESSAGE_BUTTONS = mapOf(
			R.id.overview_fuel to QuickMessage.FUEL,
			R.id.overview_break to QuickMessage.BREAK,
			R.id.overview_wait to QuickMessage.WAIT,
			R.id.overview_go to QuickMessage.GO,
			R.id.overview_ok to QuickMessage.OK
		)
	}
}
