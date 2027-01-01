// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * What the help explains. The fields come from made-up riders and the same code as on the map, so
 * they always look like the real ones. Whoever adds a field or a button also adds it here, a test
 * makes sure of that.
 */
object Help {

	/** @property title and [text] are resources */
	class Field(val widget: CompanionWidget, val convoy: Convoy, val title: Int, val text: Int) {

		val directions: GroupDirections? = if (widget == CompanionWidget.DISTANCE && convoy.showsDirections) GroupDirections.of(convoy, directionTo = ::directionTo) else null

		fun content(texts: Texts): CompanionWidget.Content = widget.content(convoy, texts, directions)
	}

	/**
	 * @property titles resources, several ones share a [text]
	 * @property name of a rider in the title
	 */
	class Action(val titles: List<Int>, val text: Int, val name: String? = null) {

		constructor(title: Int, text: Int, name: String? = null) : this(listOf(title), text, name)
	}

	private const val NOW = 1_000_000_000L
	private const val MINUTE = 60_000L
	private val own = Position(43.0, 19.0, 20f, 0f, NOW)

	/** As if the map had north at the top. */
	fun directionTo(scene: Scene): Float? = scene.place?.let { own.bearingTo(it) }

	private fun rider(
		name: String, look: Look, number: Int, meters: Double, degrees: Double, age: Long = 0, lostMinutes: Int? = null,
		sos: Sos = Sos(number = 0), messages: MessageState = MessageState()
	) = Scene(
		name, Report(own.movedBy(meters, degrees).copy(speed = 23.6f, time = NOW - age), battery = 63), emptyMap(), own, 0f, NOW,
		sos, messages, true, lostMinutes = lostMinutes, look = look, number = number, silence = age
	)

	private fun max(age: Long = 0, sos: Sos = Sos(number = 0), messages: MessageState = MessageState()) =
		rider("Max", Look(PinColor.VIOLET, PinSymbol.TREE), 0, 830.0, 45.0, age, null, sos, messages)

	private fun tom(sos: Sos = Sos(number = 0)) = rider("Tom", Look(PinColor.TEAL, PinSymbol.CARD), 1, 840.0, 135.0, sos = sos)

	private fun eva() = rider("Eva", Look(PinColor.BLACK, PinSymbol.SUN), 2, 600.0, 225.0)

	private fun kim(age: Long = 0, lostMinutes: Int? = null) =
		rider("Kim", Look(PinColor.ORANGE, PinSymbol.MOON), 3, 260.0, 315.0, age, lostMinutes)

	private fun pair(max: Scene = max()) = Convoy(listOf(max))

	private fun group(max: Scene = max(), tom: Scene = tom(), kim: Scene = kim(), picked: Int? = null) =
		Convoy(listOf(max, tom, eva(), kim), picked ?: 0, 1, picked != null)

	private val calling = Sos(number = 0, companion = true)
	private val dismissed = calling.copy(isDismissed = true)

	val where = listOf(
		Field(CompanionWidget.DISTANCE, pair(), R.string.party_two, R.string.help_where_two),
		Field(CompanionWidget.DISTANCE, pair(max(2 * MINUTE)), R.string.help_old, R.string.help_old_text),
		Field(CompanionWidget.DISTANCE, group(), R.string.help_group, R.string.help_group_text),
		Field(CompanionWidget.DISTANCE, group(kim = kim(2 * MINUTE)), R.string.help_unknown, R.string.help_unknown_text),
		Field(CompanionWidget.DISTANCE, group(picked = 2), R.string.help_picked, R.string.help_picked_text)
	)

	val what = listOf(
		Field(CompanionWidget.OVERVIEW, pair(), R.string.help_there, R.string.help_there_text),
		Field(CompanionWidget.OVERVIEW, pair(max(2 * MINUTE)), R.string.help_quiet, R.string.help_quiet_text),
		Field(CompanionWidget.OVERVIEW, group(), R.string.help_farthest, R.string.help_farthest_text),
		Field(CompanionWidget.OVERVIEW, group(kim = kim(3 * MINUTE, 3)), R.string.section_contact, R.string.help_lost_text),
		Field(
			CompanionWidget.OVERVIEW, pair(max(messages = MessageState(received = QuickMessage.OK, receivedTime = NOW))),
			R.string.help_received, R.string.help_received_text
		),
		Field(
			CompanionWidget.OVERVIEW, pair(max(messages = MessageState(sent = QuickMessage.BREAK, sentTime = NOW))),
			R.string.help_sent, R.string.help_sent_text
		),
		Field(CompanionWidget.OVERVIEW, pair(max(sos = calling)), R.string.help_sos, R.string.help_sos_text),
		Field(CompanionWidget.OVERVIEW, group(max(sos = dismissed), tom(dismissed)), R.string.help_sos_running, R.string.help_sos_running_text),
		Field(
			CompanionWidget.OVERVIEW, pair(max(sos = Sos(own = true, number = 0, isReceived = true))),
			R.string.help_sos_own, R.string.help_sos_own_text
		),
		Field(
			CompanionWidget.OVERVIEW, pair(Scene("Max", null, emptyMap(), own, 0f, NOW)),
			R.string.help_waiting, R.string.help_waiting_text
		)
	)

	val others = listOf(
		Field(CompanionWidget.SOS, pair(), R.string.widget_sos, R.string.help_field_sos),
		Field(CompanionWidget.MESSAGE, pair(), R.string.widget_message, R.string.help_field_message),
		Field(CompanionWidget.SPEED, pair(), R.string.widget_speed, R.string.help_field_speed),
		Field(CompanionWidget.AGE, pair(max(20_000)), R.string.widget_age, R.string.help_field_age),
		Field(CompanionWidget.BATTERY, pair(), R.string.widget_battery, R.string.help_field_battery)
	)

	val actions = listOf(
		Action(R.string.sos_title, R.string.help_action_sos),
		Action(R.string.sos_end, R.string.help_action_end),
		Action(R.string.sos_dismiss, R.string.help_action_dismiss),
		Action(QuickMessage.entries.map { it.text }, R.string.help_action_messages),
		Action(R.string.message_read, R.string.help_action_read),
		Action(R.string.message_reset, R.string.help_action_reset),
		Action(R.string.sos_route, R.string.help_action_route, "Max"),
		Action(R.string.show_on_map, R.string.help_action_show),
		Action(R.string.rider_out, R.string.help_action_out, "Kim"),
		Action(R.string.sos_close, R.string.help_action_close)
	)
}
