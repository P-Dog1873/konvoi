// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The part of the MeshCore companion protocol needed here, checked against the sources of
 * companion 1.19.0. Text messages waiting in the board are left alone on purpose, so the
 * MeshCore app still finds them later.
 */
sealed interface MeshCoreFrame {

	/** Answer to [appStart]. */
	data class SelfInfo(val name: String, val radio: LoraSettings) : MeshCoreFrame

	/**
	 * Answer to [deviceQuery].
	 *
	 * @property isRepeating whether the board passes on packets of others, false if its firmware is too old to tell
	 */
	data class DeviceInfo(val isRepeating: Boolean) : MeshCoreFrame

	/** Raw packet from another board, with its signal quality. */
	class RawData(val snr: Float, val rssi: Int, val payload: ByteArray) : MeshCoreFrame

	data object Ok : MeshCoreFrame

	data class Error(val code: Int) : MeshCoreFrame

	data class Other(val code: Int) : MeshCoreFrame

	companion object {
		private const val COMMAND_APP_START: Byte = 1
		private const val COMMAND_SET_RADIO: Byte = 11
		private const val COMMAND_DEVICE_QUERY: Byte = 22
		private const val COMMAND_SEND_RAW_DATA: Byte = 25
		private const val DIRECT_NEIGHBOURS_ONLY: Byte = 0 // empty path, nobody repeats the packet

		private const val ANSWER_OK = 0
		private const val ANSWER_ERROR = 1
		private const val ANSWER_SELF_INFO = 5
		private const val ANSWER_DEVICE_INFO = 13
		private const val PUSH_RAW_DATA = 0x84

		private const val SELF_INFO_RADIO = 48
		private const val SELF_INFO_NAME = 58
		private const val DEVICE_INFO_REPEAT = 80
		private const val PROTOCOL_VERSION: Byte = 9 // the first one that knows about repeating
		private const val RAW_DATA_HEAD = 4

		/** Bytes MeshCore puts in front of a raw payload on air. */
		const val AIR_OVERHEAD = 2

		fun appStart(appName: String): ByteArray =
			byteArrayOf(COMMAND_APP_START, 0, 0, 0, 0, 0, 0, 0) + appName.toByteArray()

		fun deviceQuery(): ByteArray = byteArrayOf(COMMAND_DEVICE_QUERY, PROTOCOL_VERSION)

		fun sendRawData(payload: ByteArray): ByteArray =
			byteArrayOf(COMMAND_SEND_RAW_DATA, DIRECT_NEIGHBOURS_ONLY) + payload

		/**
		 * The board keeps these settings even without power. It stops repeating unless [isRepeating]
		 * is set, which it refuses on most frequencies.
		 */
		fun setRadio(radio: LoraSettings, isRepeating: Boolean = false): ByteArray {
			val command = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
				.put(COMMAND_SET_RADIO).putInt(radio.frequencyKhz).putInt(radio.bandwidthHz)
				.put(radio.spreadingFactor.toByte()).put(radio.codingRate.toByte()).array()
			return if (isRepeating) command + 1 else command
		}

		fun parse(frame: ByteArray): MeshCoreFrame? {
			if (frame.isEmpty()) {
				return null
			}
			return when (val code = frame[0].toInt() and 0xFF) {
				ANSWER_OK -> Ok
				ANSWER_ERROR -> Error(if (frame.size > 1) frame[1].toInt() else 0)
				ANSWER_SELF_INFO -> parseSelfInfo(frame)
				ANSWER_DEVICE_INFO -> DeviceInfo(frame.size > DEVICE_INFO_REPEAT && frame[DEVICE_INFO_REPEAT].toInt() != 0)
				PUSH_RAW_DATA -> parseRawData(frame)
				else -> Other(code)
			}
		}

		private fun parseSelfInfo(frame: ByteArray): SelfInfo? {
			if (frame.size < SELF_INFO_NAME) {
				return null
			}
			val buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
			val radio = LoraSettings(
				frequencyKhz = buffer.getInt(SELF_INFO_RADIO),
				bandwidthHz = buffer.getInt(SELF_INFO_RADIO + 4),
				spreadingFactor = frame[SELF_INFO_RADIO + 8].toInt(),
				codingRate = frame[SELF_INFO_RADIO + 9].toInt()
			)
			if (radio.bandwidthHz <= 0 || radio.spreadingFactor !in 5..12 || radio.codingRate !in 5..8) {
				return null
			}
			return SelfInfo(String(frame, SELF_INFO_NAME, frame.size - SELF_INFO_NAME).trimEnd('\u0000'), radio)
		}

		private fun parseRawData(frame: ByteArray): RawData? {
			if (frame.size <= RAW_DATA_HEAD) {
				return null
			}
			return RawData(frame[1] / 4f, frame[2].toInt(), frame.copyOfRange(RAW_DATA_HEAD, frame.size))
		}
	}
}
