// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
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
		onClick(R.id.overview_show) {
			CompanionStatus.convoy?.shown?.let { show(it) }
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
		if (CompanionStatus.convoy?.sos?.companion == true) {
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

	private fun show(rider: Scene) {
		if (showOnMap(rider)) {
			finish()
		}
	}

	private fun show() {
		val convoy = CompanionStatus.convoy
		val sos = convoy?.sos ?: Sos()
		val topic = convoy?.topic

		val headline = findViewById<TextView>(R.id.overview_headline)
		headline.text = if (convoy == null) getString(R.string.no_ride) else headline(convoy, System.currentTimeMillis())
		showIf(headline, headline.text.isNotEmpty())
		val isAlert = topic == Topic.SOS || topic == Topic.LOST
		if (isAlert) headline.setBackgroundResource(R.color.sos) else headline.background = null
		val padding = if (isAlert) (ALERT_PADDING * resources.displayMetrics.density).toInt() else 0
		headline.setPadding(padding, padding, padding, padding)
		headline.setTextColor(if (isAlert) getColor(android.R.color.white) else findViewById<TextView>(R.id.overview_companion).currentTextColor)

		// the alarm shows it already
		val isPair = convoy?.isGroup == false
		val companion = findViewById<TextView>(R.id.overview_companion)
		companion.text = CompanionStatus.companion
		showIf(companion, isPair && !sos.isAlarm)
		showIf(findViewById(R.id.overview_show), isPair && convoy?.shown?.place != null)
		showRiders(if (isPair) null else convoy)
		showActions(convoy)

		showIf(findViewById(R.id.overview_dismiss), sos.isAlarm)
		showIf(findViewById(R.id.overview_end), sos.own)
		showIf(findViewById(R.id.overview_note), sos.own)
		showIf(findViewById(R.id.overview_read), topic == Topic.RECEIVED)
		showIf(findViewById(R.id.overview_reset), topic == Topic.SENT)

		showIf(findViewById(R.id.overview_messages), convoy != null)
		// next to an alarm it would look like the way to switch it off, but call for help as well
		findViewById<View>(R.id.overview_sos).visibility = if (sos.own || sos.isAlarm) View.INVISIBLE else View.VISIBLE
	}

	/** Everybody with distance, a tap shows them on the map. */
	private fun showRiders(convoy: Convoy?) {
		val riders = convoy?.present.orEmpty()
		val texts = Texts(this)
		val density = resources.displayMetrics.density
		val list = findViewById<LinearLayout>(R.id.overview_riders)
		list.showEntries(riders.map { Triple(it.number, it.name, it.look) }) { (number, name, look) ->
			TextView(this, null, 0, R.style.RoomMember).apply {
				val picture = PinPainter.round(look, name, PICTURE_DIRECTION, (PICTURE * density).toInt())
				setCompoundDrawablesRelativeWithIntrinsicBounds(BitmapDrawable(resources, picture), null, null, null)
				setOnClickListener { find(number)?.let { show(it) } }
			}
		}
		riders.forEachIndexed { index, rider -> (list.getChildAt(index) as TextView).text = rider.line(texts) }
		showIf(findViewById(R.id.overview_tap), riders.isNotEmpty())
	}

	/** Buttons to the riders it is about now. */
	private fun showActions(convoy: Convoy?) {
		val riders = when {
			convoy == null -> emptyList()
			convoy.callers.isNotEmpty() -> convoy.callers
			convoy.topic == Topic.LOST -> convoy.lost
			convoy.topic == Topic.RECEIVED -> convoy.unread
			else -> emptyList()
		}
		val routes = riders.filter { it.place != null }.map { Triple(it.number, R.string.sos_route, it.name) }
		val farewells = if (convoy?.isGroup == true && convoy.topic == Topic.LOST) convoy.lost else emptyList()
		val height = (ACTION_HEIGHT * resources.displayMetrics.density).toInt()
		findViewById<LinearLayout>(R.id.overview_actions)
			.showEntries(routes + farewells.map { Triple(it.number, R.string.rider_out, it.name) }) { (number, text, name) ->
				Button(this, null, 0, R.style.OverviewButton).apply {
					this.text = getString(text, name)
					layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height)
					setOnClickListener {
						val rider = find(number)
						if (rider != null && text == R.string.sos_route) {
							rideTo(rider)
						} else if (rider != null) {
							CompanionService.giveUp(this@OverviewActivity, rider)
						}
					}
				}
			}
	}

	private fun find(number: Int): Scene? = CompanionStatus.convoy?.present?.find { it.number == number }

	private fun headline(convoy: Convoy, now: Long): String {
		val texts = Texts(this)
		val messages = convoy.messages
		return when (convoy.topic) {
			Topic.SOS -> (describeAlarms(convoy) + if (convoy.sos.own) listOf(describeOwnCall(convoy, texts)) else emptyList()).joinToString("\n")
			Topic.LOST -> convoy.lost.joinToString("\n") { getString(R.string.contact_lost, it.name, it.lostMinutes) }
			Topic.SOS_RUNNING -> getString(R.string.sos_dismissed, Convoy.names(convoy.callers))
			Topic.RECEIVED -> convoy.unread.mapNotNull { it.lastMessage(texts, now) }.joinToString("\n")
			Topic.SENT -> messages.sent?.let {
				getString(R.string.message_sent, getString(it.text), convoy.messageProgress(texts, now))
			}.orEmpty()
			Topic.NONE -> if (convoy.isGroup) convoy.attendance(texts).toList().joinToString(Scene.SEPARATOR) else ""
		}
	}

	private fun describeAlarms(convoy: Convoy): List<String> = when {
		convoy.isGroup -> convoy.alarms.map { getString(R.string.needs_help, it.name) }
		convoy.sos.isAlarm -> listOf(CompanionStatus.companion)
		else -> emptyList()
	}

	private fun describeOwnCall(convoy: Convoy, texts: Texts): String = when {
		convoy.isGroup -> getString(R.string.sos_own, convoy.sosProgress(texts))
		else -> getString(if (convoy.sos.isReceived) R.string.sos_received else R.string.sos_sending, convoy.present.first().name)
	}

	private fun onClick(id: Int, action: () -> Unit) = findViewById<Button>(id).setOnClickListener { action() }

	private fun showIf(view: View, isShown: Boolean) {
		view.visibility = if (isShown) View.VISIBLE else View.GONE
	}

	private companion object {
		const val ALERT_PADDING = 12 // dp
		const val ACTION_HEIGHT = 64
		const val PICTURE = 40
		const val PICTURE_DIRECTION = 45f

		val MESSAGE_BUTTONS = mapOf(
			R.id.overview_fuel to QuickMessage.FUEL,
			R.id.overview_break to QuickMessage.BREAK,
			R.id.overview_wait to QuickMessage.WAIT,
			R.id.overview_go to QuickMessage.GO,
			R.id.overview_ok to QuickMessage.OK
		)
	}
}
