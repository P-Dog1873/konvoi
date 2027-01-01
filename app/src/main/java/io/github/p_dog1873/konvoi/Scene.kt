// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** What the map and the windows show of one other rider. */
class Scene(
	val name: String,
	val companion: Report?,
	val trail: Map<Int, Position>,
	val own: Position?,
	/** Last known own direction of travel, also while standing. */
	val ownBearing: Float?,
	val now: Long,
	val sos: Sos = Sos(),
	val messages: MessageState = MessageState(),
	/** Changes with every drawing to let a call for help blink. */
	val isBright: Boolean = false,
	/** Older positions are shown as outdated. */
	val staleAge: Long = CompanionWidget.STALE_AGE,
	/** Minutes without contact, null as long as everything is fine. */
	val lostMinutes: Int? = null,
	val look: Look = Look(),
	/** See [Rider.number]. */
	val number: Int = 0,
	val hasLeft: Boolean = false,
	/** See [MapDirections]. */
	val gpsBearing: Float? = ownBearing,
	/** See [ContactGuard.silence]. */
	val silence: Long? = null
) {
	val topic: Topic = Topic.of(sos, lostMinutes, messages, now)

	val place: Position?
		get() = companion?.position

	/** Whether the position is recent and there is contact. */
	val isFresh: Boolean
		get() = lostMinutes == null && place?.let { now - it.time < staleAge } ?: false

	/**
	 * Minutes since something arrived, null as long as that is normal. An old position alone does not
	 * count, without GPS the phone of the rider keeps on sending the last one.
	 */
	val quietMinutes: Int?
		get() = (if (hasLeft) place?.let { now - it.time } else silence)?.takeIf { it >= staleAge }?.let { (it / 60_000).toInt() }

	/** Name, distance and age of the position in one line. */
	fun line(texts: Texts): String {
		val place = place ?: return listOf(name, texts.get(R.string.field_waiting)).joinToString(SEPARATOR)
		val distance = own?.distanceTo(place)?.let { texts.distance(it) }
		return listOfNotNull(name, distance, texts.age(now - place.time)).joinToString(SEPARATOR)
	}

	/** What the rider wrote last and when, null if there is nothing. */
	fun lastMessage(texts: Texts, now: Long): String? =
		messages.received?.let { texts.get(R.string.message_last, name, it.words(texts), texts.age(now - messages.receivedTime)) }

	companion object {
		const val SEPARATOR = " · "
	}
}

/**
 * What the map and the windows show of all other riders. With a single one everything looks as if
 * there was no group.
 *
 * @param all at least one
 * @param picked number of the rider whose values the fields show
 * @param featured number of the rider the overview shows as long as all is well, see [FarthestRider]
 * @param isPicking right after a tap, when the field for the direction shows only the picked rider
 */
class Convoy(all: List<Scene>, picked: Int = 0, featured: Int? = null, val isPicking: Boolean = false) {

	val isGroup = all.size > 1

	/** Whoever ended the ride does not count in a group any more. */
	val present: List<Scene> = if (isGroup) all.filter { !it.hasLeft } else all

	/** The rider whose values the fields show, null if everybody has left. */
	val shown: Scene? = present.find { it.number == picked } ?: present.firstOrNull()

	/** Null as long as somebody is still awaited, the overview tells that instead. */
	val featured: Scene? = present.find { isGroup && it.number == featured }.takeIf { present.all { it.companion != null } }

	/** Whether the field for the direction shows all riders at once. */
	val showsDirections: Boolean = isGroup && !isPicking && present.isNotEmpty()

	val now = all.first().now
	val isBright = all.first().isBright

	/** Riders whose call for help needs attention. */
	val alarms = present.filter { it.sos.isAlarm }

	/** Riders who call for help, no matter whether the alarm is off on this phone. */
	val callers = present.filter { it.sos.companion }

	val lost = present.filter { it.lostMinutes != null }

	/** Riders nothing has come from during this ride. */
	val awaited = present.filter { it.companion == null }

	/** Riders whose message is still to be read, the latest one first. */
	val unread = present.filter { it.messages.isReceivedShown(now) && !it.messages.isRead }.sortedByDescending { it.messages.receivedTime }

	/** Riders the overview offers a route to: the other one of two, in a group those it is about right now. */
	val routes: List<Scene>
		get() = when {
			!isGroup -> present
			callers.isNotEmpty() -> callers
			topic == Topic.LOST -> lost
			topic == Topic.RECEIVED -> unread
			else -> emptyList()
		}.filter { it.place != null }

	/** Calls for help of all riders together. */
	val sos: Sos = if (!isGroup) all.first().sos else Sos(
		own = all.first().sos.own,
		number = all.first().sos.number,
		isReceived = present.isNotEmpty() && present.all { it.sos.isReceived },
		companion = callers.isNotEmpty(),
		isDismissed = callers.isNotEmpty() && alarms.isEmpty()
	)

	/** The rider who wrote last, null if there is no message. */
	val writer: Scene? = present.filter { it.messages.received != null }.maxByOrNull { it.messages.receivedTime }

	/** The own message and the last one of the others. It counts as delivered once everybody has got it. */
	val messages: MessageState = when {
		!isGroup -> all.first().messages
		present.isEmpty() -> MessageState()
		else -> all.first().messages.copy(
			received = writer?.messages?.received,
			receivedTime = writer?.messages?.receivedTime ?: 0,
			isDelivered = present.all { it.messages.isDelivered },
			isUnsupported = present.any { it.messages.isUnsupported },
			isRead = writer?.messages?.isRead ?: false
		)
	}

	val topic: Topic = Topic.of(sos, lost.firstOrNull()?.lostMinutes, messages, now)

	/** What became of the own call for help. */
	fun sosProgress(texts: Texts): String {
		val count = present.count { it.sos.isReceived }
		return when {
			sos.isReceived -> texts.get(R.string.field_delivered)
			count > 0 -> texts.get(R.string.field_count, count, present.size)
			else -> texts.get(R.string.field_sending)
		}
	}

	/** What became of the own message. */
	fun messageProgress(texts: Texts, now: Long = this.now): String {
		val count = present.count { it.messages.isDelivered }
		return if (messages.isDelivered || count == 0) texts.get(messages.progress(now))
		else texts.get(R.string.field_count, count, present.size)
	}

	/** How many are there and who is not, in two parts. */
	fun attendance(texts: Texts): Pair<String, String> {
		val missing = lost + awaited
		return Pair(
			texts.get(R.string.group_there, present.size - missing.size, present.size),
			when {
				present.isEmpty() -> texts.get(R.string.group_nobody)
				missing.isEmpty() -> texts.get(R.string.group_all)
				else -> texts.get(R.string.group_waiting, names(missing))
			}
		)
	}

	companion object {
		fun names(scenes: List<Scene>): String = scenes.joinToString { it.name }
	}
}
