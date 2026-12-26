// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import java.time.DateTimeException

/**
 * Exchanges encrypted positions over a [HeltecBoard]. Packets go to boards in direct reach only,
 * they are never flooded into the public mesh.
 *
 * @param group null for two riders, who send whenever it suits them
 */
class HeltecLink(
	private val context: Context,
	private val handler: Handler,
	private val preferences: Preferences,
	address: String,
	private val packets: Packets,
	private val group: Group? = null
) : CompanionLink, HeltecBoard.Listener {

	/**
	 * @property size riders in the room
	 * @property ownNumber place of this rider in it
	 */
	class Group(val beat: RadioBeat, val size: Int, val ownNumber: Int)

	private val board = HeltecBoard(context, handler, preferences, address, group?.beat?.radio, this)
	private var listener: CompanionLink.Listener? = null
	private var sendPlan: SendPlan? = null
	private var turns: Turns? = null
	private var latest: Report? = null
	private var signalText = ""

	private val turn = Runnable {
		latest?.let { sendIfDue(it) }
		awaitTurn()
	}

	override fun start(listener: CompanionLink.Listener) {
		this.listener = listener
		board.open()
	}

	override fun stop() {
		listener = null
		onLost()
		board.close()
	}

	override fun finish(onDone: () -> Unit) {
		handler.removeCallbacks(turn)
		sendPlan = null
		if (group == null) onDone() else board.restore { onDone() }
	}

	override val longestPause: Long
		get() = if (group != null) group.beat.seconds * 2_000L
		else maxOf(LONGEST_PAUSE, (board.info?.let { sendInterval(it.radio) } ?: 0) * 5 / 4) // the pauses vary a little

	override fun offer(own: Report) {
		latest = own
		if (group == null || sendPlan?.isUrgent(own) == true) {
			sendIfDue(own)
		}
	}

	private fun sendIfDue(own: Report) {
		val plan = sendPlan ?: return
		val now = System.currentTimeMillis()
		if (!board.isIdle || !plan.isDue(own, now)) {
			return
		}
		plan.onSent(own, now)
		board.send(packets.pack(own, now))
		RideLog.count("heltec sent")
		showReady() // the rider may have changed the interval
	}

	private fun awaitTurn() {
		val turns = turns ?: return
		handler.removeCallbacks(turn)
		handler.postDelayed(turn, turns.untilNext(group!!.ownNumber, satelliteTime()))
	}

	override fun onLost() {
		handler.removeCallbacks(turn)
		sendPlan = null
		turns = null
	}

	override fun onReady(info: MeshCoreFrame.SelfInfo) {
		if (group == null) {
			sendPlan = SendPlan(LONGEST_PAUSE) { sendInterval(info.radio) }
		} else {
			val beat = group.beat.seconds * 1000L
			// a little less, so that a turn is never missed because the last one was a bit late
			sendPlan = SendPlan(beat * 2, { 0.0 }) { beat * 9 / 20 }
			turns = Turns(beat, group.size, info.radio.airtimeMillis(GroupCodec.PACKET_SIZE + MeshCoreFrame.AIR_OVERHEAD))
			RideLog.note("clock differs by ${System.currentTimeMillis() - satelliteTime()} ms")
			awaitTurn()
		}
		showReady()
	}

	/** As the rider wants it, but never more often than law and mesh allow. */
	private fun sendInterval(radio: LoraSettings): Long =
		maxOf(preferences.updateSeconds * 1000L, radio.sendInterval(ReportCodec.PACKET_SIZE + MeshCoreFrame.AIR_OVERHEAD))

	private fun showReady() {
		val info = board.info ?: return
		val seconds = group?.beat?.seconds ?: (sendInterval(info.radio) / 1000).toInt()
		val text = context.getString(
			R.string.heltec_ready, info.name, info.radio.frequencyKhz / 1000.0, info.radio.spreadingFactor, seconds
		)
		onStatus(text + signalText)
	}

	override fun onStatus(text: String) {
		listener?.onStatus(text)
	}

	override fun onPacket(data: MeshCoreFrame.RawData) {
		val arrived = packets.unpack(data.payload, System.currentTimeMillis()) ?: return
		if (!arrived.isNew) {
			RideLog.count("heltec repeated")
			return
		}
		val deviation = turns?.let { ", ${it.deviation(arrived.number, satelliteTime())} ms off the turn of ${arrived.number}" } ?: ""
		RideLog.note("heltec received, ${data.rssi} dBm, SNR ${data.snr}$deviation")
		signalText = "\n" + context.getString(R.string.heltec_signal, data.rssi, data.snr)
		showReady()
		listener?.onReport(arrived.report, arrived.number)
	}

	/** The same for all riders, even if the clock of a phone is wrong. */
	private fun satelliteTime(): Long {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			try {
				return SystemClock.currentGnssTimeClock().millis()
			} catch (_: DateTimeException) {
				// no satellite was seen since the phone started
			}
		}
		return System.currentTimeMillis()
	}

	private companion object {
		/** A standing rider sends rarely, but often enough to tell them from a lost one. */
		const val LONGEST_PAUSE = 60_000L
	}
}
