// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Packs reports into [PACKET_SIZE] bytes and encrypts them with AES-GCM.
 *
 * Layout: magic (1), sender (4), stamp (4), encrypted report (19), authentication tag (12).
 * Some packets carry the name of the rider behind the report, until the companion knows it. If the
 * rider changed the look, its code follows as a control character, which version 0.7 leaves out.
 * An [OwnMessage] is behind the report in the same way, but with another magic. Up to 0.10-beta7
 * such packets are ignored, so they take turns with normal ones, which keep the position alive there.
 * Up to version 0.4 the report had 16 bytes, without messages and battery. A companion with such a
 * version is understood and gets its answers the same way.
 * Sender and stamp form the nonce, so a sender must never use the same stamp twice.
 */
class ReportCodec(key: ByteArray, private val ownSender: Int) {

	class Received(val sender: Int, val stamp: Int, val report: Report)

	private val cipher = PacketCipher(key, nonceStart = 1)
	private var isCompanionOld = false
	private var companionKnowsName = false
	private var packets = 0
	private var lastMessage = 0
	private var messagePackets = 0

	fun encode(report: Report, stamp: Int, now: Long): ByteArray {
		val text = if (isCompanionOld) null else nextText(report)
		val extra = text ?: if (isCompanionOld) ByteArray(0) else nextName(report)
		val plain = ByteBuffer.allocate(if (isCompanionOld) OLD_PLAIN_SIZE else PLAIN_SIZE + extra.size)
		var flags = 0
		if (report.hasSeenSos) flags = flags or FLAG_SEEN_SOS
		if (report.knowsName) flags = flags or FLAG_KNOWS_NAME
		RideFields.write(plain, report, flags, now)
		if (!isCompanionOld) {
			plain.put(report.message.toByte())
			plain.put(report.seenMessage.toByte())
			plain.put((if (report.isLeaving) LEAVING else report.battery ?: NO_BATTERY).toByte())
			plain.put(extra)
		}

		return cipher.seal(PacketCipher.head(if (text == null) MAGIC else TEXT_MAGIC, ownSender, stamp), plain.array())
	}

	/** Every other packet as long as the message is on its way, beginning with the first one. */
	private fun nextText(report: Report): ByteArray? {
		if (report.message != lastMessage) {
			lastMessage = report.message
			messagePackets = 0
		}
		return report.ownMessage?.takeIf { messagePackets++ % 2 == 0 }?.bytes
	}

	/** Version 0.5 does not understand packets with a name, so there are always some without it. */
	private fun nextName(report: Report): ByteArray {
		val number = packets++
		val step = if (companionKnowsName && number >= FIRST_PACKETS) NAME_REPEAT else 2
		val isDue = number % step == 0
		return if (isDue) nameBytes(report) else ByteArray(0)
	}

	private fun nameBytes(report: Report): ByteArray {
		val look = report.look?.takeIf { it != Look() }
		val lookBytes = if (look == null) ByteArray(0) else byteArrayOf(look.code.toByte())
		return shortName(report.name ?: "", MAX_NAME_SIZE - lookBytes.size) + lookBytes
	}

	/** Returns null for foreign, damaged and own packets. */
	fun decode(packet: ByteArray, now: Long): Received? {
		val hasText = packet.size in PACKET_SIZE + 1..PACKET_SIZE + OwnMessage.MAX_BYTES && packet[0] == TEXT_MAGIC
		val isKnownSize = packet.size == OLD_PACKET_SIZE || packet.size in PACKET_SIZE..PACKET_SIZE + MAX_NAME_SIZE
		if (!hasText && (!isKnownSize || packet[0] != MAGIC)) {
			return null
		}
		val head = ByteBuffer.wrap(packet, 1, HEAD_SIZE - 1)
		val sender = head.getInt()
		val stamp = head.getInt()
		if (sender == ownSender) {
			return null
		}
		val plain = cipher.open(packet) ?: return null // other password or not meant for us
		val ride = RideFields.read(plain, now) ?: return null
		isCompanionOld = packet.size == OLD_PACKET_SIZE
		val message = if (isCompanionOld) 0 else plain.unsignedByte()
		val seenMessage = if (isCompanionOld) 0 else plain.unsignedByte()
		val battery = if (isCompanionOld) NO_BATTERY else plain.unsignedByte()
		val extra = ByteArray(plain.remaining()).also { plain.get(it) }
		val nameBytes = if (hasText) ByteArray(0) else extra
		val report = Report(
			ride.position, ride.arrival,
			sos = ride.sos,
			hasSeenSos = ride.flags and FLAG_SEEN_SOS != 0,
			message = message,
			seenMessage = seenMessage,
			battery = battery.takeIf { it <= 100 },
			sosNumber = ride.sosNumber,
			name = nameBytes.decodeToString()
				.filterNot { it.isISOControl() }.trim().ifEmpty { null },
			knowsName = ride.flags and FLAG_KNOWS_NAME != 0,
			isLeaving = battery == LEAVING,
			look = if (nameBytes.isEmpty()) null else Look.of(nameBytes.last().toInt()) ?: Look(),
			ownMessage = if (hasText) OwnMessage.of(extra.decodeToString()) else null
		)
		companionKnowsName = report.knowsName
		return Received(sender, stamp, report)
	}

	companion object {
		private const val MAGIC: Byte = 0x4D
		private const val TEXT_MAGIC: Byte = 0x4E
		private const val HEAD_SIZE = PacketCipher.HEAD_SIZE
		private const val PLAIN_SIZE = 19
		private const val OLD_PLAIN_SIZE = RideFields.SIZE
		private const val TAG_SIZE = PacketCipher.TAG_SIZE
		const val PACKET_SIZE = HEAD_SIZE + PLAIN_SIZE + TAG_SIZE
		const val OLD_PACKET_SIZE = HEAD_SIZE + OLD_PLAIN_SIZE + TAG_SIZE
		private const val NO_BATTERY = 255
		private const val LEAVING = 254 // instead of the battery, older versions take it for an unknown one
		private const val MAX_NAME_SIZE = 16
		private const val FIRST_PACKETS = 6
		private const val NAME_REPEAT = 20 // in case the rider changed the name

		private const val FLAG_SEEN_SOS = RideFields.OWN_FLAG_1
		private const val FLAG_KNOWS_NAME = RideFields.OWN_FLAG_2

		private const val KEY_ROUNDS = 210_000
		// first name of this app, another value would lock out riders with an older version
		private val KEY_SALT = "de.mitfahrer.osmand/1".toByteArray()

		/** As much of the [name] as fits into [size] bytes. */
		fun shortName(name: String, size: Int): ByteArray {
			var short = name.trim()
			while (short.toByteArray().size > size) {
				short = short.dropLast(if (short.last().isLowSurrogate()) 2 else 1) // an emoji has two
			}
			return short.toByteArray()
		}

		/** Slow on purpose, so guessing the shared password from recorded packets is expensive. */
		fun keyFromPassword(password: String): ByteArray {
			val spec = PBEKeySpec(password.toCharArray(), KEY_SALT, KEY_ROUNDS, 256)
			return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
		}

		/** Four digits both riders can compare to see that they typed the same password and own [server]. */
		fun checkNumber(key: ByteArray, server: MqttServer? = null): String {
			val hash = MessageDigest.getInstance("SHA-256").digest(key + (server?.address ?: "").toByteArray())
			return String.format(Locale.ROOT, "%04d", (ByteBuffer.wrap(hash).getInt() and 0x7FFFFFFF) % 10_000)
		}
	}
}
