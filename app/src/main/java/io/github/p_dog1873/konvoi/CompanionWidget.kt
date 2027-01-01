// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Fields the rider can pick in OsmAnd under "Configure screen". No id may begin with another one,
 * because OsmAnd finds them by their beginning. OsmAnd remembers with the id where a rider put a
 * field, so they still carry the first name of this app. OsmAnd lists them in this order, those that
 * show several things at once come first.
 *
 * @property title resource
 * @property menuIcon icon of OsmAnd for its menus
 */
enum class CompanionWidget(val id: String, val title: Int, val menuIcon: String) {

	/** Shows only what matters most right now and opens [OverviewActivity]. In a group see also [FarthestRider], for two it leaves the distance to [DISTANCE]. */
	OVERVIEW("mitfahrer_overview", R.string.widget_overview, "ic_action_group2"),

	/** Where the other one is, a tap shows them on the map. In a group the directions of all riders at once, see [GroupDirections], and a tap shows them one by one. */
	DISTANCE("mitfahrer_widget", R.string.widget_distance, "ic_action_target_direction_on"),
	SOS("mitfahrer_sos", R.string.widget_sos, "ic_action_alert"),
	MESSAGE("mitfahrer_message", R.string.widget_message, "ic_action_message"),
	SPEED("mitfahrer_speed", R.string.widget_speed, "ic_action_speed"),
	AGE("mitfahrer_age", R.string.widget_age, "ic_action_time"),
	BATTERY("mitfahrer_battery", R.string.widget_battery, "ic_action_battery");

	/** Large value and small note next to it. */
	data class Content(val value: String, val note: String)

	/** @param directions of all riders, for the group */
	fun content(convoy: Convoy, texts: Texts, directions: GroupDirections? = null): Content = when {
		!convoy.isGroup -> content(convoy.present.first(), texts)
		this == SOS -> groupSos(convoy, texts)
		this == MESSAGE -> groupMessage(convoy, texts)
		this == OVERVIEW -> groupOverview(convoy, texts)
		this == DISTANCE && convoy.showsDirections && directions != null ->
			Content(directions.value, directions.details ?: texts.get(R.string.field_direction))
		else -> {
			val scene = convoy.shown
			if (scene == null) Content(NOTHING, texts.get(R.string.group_nobody))
			else if (this == DISTANCE) picked(scene, texts)
			else content(scene, texts).let { if (it.note == scene.name) it else it.copy(note = note(scene.name, it.note)) }
		}
	}

	/** A small field has hardly any room next to the distance, so the name has to be enough. The age of an old position matters more than the name, which the color tells as well. */
	private fun picked(scene: Scene, texts: Texts): Content =
		content(scene, texts).let { it.copy(note = if (scene.isFresh || scene.place == null) scene.name else note(it.note, scene.name)) }

	fun content(scene: Scene, texts: Texts): Content {
		if (this == SOS) {
			return sos(scene, texts)
		} else if (this == MESSAGE) {
			return message(scene.messages, scene.now, texts)
		} else if (this == OVERVIEW) {
			return overview(scene, texts)
		}
		val report = scene.companion ?: return Content(NOTHING, texts.get(R.string.field_waiting))
		val age = scene.now - report.position.time
		val isStale = age >= scene.staleAge
		return when (this) {
			DISTANCE -> Content(scene.own?.distanceTo(report.position)?.let { texts.distance(it) } ?: NOTHING, texts.age(age))
			SPEED -> if (isStale) Content(NOTHING, texts.age(age)) else Content(texts.speed(report.position.speed), texts.speedUnit)
			BATTERY -> Content(report.battery?.let { texts.get(R.string.percent, it) } ?: NOTHING, scene.name)
			else -> if (scene.lostMinutes == null) Content(texts.age(age), scene.name)
			else Content("${scene.lostMinutes} min", texts.get(R.string.field_lost))
		}
	}

	private fun sos(scene: Scene, texts: Texts): Content = when {
		scene.sos.isAlarm -> Content("SOS", scene.name)
		scene.sos.own -> Content("SOS", texts.get(if (scene.sos.isReceived) R.string.field_delivered else R.string.field_sending))
		scene.sos.companion -> Content("SOS", texts.get(R.string.field_running))
		else -> Content("SOS", texts.get(R.string.field_tap))
	}

