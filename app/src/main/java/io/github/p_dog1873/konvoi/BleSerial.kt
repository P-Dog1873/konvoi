// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import java.util.UUID

/**
 * Bluetooth connection to the serial service of a MeshCore board. One notification or one write
 * is one frame. An instance is used for a single connection only.
 */
@SuppressLint("MissingPermission") // checked before the service starts
class BleSerial(
	private val context: Context,
	private val device: BluetoothDevice,
	private val handler: Handler,
	private val listener: Listener
) {

	interface Listener {

		/** Android now asks for the PIN of the board. */
		fun onPairing()

		fun onOpen()

		fun onFrame(frame: ByteArray)

		/** Connection failed or got lost. Not called after [close]. */
		fun onClosed(reason: String)
	}

	private var isActive = false
	private var gatt: BluetoothGatt? = null
	private var input: BluetoothGattCharacteristic? = null
	private val outbox = ArrayDeque<ByteArray>()
	private var isWriting = false

	private val timeout = Runnable { fail(R.string.ble_no_answer) }

	fun open() {
		isActive = true
		handler.postDelayed(timeout, CONNECT_TIMEOUT)
		gatt = device.connectGatt(
			context, false, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler
		)
	}

	fun write(frame: ByteArray) {
		outbox.add(frame)
		writeNext()
	}

	fun close() {
		isActive = false
		handler.removeCallbacks(timeout)
		handler.removeCallbacks(waitForBond)
		gatt?.disconnect()
		gatt?.close()
		gatt = null
	}

	private fun fail(reason: Int, vararg values: Any) {
		if (isActive) { // there may be no gatt if Bluetooth was just switched off
			close()
			listener.onClosed(context.getString(reason, *values))
		}
	}

	private val callback = object : BluetoothGattCallback() {

		override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
			if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
				if (!gatt.requestMtu(MTU)) {
					fail(R.string.ble_failed)
				}
			} else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
				fail(if (status == BluetoothGatt.GATT_SUCCESS) R.string.ble_disconnected else R.string.ble_unreachable, status)
			}
		}

		override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
			if (!gatt.discoverServices()) {
				fail(R.string.ble_failed)
			}
		}

		override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
			input = gatt.getService(SERVICE)?.getCharacteristic(INPUT)
			if (input == null) {
				fail(R.string.ble_wrong_device)
			} else if (device.bondState == BluetoothDevice.BOND_BONDED) {
				subscribe()
			} else {
				pair()
			}
		}

		override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
			if (status == BluetoothGatt.GATT_SUCCESS) {
				handler.removeCallbacks(timeout)
				listener.onOpen()
			} else {
				fail(R.string.ble_login_refused, status)
			}
		}

		override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
			isWriting = false
			if (status == BluetoothGatt.GATT_SUCCESS) {
				writeNext()
			} else {
				fail(R.string.ble_send_refused, status)
			}
		}

		override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
			listener.onFrame(value)
		}

		@Deprecated("Used before Android 13")
		override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
			if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
				@Suppress("DEPRECATION")
				characteristic.value?.let { listener.onFrame(it) }
			}
		}
	}

	private var sawBonding = false

	private val waitForBond = object : Runnable {
		override fun run() {
			when (device.bondState) {
				BluetoothDevice.BOND_BONDED -> subscribe()
				BluetoothDevice.BOND_NONE -> if (sawBonding) fail(R.string.ble_pairing_cancelled) else handler.postDelayed(this, BOND_CHECK)
				else -> {
					sawBonding = true
					handler.postDelayed(this, BOND_CHECK)
				}
			}
		}
	}

	private fun pair() {
		listener.onPairing()
		handler.removeCallbacks(timeout)
		handler.postDelayed(timeout, PAIRING_TIMEOUT)
		if (device.bondState == BluetoothDevice.BOND_NONE) {
			device.createBond()
		}
		handler.postDelayed(waitForBond, BOND_CHECK)
	}

	private fun subscribe() {
		val gatt = gatt ?: return
		val output = gatt.getService(SERVICE)?.getCharacteristic(OUTPUT)
		val descriptor = output?.getDescriptor(NOTIFICATION_SWITCH)
		if (descriptor == null || !gatt.setCharacteristicNotification(output, true)) {
			fail(R.string.ble_wrong_device)
			return
		}
		val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
		val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			gatt.writeDescriptor(descriptor, enable) == BluetoothStatusCodes.SUCCESS
		} else {
			@Suppress("DEPRECATION")
			descriptor.setValue(enable) && gatt.writeDescriptor(descriptor)
		}
		if (!started) {
			fail(R.string.ble_login_failed)
		}
	}

	private fun writeNext() {
		val gatt = gatt ?: return
		val input = input ?: return
		if (isWriting) {
			return
		}
		val frame = outbox.removeFirstOrNull() ?: return
		val type = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
		isWriting = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			gatt.writeCharacteristic(input, frame, type) == BluetoothStatusCodes.SUCCESS
		} else {
			@Suppress("DEPRECATION")
			run {
				input.writeType = type
				input.value = frame
				gatt.writeCharacteristic(input)
			}
		}
		if (!isWriting) {
			fail(R.string.ble_send_failed)
		}
	}

	companion object {
		val SERVICE: UUID = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
		private val INPUT = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
		private val OUTPUT = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")
		private val NOTIFICATION_SWITCH = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

		private const val MTU = 185
		private const val CONNECT_TIMEOUT = 35_000L
		private const val PAIRING_TIMEOUT = 90_000L
		private const val BOND_CHECK = 500L
	}
}
