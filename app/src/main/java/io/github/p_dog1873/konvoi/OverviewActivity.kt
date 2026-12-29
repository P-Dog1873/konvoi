// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.util.TypedValue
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
		showOwnMessages()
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

	/** Two in a row below the others, so that the SOS button stays where it is. */
	private fun showOwnMessages() {
		val height = (MESSAGE_HEIGHT * resources.displayMetrics.density).toInt()
		val list = findViewById<LinearLayout>(R.id.overview_own)
		for (pair in Preferences(this).ownMessages.chunked(2)) {
			val row = LinearLayout(this)
			row.isBaselineAligned = false
			pair.forEach { row.addView(ownButton(it), LinearLayout.LayoutParams(0, height, 1f)) }
			if (pair.size == 1) {
				row.addView(View(this), LinearLayout.LayoutParams(0, height, 1f))
			}
			list.addView(row)
		}
	}

	private fun ownButton(message: OwnMessage) = Button(this, null, 0, R.style.OverviewButton).apply {
		text = message.text
		maxLines = 2
		setAutoSizeTextTypeUniformWithConfiguration(MIN_TEXT, MAX_TEXT, 1, TypedValue.COMPLEX_UNIT_SP)
		setOnClickListener { send(message) }
	}

	private fun send(message: Message?) {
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
		list.showEntries(riders.map { Triple(it.number, it.look, it.name) }) { (number, look, name) ->
			TextView(this, null, 0, R.style.RoomMember).apply {
				val picture = PinPainter.round(look, name, (PICTURE * density).toInt())
				setCompoundDrawablesRelativeWithIntrinsicBounds(BitmapDrawable(resources, picture), null, null, null)
				setOnClickListener { find(number)?.let { show(it) } }
			}
		}
		riders.forEachIndexed { index, rider -> (list.getChildAt(index) as TextView).text = rider.line(texts) }
		showIf(findViewById(R.id.overview_tap), riders.isNotEmpty())
	}

	/** Buttons for routes to riders and for those who are lost. */
	private fun showActions(convoy: Convoy?) {
		val routes = convoy?.routes.orEmpty().map { Triple(it.number, R.string.sos_route, it.name) }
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
				getString(R.string.message_sent, it.words(texts), convoy.messageProgress(texts, now))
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
		const val MESSAGE_HEIGHT = 72
		const val MIN_TEXT = 12 // sp
		const val MAX_TEXT = 18
		const val PICTURE = 40

		val MESSAGE_BUTTONS = mapOf(
			R.id.overview_fuel to QuickMessage.FUEL,
			R.id.overview_break to QuickMessage.BREAK,
			R.id.overview_wait to QuickMessage.WAIT,
			R.id.overview_go to QuickMessage.GO,
			R.id.overview_ok to QuickMessage.OK
		)
	}
}
