// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.ParcelUuid

/**
 * Looks for MeshCore boards nearby. A board connected to another phone stays invisible, one
 * connected to another app on this phone is found by its name.
 */
@SuppressLint("MissingPermission") // checked by the main screen
class HeltecSearch(private val context: Context, private val handler: Handler) {

	/** @property isTaken another app on this phone is connected to it */
	class Board(val address: String, val name: String, val isTaken: Boolean)

	interface Listener {

		/** Called once for every board. */
		fun onFound(board: Board)

		/** The time is over. Not called after [cancel]. */
		fun onDone()
	}

	private val found = HashSet<String>()
	private var listener: Listener? = null

	private val callback = object : ScanCallback() {
		override fun onScanResult(callbackType: Int, result: ScanResult) {
			val address = result.device.address
			report(Board(address, result.scanRecord?.deviceName ?: result.device.name ?: address, false))
		}

		override fun onScanFailed(errorCode: Int) = finish()
	}

	private val timeout = Runnable { finish() }

	/** Boards that were paired with this phone, no matter in which app. Finds them even if they are off. */
	fun paired(): List<Board> = context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
		.filter { it.name?.startsWith(NAME_PREFIX) == true }
		.map { Board(it.address, it.name, false) }

	/** Returns false if Bluetooth is off. */
	fun start(listener: Listener): Boolean {
		val scanner = scanner() ?: return false
		cancel()
		this.listener = listener
		found.clear()
		context.getSystemService(BluetoothManager::class.java).getConnectedDevices(BluetoothProfile.GATT)
			.filter { it.name?.startsWith(NAME_PREFIX) == true }
			.forEach { report(Board(it.address, it.name, true)) }
		val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(BleSerial.SERVICE)).build()
		val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
		scanner.startScan(listOf(filter), settings, callback)
		handler.postDelayed(timeout, DURATION)
		return true
	}

	fun cancel() {
		handler.removeCallbacks(timeout)
		if (listener != null) {
			scanner()?.stopScan(callback)
			listener = null
		}
	}

	private fun report(board: Board) {
		val listener = listener ?: return
		if (found.add(board.address)) {
			listener.onFound(board)
		}
	}

	private fun finish() {
		val done = listener
		cancel()
		done?.onDone()
	}

	private fun scanner() = context.getSystemService(BluetoothManager::class.java)?.adapter
		?.takeIf { it.isEnabled }?.bluetoothLeScanner

	private companion object {
		const val DURATION = 15_000L
		const val NAME_PREFIX = "MeshCore"
	}
}
