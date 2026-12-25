package io.github.p_dog1873.konvoi

/**
 * Fields the rider can pick in OsmAnd under "Configure screen". No id may begin with another one,
 * because OsmAnd finds them by their beginning. OsmAnd remembers with the id where a rider put a
 * field, so they still carry the first name of this app.
 *
 * @property menuIcon icon of OsmAnd for its menus
 */
enum class CompanionWidget(val id: String, val title: String, val menuIcon: String) {

	DISTANCE("mitfahrer_widget", "Konvoi: Entfernung und Richtung", "ic_action_motorcycle_dark"),
	SPEED("mitfahrer_speed", "Konvoi: Tempo", "ic_action_speed"),
	LEAD("mitfahrer_lead", "Konvoi: Vorsprung am Ziel", "ic_action_flag"),
	AGE("mitfahrer_age", "Konvoi: Letzte Meldung", "ic_action_time"),
	SOS("mitfahrer_sos", "Konvoi: SOS", "ic_action_alert"),
	MESSAGE("mitfahrer_message", "Konvoi: Nachricht", "ic_action_message"),
	BATTERY("mitfahrer_battery", "Konvoi: Akku", "ic_action_battery");

	/** Large value and small note next to it. */
	data class Content(val value: String, val note: String)

	fun content(scene: Scene, ownArrival: Arrival?): Content {
		if (this == SOS) {
			return sos(scene)
		} else if (this == MESSAGE) {
			return message(scene.messages, scene.now)
		}
		val report = scene.companion ?: return Content(NOTHING, "wartet")
		val age = scene.now - report.position.time
		val isStale = age >= STALE_AGE
		return when (this) {
			DISTANCE -> Content(scene.own?.distanceTo(report.position)?.let { distanceText(it) } ?: NOTHING, ageText(age))
			SPEED -> if (isStale) Content(NOTHING, ageText(age)) else Content(speedText(report.position.speed), "km/h")
			LEAD -> if (isStale) Content(NOTHING, ageText(age)) else lead(ownArrival, report.arrival)
			BATTERY -> Content(report.battery?.let { "$it %" } ?: NOTHING, scene.name)
			else -> Content(ageText(age), scene.name)
		}
	}

	private fun sos(scene: Scene): Content = when {
		scene.sos.isAlarm -> Content("SOS", scene.name)
		scene.sos.own -> Content("SOS", if (scene.sos.isReceived) "angekommen" else "wird gesendet")
		scene.sos.companion -> Content("SOS", "läuft noch")
		else -> Content("SOS", "antippen")
	}

	private fun message(state: MessageState, now: Long): Content {
		val sentAge = now - state.sentTime
		val isFailed = sentAge > MessageBox.GIVE_UP
		if (state.sent != null && state.sentTime >= state.receivedTime && sentAge < if (state.isDelivered) MINUTE else SENT_SHOWN) {
			return Content(
				state.sent.short,
				if (state.isDelivered) "angekommen" else if (isFailed) "nicht angekommen" else "wird gesendet"
			)
		}
		return if (state.received != null && now - state.receivedTime < RECEIVED_SHOWN) {
			Content(state.received.short, ageText(now - state.receivedTime))
		} else {
			Content(NOTHING, "antippen")
		}
	}

	private fun lead(own: Arrival?, companion: Arrival?): Content {
		val minutes = leadMinutes(own, companion) ?: return Content(NOTHING, "kein gleiches Ziel")
		return when {
			minutes > 0 -> Content("$minutes min", "vor dir")
			minutes < 0 -> Content("${-minutes} min", "hinter dir")
			else -> Content("0 min", "gleichauf")
		}
	}

	companion object {
		const val STALE_AGE = 60_000L
		private const val MINUTE = 60_000L
		private const val SENT_SHOWN = MessageBox.GIVE_UP + 5 * MINUTE
		private const val RECEIVED_SHOWN = 10 * MINUTE
		private const val NOTHING = "–"
	}
}