	private fun message(state: MessageState, now: Long, texts: Texts): Content = when {
		state.sent != null && state.isSentShown(now) -> Content(state.sent.shortWords(texts), texts.get(state.progress(now)))
		state.received != null && state.isReceivedShown(now) ->
			Content(state.received.shortWords(texts), texts.age(now - state.receivedTime))
		else -> Content(NOTHING, texts.get(R.string.field_tap))
	}

	private fun groupSos(convoy: Convoy, texts: Texts): Content = when {
		convoy.sos.isAlarm -> Content("SOS", Convoy.names(convoy.alarms))
		convoy.sos.own -> Content("SOS", convoy.sosProgress(texts))
		convoy.sos.companion -> Content("SOS", texts.get(R.string.field_running))
		else -> Content("SOS", texts.get(R.string.field_tap))
	}

	private fun groupMessage(convoy: Convoy, texts: Texts): Content {
		val state = convoy.messages
		val content = message(state, convoy.now, texts)
		return when {
			state.isSentShown(convoy.now) -> content.copy(note = convoy.messageProgress(texts))
			state.isReceivedShown(convoy.now) -> content.copy(note = note(convoy.writer?.name, content.note))
			else -> content
		}
	}

	private fun groupOverview(convoy: Convoy, texts: Texts): Content = when (convoy.topic) {
		Topic.SOS -> convoy.alarms.singleOrNull()?.let { overview(it, texts) } ?: groupSos(convoy, texts)
		Topic.LOST -> convoy.lost.singleOrNull()?.let { Content(texts.get(R.string.field_missing), note(it.name, "${it.lostMinutes} min")) }
			?: Content(texts.get(R.string.field_missing_many), Convoy.names(convoy.lost))
		Topic.SOS_RUNNING -> Content("SOS", Convoy.names(convoy.callers))
		Topic.RECEIVED, Topic.SENT -> groupMessage(convoy, texts)
		Topic.NONE -> convoy.featured?.let { farthest(it, texts) } ?: convoy.attendance(texts).let { (count, note) -> Content(count, note) }
	}

	/** Says why it is this rider, unless the age of the position is more important. */
	private fun farthest(scene: Scene, texts: Texts): Content =
		place(scene, texts).let { if (it.note == scene.name) it.copy(note = texts.get(R.string.field_farthest, scene.name)) else it }

	private fun note(vararg parts: String?) = parts.filterNotNull().joinToString(Scene.SEPARATOR)

	/** The value tells what is going on, the note who it is about. */
	private fun overview(scene: Scene, texts: Texts): Content {
		val distance = scene.place?.let { scene.own?.distanceTo(it) }?.let { texts.distance(it) }
		fun note(detail: String?) = note(scene.name, detail)
		return when (scene.topic) {
			Topic.SOS -> if (scene.sos.isAlarm) Content("SOS", note(distance)) else sos(scene, texts)
			Topic.LOST -> Content(texts.get(R.string.field_missing), note("${scene.lostMinutes} min"))
			Topic.SOS_RUNNING -> Content("SOS", scene.name) // OsmAnd cuts off longer notes, the pale icon tells the rest
			Topic.RECEIVED -> message(scene.messages, scene.now, texts).let { it.copy(note = note(it.note)) }
			Topic.SENT -> message(scene.messages, scene.now, texts)
			Topic.NONE -> there(scene, texts)
		}
	}

	/** For two riders, [DISTANCE] tells how far away the other one is. */
	private fun there(scene: Scene, texts: Texts): Content {
		if (scene.place == null) {
			return place(scene, texts)
		}
		return scene.quietMinutes?.let { Content("$it min", texts.get(R.string.field_quiet)) }
			?: Content(texts.get(R.string.field_there), scene.name)
	}

	/** How far away, and how long ago if that is not fresh any more. */
	private fun place(scene: Scene, texts: Texts): Content {
		val place = scene.place ?: return Content(NOTHING, texts.get(R.string.field_waiting))
		val age = scene.now - place.time
		val distance = scene.own?.distanceTo(place)?.let { texts.distance(it) }
		return Content(distance ?: NOTHING, note(scene.name, if (age >= scene.staleAge) texts.age(age) else null))
	}

	companion object {
		const val STALE_AGE = 60_000L
		private const val NOTHING = "–"
	}
}
