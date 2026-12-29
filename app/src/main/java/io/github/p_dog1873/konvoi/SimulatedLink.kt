// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.os.Handler
import java.security.SecureRandom
import kotlin.math.sin

/**
 * Invents riders who circle around the own position. The last one gets into a dead zone from time
 * to time. They answer a call for help, and once it is over they call for help themselves for a
 * while, two of them if there are several. Messages are answered as well. The reports take the same
 * way through encryption and packing as real ones.
 *
 * @param riders what the invented ones are called and how they look
 */
class SimulatedLink(
	private val context: Context,
	private val handler: Handler,
	private val preferences: Preferences,
	private val riders: List<Rider>
) : CompanionLink {

	private val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
	private val isGroup = riders.size > 1
	private val receiver = packets(0)
	private val simulated = riders.mapIndexed { index, rider -> SimulatedRider(index, rider) }

	private var listener: CompanionLink.Listener? = null
	private var own: Report? = null
	private var startTime = 0L
	private var callStart = 0L
	private var callEnd = 0L

	private val step = object : Runnable {
		override fun run() {
			own?.let { ride(it, System.currentTimeMillis()) }
			handler.postDelayed(this, preferences.updateSeconds * 1000L)
		}
	}

	override fun start(listener: CompanionLink.Listener) {
		this.listener = listener
		startTime = System.currentTimeMillis()
		listener.onStatus(context.getString(R.string.simulation_gps))
		handler.post(step)
	}

	override fun stop() {
		handler.removeCallbacks(step)
		listener = null
	}

	override val longestPause: Long
		get() = preferences.updateSeconds * 1000L

	override fun offer(own: Report) {
		val wasCalling = this.own?.sos == true
		if (wasCalling && !own.sos) {
			callEnd = System.currentTimeMillis()
		} else if (!wasCalling && own.sos) {
			callStart = System.currentTimeMillis()
		}
		this.own = own
	}

	/** For the phone with a [number], 0 is the own one. */
	private fun packets(number: Int): Packets {
		var stamp = 0
		val nextStamp = { now: Long -> maxOf((now / 1000).toInt(), stamp + 1).also { stamp = it } }
		return if (isGroup) GroupPackets(key, ROOM, number, nextStamp) else PairPackets(key, number, nextStamp, StampFilter())
	}

	private fun ride(own: Report, now: Long) {
		val silent = simulated.lastOrNull()?.takeIf { it.isInDeadZone(own, now) }
		listener?.onStatus(
			when {
				silent != null && isGroup -> context.getString(R.string.simulation_group_dead_zone, silent.rider.name)
				silent != null -> context.getString(R.string.simulation_dead_zone)
				isGroup -> context.getString(R.string.simulation_group_riding, simulated.size)
				else -> context.getString(R.string.simulation_riding)
			}
		)
		for (rider in simulated) {
			if (rider !== silent) {
				val packet = rider.packets.pack(rider.report(own, now), now)
				receiver.unpack(packet, now)?.let { listener?.onReport(it.report, it.number) }
			}
		}
	}

	private inner class SimulatedRider(private val index: Int, val rider: Rider) {

		val packets = packets(if (isGroup) rider.number else 1)
		private var previous: Position? = null
		private var offered = 0
		private var offeredTime = 0L
		private var seen = 0
		private var answer = 0

		fun isInDeadZone(own: Report, now: Long): Boolean {
			val isBusy = isCalling(now) || own.sos || hasSeenCall(own) || own.message != 0
			return !isBusy && (now - startTime) / 1000.0 % DEAD_ZONE_CYCLE > DEAD_ZONE_CYCLE - DEAD_ZONE
		}

		private fun isCalling(now: Long) =
			index < MAX_CALLERS && callEnd != 0L && now - callEnd - index * CALLER_DELAY in 0 until SOS_DURATION

		private fun hasSeenCall(own: Report) = if (isGroup) own.seen[rider.number]?.call != null else own.hasSeenSos

		fun report(own: Report, now: Long): Report {
			answer(own, now)
			val hasSeenSos = own.sos && now - callStart >= index * ANSWER_DELAY
			return Report(
				ride(own, now),
				own.arrival?.let { it.copy(secondsLeft = (it.secondsLeft - LEAD * (index + 1)).coerceAtLeast(0)) },
				isCalling(now), hasSeenSos, answer, seen,
				battery = (80 - 7 * index - (now - startTime) / 60_000).toInt().coerceAtLeast(5),
				name = context.getString(R.string.simulation_name),
				look = rider.look,
				seen = mapOf(0 to Seen(seen, if (hasSeenSos) own.sosNumber else null))
			)
		}

		private fun ride(own: Report, now: Long): Position {
			val seconds = (now - startTime) / 1000.0
			val radius = 500 + 350 * sin(seconds / 70 + index)
			val place = own.position.movedBy(radius, seconds * DEGREES_PER_SECOND + index * 360.0 / simulated.size)
			val last = previous
			val elapsed = if (last == null) 0.0 else (now - last.time) / 1000.0
			return Position(
				latitude = place.latitude,
				longitude = place.longitude,
				speed = if (last == null || elapsed <= 0) 0f else (last.distanceTo(place) / elapsed).toFloat(),
				bearing = last?.bearingTo(place),
				time = now
			).also { previous = it }
		}

		/** In a group they confirm one after the other, but only the first one writes back. */
		private fun answer(own: Report, now: Long) {
			if (own.message != offered) {
				offered = own.message
				offeredTime = now
			}
			if (now - offeredTime < index * ANSWER_DELAY) {
				return
			}
			if (MessageBox.seenAs(offered) != seen && index == 0 && MessageBox.isReadable(offered)) {
				answer = QuickMessage.OK.code shl 4 or (offered and 15)
			} else if ((if (isGroup) own.seen[rider.number]?.message else own.seenMessage) == answer) {
				answer = 0
			}
			seen = MessageBox.seenAs(offered)
		}
	}

	companion object {
		private const val ROOM = 1
		private const val DEGREES_PER_SECOND = 1.5
		private const val DEAD_ZONE_CYCLE = 480.0
		private const val DEAD_ZONE = 225.0 // long enough for the warning
		private const val LEAD = 180
		private const val SOS_DURATION = 25_000L
		private const val MAX_CALLERS = 2
		private const val CALLER_DELAY = 7_000L
		private const val ANSWER_DELAY = 4_000L
		private val NAMES = listOf("Max", "Tom", "Eva", "Kim")
		val COUNTS = (1..NAMES.size).toList()

		/** Riders for a simulated group, who all look different from the rider with the [own] look. */
		fun group(count: Int, own: Look): List<Rider> {
			val colors = PinColor.entries - own.color
			return List(count) { Rider(NAMES[it], Look(colors[it], PinSymbol.entries[it]), it + 1) }
		}
	}
}
