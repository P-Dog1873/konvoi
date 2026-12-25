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

	private var gatt: BluetoothGatt? = null
	private var input: BluetoothGattCharacteristic? = null
	private val outbox = ArrayDeque<ByteArray>()
	private var isWriting = false

	private val timeout = Runnable { fail("keine Antwort") }

	fun open() {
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
		handler.removeCallbacks(timeout)
		handler.removeCallbacks(waitForBond)
		gatt?.disconnect()
		gatt?.close()
		gatt = null
	}

	private fun fail(reason: String) {
		if (gatt != null) {
			close()
			listener.onClosed(reason)
		}
	}

	private val callback = object : BluetoothGattCallback() {

		override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
			if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
				if (!gatt.requestMtu(MTU)) {
					fail("Verbindungsfehler")
				}
			} else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
				fail(if (status == BluetoothGatt.GATT_SUCCESS) "getrennt" else "nicht erreichbar ($status)")
			}
		}

		override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
			if (!gatt.discoverServices()) {
				fail("Verbindungsfehler")
			}
		}

		override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
			input = gatt.getService(SERVICE)?.getCharacteristic(INPUT)
			if (input == null) {
				fail("kein MeshCore-Gerät")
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
				fail("Anmeldung abgelehnt ($status)")
			}
		}

		override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
			isWriting = false
			if (status == BluetoothGatt.GATT_SUCCESS) {
				writeNext()
			} else {
				fail("Senden abgelehnt ($status)")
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
				BluetoothDevice.BOND_NONE -> if (sawBonding) fail("Kopplung abgebrochen") else handler.postDelayed(this, BOND_CHECK)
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
			fail("kein MeshCore-Gerät")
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
			fail("Anmeldung fehlgeschlagen")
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
			fail("Senden fehlgeschlagen")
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
