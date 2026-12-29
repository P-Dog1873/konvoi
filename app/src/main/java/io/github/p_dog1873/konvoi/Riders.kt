// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * All other riders of a ride. The own call for help and the own messages go to everybody, but every
 * rider confirms them separately, so each [Rider] keeps track of them on their own.
 *
 * @param isRoom they ride in a [Room], even if only one other rider is in it
 */
class Riders(val all: List<Rider>, private val isRoom: Boolean = false) {

	/** @property rider who loses the others, null if it is this rider */
	class Loss(val rider: Rider?, val distance: Double)

	private val ownGuard = DistanceGuard()

	init {
		val sos = Sos() // the own call must have the same number for everybody
		all.forEach { it.sos = sos }
	}

	/** Without those who ended the ride. If only two ride together, the other one always stays in sight. */
	val present: List<Rider>
		get() = if (all.size == 1) all else all.filter { !it.hasLeft }

	val isCalling: Boolean
		get() = all.any { it.sos.own }

	val hasAlarm: Boolean
		get() = all.any { it.sos.isAlarm }

	operator fun get(number: Int): Rider? = all.find { it.number == number }

	/** The present rider who comes after the one with [number], null if everybody has left. */
	fun after(number: Int): Rider? = present.firstOrNull { it.number > number } ?: present.firstOrNull()

	/** Without a [message] all messages are forgotten and the own one is taken back. */
	fun send(message: Message?, now: Long) = all.forEach {
		if (message == null) it.messages.reset(now) else it.messages.send(message, now)
	}

	fun markRead() = all.forEach { it.messages.markRead() }

	/** The own message as long as somebody has not confirmed it yet, otherwise 0. */
	fun outgoing(now: Long): Int = waiting(now)?.outgoing(now) ?: 0

	private fun waiting(now: Long): MessageBox? = present.map { it.messages }.find { it.outgoing(now) != 0 }

	/** Adds everything that is between the riders to the rest of the own report. */
	fun complete(own: Report, now: Long): Report {
		val first = all.first()
		return own.copy(
			sos = first.sos.own,
			hasSeenSos = first.sos.companion,
			message = outgoing(now),
			seenMessage = first.messages.seen,
			sosNumber = first.sos.number,
			knowsName = first.hasToldName,
			ownMessage = waiting(now)?.outgoingText(now),
			seen = if (isRoom) all.associate { it.number to seenFrom(it) } else emptyMap()
		)
	}

	/** Everybody who can hear this rider at all knows about the end of the own ride. */
	val hasEverybodySeenFarewell: Boolean
		get() = all.all { it.hasLeft || it.report?.hasSeenFarewell ?: true }

	private fun seenFrom(rider: Rider) = Seen(
		rider.messages.seen,
		if (rider.sos.companion) rider.sos.companionNumber else null,
		rider.hasSaidGoodbye
	)

	/**
	 * Riders who have just lost the others. In a group only those count who have nobody near, so two
	 * who take another way together do not cause a warning.
	 *
	 * @param staleAge with older positions nobody knows where the riders are by now
	 */
	fun losses(own: Position, now: Long, staleAge: Long, limit: Int): List<Loss> {
		val present = present
		val losses = present.mapNotNull { rider ->
			val others = present.filter { it !== rider }.mapNotNull { it.place } + own
			rider.losingDistance(others, now, staleAge, limit)?.let { Loss(rider, it) }
		}
		if (present.size < 2) {
			return losses // for two it is the same distance
		}
		val ownLoss = ownGuard.losingDistance(own, present.mapNotNull { it.place }, now, staleAge, limit)
		return losses + listOfNotNull(ownLoss?.let { Loss(null, it) })
	}
}
