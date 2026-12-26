// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Fields the rider can pick in OsmAnd under "Configure screen". No id may begin with another one,
 * because OsmAnd finds them by their beginning. OsmAnd remembers with the id where a rider put a
 * field, so they still carry the first name of this app.
 *
 * @property title resource
 * @property menuIcon icon of OsmAnd for its menus
 */
enum class CompanionWidget(val id: String, val title: Int, val menuIcon: String) {

	DISTANCE("mitfahrer_widget", R.string.widget_distance, "ic_action_motorcycle_dark"),
	SPEED("mitfahrer_speed", R.string.widget_speed, "ic_action_speed"),
	LEAD("mitfahrer_lead", R.string.widget_lead, "ic_action_flag"),
	AGE("mitfahrer_age", R.string.widget_age, "ic_action_time"),
	SOS("mitfahrer_sos", R.string.widget_sos, "ic_action_alert"),
	MESSAGE("mitfahrer_message", R.string.widget_message, "ic_action_message"),
	BATTERY("mitfahrer_battery", R.string.widget_battery, "ic_action_battery"),

	/** Shows only what matters most right now and opens [OverviewActivity]. */
	OVERVIEW("mitfahrer_overview", R.string.widget_overview, "ic_action_info_dark");

	/** Large value and small note next to it. */
	data class Content(val value: String, val note: String)

	fun content(scene: Scene, ownArrival: Arrival?, texts: Texts): Content {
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
			LEAD -> if (isStale) Content(NOTHING, texts.age(age)) else lead(ownArrival, report.arrival, texts)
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
		state.sent != null && state.isSentShown(now) -> Content(texts.get(state.sent.short), texts.get(state.progress(now)))
		state.received != null && state.isReceivedShown(now) ->
			Content(texts.get(state.received.short), texts.age(now - state.receivedTime))
		else -> Content(NOTHING, texts.get(R.string.field_tap))
	}

	/** The value tells what is going on, the note who it is about. */
	private fun overview(scene: Scene, texts: Texts): Content {
		val position = scene.companion?.position
		val distance = position?.let { scene.own?.distanceTo(it) }?.let { texts.distance(it) }
		fun note(detail: String?) = listOfNotNull(scene.name, detail).joinToString(SEPARATOR)
		return when (scene.topic) {
			Topic.SOS -> if (scene.sos.isAlarm) Content("SOS", note(distance)) else sos(scene, texts)
			Topic.LOST -> Content(texts.get(R.string.field_missing), note("${scene.lostMinutes} min"))
			Topic.SOS_RUNNING -> Content("SOS", note(texts.get(R.string.field_running)))
			Topic.RECEIVED -> message(scene.messages, scene.now, texts).let { it.copy(note = note(it.note)) }
			Topic.SENT -> message(scene.messages, scene.now, texts)
			Topic.NONE -> {
				val age = scene.now - (position ?: return Content(NOTHING, texts.get(R.string.field_waiting))).time
				Content(distance ?: NOTHING, note(if (age >= scene.staleAge) texts.age(age) else null))
			}
		}
	}

	private fun lead(own: Arrival?, companion: Arrival?, texts: Texts): Content {
		val minutes = leadMinutes(own, companion) ?: return Content(NOTHING, texts.get(R.string.field_other_destination))
		return when {
			minutes > 0 -> Content("$minutes min", texts.get(R.string.field_ahead))
			minutes < 0 -> Content("${-minutes} min", texts.get(R.string.field_behind))
			else -> Content("0 min", texts.get(R.string.field_level))
		}
	}

	companion object {
		const val STALE_AGE = 60_000L
		private const val SEPARATOR = " · "
		private const val NOTHING = "–"
	}
}
