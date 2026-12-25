// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.os.Handler
import java.security.SecureRandom
import kotlin.math.sin

/**
 * Invents a companion who rides circles around the own position, with a dead zone from time to
 * time. They look the way the rider chose for the own pin. They answer a call for help, and once it is
 * over they call for help themselves for a while. Messages are answered as well. The reports take the same way through encryption and packing as real ones.
 */
class SimulatedLink(
	private val context: Context,
	private val handler: Handler,
	private val preferences: Preferences
) : CompanionLink {

	private val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
	private val sender = ReportCodec(key, 1)
	private val receiver = ReportCodec(key, 2)

	private var listener: CompanionLink.Listener? = null
	private var own: Report? = null
	private var previous: Position? = null
	private var startTime = 0L
	private var stamp = 0
	private var sosEnd = 0L
	private var answered = 0
	private var answer = 0

	private val step = object : Runnable {
		override fun run() {
			ride()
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
		if (this.own?.sos == true && !own.sos) {
			sosEnd = System.currentTimeMillis() + SOS_DURATION
		}
		this.own = own
	}

	private fun ride() {
		val own = own ?: return
		val now = System.currentTimeMillis()
		val seconds = (now - startTime) / 1000.0
		val sos = now < sosEnd
		val isCalling = sos || own.sos || own.hasSeenSos || own.message != 0
		if (!isCalling && seconds % DEAD_ZONE_CYCLE > DEAD_ZONE_CYCLE - DEAD_ZONE) {
			listener?.onStatus(context.getString(R.string.simulation_dead_zone))
			return
		}
		listener?.onStatus(context.getString(R.string.simulation_riding))
		val radius = 500 + 350 * sin(seconds / 70)
		val place = own.position.movedBy(radius, seconds * DEGREES_PER_SECOND)
		val last = previous
		val elapsed = if (last == null) 0.0 else (now - last.time) / 1000.0
		val position = Position(
			latitude = place.latitude,
			longitude = place.longitude,
			speed = if (last == null || elapsed <= 0) 0f else (last.distanceTo(place) / elapsed).toFloat(),
			bearing = last?.bearingTo(place),
			time = now
		)
		previous = position
		val arrival = own.arrival?.let { it.copy(secondsLeft = (it.secondsLeft - LEAD).coerceAtLeast(0)) }
		if (own.message != 0 && own.message != answered) {
			answered = own.message
			answer = QuickMessage.OK.code shl 4 or (own.message and 15)
		} else if (own.seenMessage == answer) {
			answer = 0
		}
		val battery = (80 - seconds / 60).toInt().coerceAtLeast(5)
		val name = context.getString(R.string.simulation_name)
		val report = Report(position, arrival, sos, own.sos, answer, own.message, battery, name = name, look = preferences.ownLook)
		val packet = sender.encode(report, stamp++, now)
		receiver.decode(packet, now)?.let { listener?.onReport(it.report) }
	}

	private companion object {
		const val DEGREES_PER_SECOND = 1.5
		const val DEAD_ZONE_CYCLE = 480.0
		const val DEAD_ZONE = 225.0 // long enough for the warning
		const val LEAD = 180
		const val SOS_DURATION = 25_000L
	}
}
