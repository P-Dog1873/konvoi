// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Handler

/**
 * Connection to a Heltec board with MeshCore companion firmware. It comes back on its own when it
 * gets lost.
 *
 * A group needs the same radio settings on all boards. The board keeps new ones forever, so the old
 * ones are stored on this phone before, until [restore] has brought them back.
 *
 * @param wanted radio settings the board has to have, null to leave them alone
 */
class HeltecBoard(
	private val context: Context,
	private val handler: Handler,
	private val preferences: Preferences,
	private val address: String,
	private val wanted: LoraSettings?,
	private val listener: Listener
) : BleSerial.Listener {

	interface Listener {

		fun onStatus(text: String)

		/** Everything is as it should be, packets can be sent now. */
		fun onReady(info: MeshCoreFrame.SelfInfo)

		/** Called before the next attempt to connect. */
		fun onLost()

		fun onPacket(data: MeshCoreFrame.RawData)
	}

	/** Null as long as the board is not ready. */
	var info: MeshCoreFrame.SelfInfo? = null
		private set

	/** Nothing can be sent while an answer of the board is missing. */
	val isIdle: Boolean
		get() = info != null && !isWaiting && onRestored == null

	private val name = preferences.heltecName ?: address
	private var serial: BleSerial? = null
	private var failures = 0
	private var unanswered = 0
	private var isWaiting = false

	/** Attempts to change the radio settings since the last success. */
	private var changes = 0
	private var isChanging = false

	/** Only asked for before the radio settings change, null until the board has told it. */
	private var device: MeshCoreFrame.DeviceInfo? = null
	private var deviceQueries = 0
	private var onRestored: ((Boolean) -> Unit)? = null

	private val retry = Runnable { connect() }
	private val answerTimeout = Runnable { onNoAnswer() }
	private val restoreTimeout = Runnable { finishRestoring(false) }

	fun open() = connect()

	fun close() {
		handler.removeCallbacks(retry)
		handler.removeCallbacks(restoreTimeout)
		onRestored = null
		disconnect()
	}

	/** Returns false if the board cannot take it now. */
	fun send(payload: ByteArray): Boolean {
		if (!isIdle) {
			return false
		}
		ask(MeshCoreFrame.sendRawData(payload))
		return true
	}

	/**
	 * Gives the board the radio settings back it had before the group. Nothing can be sent any more
	 * after that.
	 *
	 * @param onDone gets false if it did not work, then the settings stay stored for another attempt
	 */
	fun restore(onDone: (Boolean) -> Unit) {
		if (preferences.radioBackup(address) == null) {
			onDone(true)
		} else if (info == null) {
			onDone(false)
		} else if (onRestored == null) {
			onRestored = onDone
			changes = 0
			handler.postDelayed(restoreTimeout, RESTORE_TIMEOUT)
			if (!isWaiting) {
				askForSettings()
			}
		}
	}

	private fun finishRestoring(isDone: Boolean) {
		handler.removeCallbacks(restoreTimeout)
		val done = onRestored ?: return
		onRestored = null
		RideLog.note("heltec radio restored: $isDone")
		done(isDone)
	}

	private fun connect() {
		val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
		if (adapter == null || !adapter.isEnabled) {
			listener.onStatus(context.getString(R.string.heltec_bluetooth_off))
			RideLog.change("heltec", "Bluetooth off")
			handler.postDelayed(retry, RETRY_MAX)
			return
		}
		if (failures == 0) {
			listener.onStatus(context.getString(R.string.heltec_connecting, name))
		}
		serial = BleSerial(context, adapter.getRemoteDevice(address), handler, this).also { it.open() }
	}

	private fun disconnect() {
		handler.removeCallbacks(answerTimeout)
		isWaiting = false
		isChanging = false
		unanswered = 0
		changes = 0
		device = null
		deviceQueries = 0
		info = null
		serial?.close()
		serial = null
	}

	override fun onPairing() {
		listener.onStatus(context.getString(R.string.heltec_pin))
		RideLog.change("heltec", "pairing")
	}

	override fun onOpen() = askForSettings()

	override fun onClosed(reason: String) {
		disconnect()
		failures++
		RideLog.note("heltec closed: $reason, failure $failures")
		RideLog.change("heltec", "retrying")
		listener.onLost()
		listener.onStatus(context.getString(R.string.heltec_retry, name, reason))
		handler.postDelayed(retry, (RETRY_MIN shl (failures - 1).coerceAtMost(4)).coerceAtMost(RETRY_MAX))
		finishRestoring(false)
	}

	override fun onFrame(frame: ByteArray) {
		when (val parsed = MeshCoreFrame.parse(frame)) {
			is MeshCoreFrame.SelfInfo -> onSettings(parsed)
			is MeshCoreFrame.DeviceInfo -> onDevice(parsed)
			is MeshCoreFrame.RawData -> if (info != null) listener.onPacket(parsed)
			is MeshCoreFrame.Ok -> onDone()
			is MeshCoreFrame.Error -> onDone() // full queue, the next position follows anyway
			else -> Unit // messages and adverts are up to the MeshCore app
		}
	}

	/** Changed settings are read again to see whether the board really has them. */
	private fun onDone() {
		onAnswer()
		if (isChanging || onRestored != null) {
			isChanging = false
			askForSettings()
		}
	}

	private fun onDevice(new: MeshCoreFrame.DeviceInfo) {
		device = new
		onDone()
	}

	private fun onSettings(new: MeshCoreFrame.SelfInfo) {
		onAnswer()
		val radio = new.radio
		val old = if (onRestored != null) preferences.radioBackup(address) else null
		if (old != null) {
			if (radio != old.radio) {
				change(old.radio, old.isRepeating)
			} else {
				preferences.setRadioBackup(address, null)
				finishRestoring(true)
			}
		} else if (wanted != null && !radio.isEuropean) {
			RideLog.change("heltec", "not in Europe, $radio")
			listener.onStatus(context.getString(R.string.heltec_not_european, name, radio.frequencyKhz / 1000.0))
		} else if (wanted != null && !radio.hears(wanted)) {
			listener.onStatus(context.getString(R.string.heltec_changing, name))
			val isOwn = RadioBeat.entries.none { it.radio.hears(radio) }
			if (isOwn || preferences.radioBackup(address) == null) {
				if (device == null && deviceQueries < MAX_DEVICE_QUERIES) {
					askForDevice()
					return
				}
				preferences.setRadioBackup(address, RadioBackup(radio, device?.isRepeating == true))
			}
			change(wanted, false)
		} else {
			failures = 0
			changes = 0
			info = new
			RideLog.change("heltec", "ready, $radio")
			listener.onReady(new)
		}
	}

	private fun change(radio: LoraSettings, isRepeating: Boolean) {
		if (++changes > MAX_CHANGES) {
			onClosed(context.getString(R.string.ble_radio_refused))
			return
		}
		RideLog.note("heltec radio changes to $radio, repeating: $isRepeating")
		isChanging = true
		ask(MeshCoreFrame.setRadio(radio, isRepeating))
	}

	/** Part of a change, the radio settings are read again after the answer. */
	private fun askForDevice() {
		deviceQueries++
		isChanging = true
		ask(MeshCoreFrame.deviceQuery())
	}

	private fun askForSettings() = ask(MeshCoreFrame.appStart("Konvoi"))

	private fun ask(frame: ByteArray) {
		isWaiting = true
		handler.removeCallbacks(answerTimeout)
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
		isChanging = false
		unanswered++
		RideLog.count("heltec unanswered")
		if (unanswered >= MAX_UNANSWERED) {
			onClosed(context.getString(R.string.ble_no_answer))
		} else if (info == null || onRestored != null) {
			askForSettings()
		}
	}

	private companion object {
		const val ANSWER_TIMEOUT = 5_000L
		const val MAX_UNANSWERED = 3
		const val MAX_CHANGES = 2
		const val MAX_DEVICE_QUERIES = 3
		const val RESTORE_TIMEOUT = 8_000L
		const val RETRY_MIN = 2_000L
		const val RETRY_MAX = 30_000L
	}
}
