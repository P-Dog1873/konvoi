// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Handler

/**
 * Exchanges encrypted positions over a Heltec board with MeshCore companion firmware. Packets go
 * to boards in direct reach only, they are never flooded into the public mesh.
 */
class HeltecLink(
	private val context: Context,
	private val handler: Handler,
	private val preferences: Preferences,
	private val address: String,
	key: ByteArray,
	private val filter: StampFilter
) : CompanionLink, BleSerial.Listener {

	private val codec = ReportCodec(key, preferences.senderId)
	private val boardName = preferences.heltecName ?: address

	private var listener: CompanionLink.Listener? = null
	private var serial: BleSerial? = null
	private var failures = 0

	/** Set as soon as the radio settings of the board are known. */
	private var sendPlan: SendPlan? = null
	private var radio: MeshCoreFrame.SelfInfo? = null
	private var signalText = ""

	private var unanswered = 0
	private var isWaiting = false

	private val retry = Runnable { connect() }
	private val answerTimeout = Runnable { onNoAnswer() }

	override fun start(listener: CompanionLink.Listener) {
		this.listener = listener
		connect()
	}

	override fun stop() {
		listener = null
		handler.removeCallbacks(retry)
		disconnect()
	}

	override val longestPause: Long
		get() = maxOf(LONGEST_PAUSE, (radio?.let { sendInterval(it) } ?: 0) * 5 / 4) // the pauses vary a little

	override fun offer(own: Report) {
		val plan = sendPlan ?: return
		val now = System.currentTimeMillis()
		if (isWaiting || !plan.isDue(own, now)) {
			return
		}
		plan.onSent(own, now)
		ask(MeshCoreFrame.sendRawData(codec.encode(own, preferences.nextStamp(now), now)))
		RideLog.count("heltec sent")
		showReady() // the rider may have changed the interval
	}

	private fun connect() {
		val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
		if (adapter == null || !adapter.isEnabled) {
			listener?.onStatus(context.getString(R.string.heltec_bluetooth_off))
			RideLog.change("heltec", "Bluetooth off")
			handler.postDelayed(retry, RETRY_MAX)
			return
		}
		if (failures == 0) {
			listener?.onStatus(context.getString(R.string.heltec_connecting, boardName))
		}
		serial = BleSerial(context, adapter.getRemoteDevice(address), handler, this).also { it.open() }
	}

	private fun disconnect() {
		handler.removeCallbacks(answerTimeout)
		isWaiting = false
		unanswered = 0
		sendPlan = null
		radio = null
		serial?.close()
		serial = null
	}

	override fun onPairing() {
		listener?.onStatus(context.getString(R.string.heltec_pin))
		RideLog.change("heltec", "pairing")
	}

	override fun onOpen() {
		ask(MeshCoreFrame.appStart("Konvoi"))
	}

	override fun onClosed(reason: String) {
		disconnect()
		failures++
		RideLog.note("heltec closed: $reason, failure $failures")
		RideLog.change("heltec", "retrying")
		listener?.onStatus(context.getString(R.string.heltec_retry, boardName, reason))
		handler.postDelayed(retry, (RETRY_MIN shl (failures - 1).coerceAtMost(4)).coerceAtMost(RETRY_MAX))
	}

	override fun onFrame(frame: ByteArray) {
		when (val parsed = MeshCoreFrame.parse(frame)) {
			is MeshCoreFrame.SelfInfo -> onReady(parsed)
			is MeshCoreFrame.RawData -> onReceived(parsed)
			is MeshCoreFrame.Ok -> onAnswer()
			is MeshCoreFrame.Error -> onAnswer() // full queue, the next position follows anyway
			else -> Unit // messages and adverts are up to the MeshCore app
		}
	}

	private fun onReady(info: MeshCoreFrame.SelfInfo) {
		onAnswer()
		failures = 0
		radio = info
		sendPlan = SendPlan(LONGEST_PAUSE) { sendInterval(info) }
		RideLog.change("heltec", "ready, ${info.radio}, every ${sendInterval(info) / 1000} s")
		showReady()
	}

	/** As the rider wants it, but never more often than law and mesh allow. */
	private fun sendInterval(info: MeshCoreFrame.SelfInfo): Long =
		maxOf(preferences.updateSeconds * 1000L, info.radio.sendInterval(ReportCodec.PACKET_SIZE + MeshCoreFrame.AIR_OVERHEAD))

	private fun showReady() {
		val info = radio ?: return
		val text = context.getString(
			R.string.heltec_ready, info.name, info.radio.frequencyKhz / 1000.0, info.radio.spreadingFactor, sendInterval(info) / 1000
		)
		listener?.onStatus(text + signalText)
	}

	private fun onReceived(data: MeshCoreFrame.RawData) {
		val now = System.currentTimeMillis()
		val received = codec.decode(data.payload, now) ?: return
		if (!filter.isNew(received.sender, received.stamp, now)) {
			RideLog.count("heltec repeated")
			return
		}
		RideLog.note("heltec received, ${data.rssi} dBm, SNR ${data.snr}")
		signalText = "\n" + context.getString(R.string.heltec_signal, data.rssi, data.snr)
		showReady()
		listener?.onReport(received.report)
	}

	private fun ask(frame: ByteArray) {
		isWaiting = true
		handler.postDelayed(answerTimeout, ANSWER_TIMEOUT)
		serial?.write(frame)
	}

	private fun onAnswer() {
		handler.removeCallbacks(answerTimeout)
		isWaiting = false
		unanswered = 0
	}

	private fun onNoAnswer() {
		isWaiting = false
		unanswered++
		RideLog.count("heltec unanswered")
		if (unanswered >= MAX_UNANSWERED) {
			onClosed(context.getString(R.string.ble_no_answer))
		} else if (sendPlan == null) {
			ask(MeshCoreFrame.appStart("Konvoi"))
		}
	}

	private companion object {
		const val ANSWER_TIMEOUT = 5_000L
		const val MAX_UNANSWERED = 3
		const val RETRY_MIN = 2_000L
		const val RETRY_MAX = 30_000L

		/** A standing rider sends rarely, but often enough to tell them from a lost one. */
		const val LONGEST_PAUSE = 60_000L
	}
}
