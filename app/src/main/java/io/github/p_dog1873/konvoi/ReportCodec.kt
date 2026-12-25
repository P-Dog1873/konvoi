// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.roundToInt

/**
 * Packs reports into [PACKET_SIZE] bytes and encrypts them with AES-GCM.
 *
 * Layout: magic (1), sender (4), stamp (4), encrypted report (19), authentication tag (12).
 * Some packets carry the name of the rider behind the report, until the companion knows it. If the
 * rider changed the look, its code follows as a control character, which version 0.7 leaves out.
 * Up to version 0.4 the report had 16 bytes, without messages and battery. A companion with such a
 * version is understood and gets its answers the same way.
 * Sender and stamp form the nonce, so a sender must never use the same stamp twice.
 */
class ReportCodec(key: ByteArray, private val ownSender: Int) {

	class Received(val sender: Int, val stamp: Int, val report: Report)

	private val secret = SecretKeySpec(key, "AES")
	private var isCompanionOld = false
	private var companionKnowsName = false
	private var packets = 0

	fun encode(report: Report, stamp: Int, now: Long): ByteArray {
		val position = report.position
		val name = if (isCompanionOld) ByteArray(0) else nextName(report)
		val plain = ByteBuffer.allocate(if (isCompanionOld) OLD_PLAIN_SIZE else PLAIN_SIZE + name.size)
		plain.putInt((position.latitude * DEGREE_FACTOR).roundToInt())
		plain.putInt((position.longitude * DEGREE_FACTOR).roundToInt())
		plain.put((position.speed * KMH_PER_MS).roundToInt().coerceIn(0, 255).toByte())
		plain.put(((position.bearing ?: 0f) / 360f * 256f).roundToInt().toByte())
		val age = ((now - position.time) / 1000).coerceAtLeast(0)
		val isOld = age > MAX_AGE
		plain.put((if (isOld) (age / 60).coerceAtMost(MAX_AGE) else age).toByte())
		var flags = 0
		if (position.bearing != null) flags = flags or FLAG_BEARING
		if (report.sos) flags = flags or FLAG_SOS or (report.sosNumber shl SOS_NUMBER_SHIFT)
		if (report.hasSeenSos) flags = flags or FLAG_SEEN_SOS
		if (isOld) flags = flags or FLAG_AGE_IN_MINUTES
		if (report.knowsName) flags = flags or FLAG_KNOWS_NAME
		plain.put(flags.toByte())
		val arrival = report.arrival
		plain.putShort(
			if (arrival == null) NO_ARRIVAL
			else (arrival.secondsLeft / ARRIVAL_STEP).coerceIn(0, 0xFFFE).toShort()
		)
		plain.put((arrival?.destination?.latitudeCell ?: 0).toByte())
		plain.put((arrival?.destination?.longitudeCell ?: 0).toByte())
		if (!isCompanionOld) {
			plain.put(report.message.toByte())
			plain.put(report.seenMessage.toByte())
			plain.put((if (report.isLeaving) LEAVING else report.battery ?: NO_BATTERY).toByte())
			plain.put(name)
		}

		val head = ByteBuffer.allocate(HEAD_SIZE).put(MAGIC).putInt(ownSender).putInt(stamp).array()
		return head + cipher(Cipher.ENCRYPT_MODE, head).doFinal(plain.array())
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
		var short = (report.name ?: "").trim()
		while (short.toByteArray().size + lookBytes.size > MAX_NAME_SIZE) {
			short = short.dropLast(if (short.last().isLowSurrogate()) 2 else 1) // an emoji has two
		}
		return short.toByteArray() + lookBytes
	}

	/** Returns null for foreign, damaged and own packets. */
	fun decode(packet: ByteArray, now: Long): Received? {
		val isKnownSize = packet.size == OLD_PACKET_SIZE || packet.size in PACKET_SIZE..PACKET_SIZE + MAX_NAME_SIZE
		if (!isKnownSize || packet[0] != MAGIC) {
			return null
		}
		val head = packet.copyOf(HEAD_SIZE)
		val headBuffer = ByteBuffer.wrap(head, 1, HEAD_SIZE - 1)
		val sender = headBuffer.getInt()
		val stamp = headBuffer.getInt()
		if (sender == ownSender) {
			return null
		}
		val plain = try {
			ByteBuffer.wrap(cipher(Cipher.DECRYPT_MODE, head).doFinal(packet, HEAD_SIZE, packet.size - HEAD_SIZE))
		} catch (e: GeneralSecurityException) {
			return null // other password or not meant for us
		}
		val latitude = plain.getInt() / DEGREE_FACTOR
		val longitude = plain.getInt() / DEGREE_FACTOR
		val speed = plain.unsignedByte() / KMH_PER_MS
		val bearing = plain.unsignedByte() * 360f / 256f
		val age = plain.unsignedByte()
		val flags = plain.unsignedByte()
		val secondsLeft = plain.getShort()
		val destination = DestinationMark(plain.unsignedByte(), plain.unsignedByte())
		if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
			return null
		}
		val position = Position(
			latitude, longitude, speed,
			bearing.takeIf { flags and FLAG_BEARING != 0 },
			now - age * if (flags and FLAG_AGE_IN_MINUTES != 0) 60_000L else 1000L
		)
		val arrival = if (secondsLeft == NO_ARRIVAL) null
		else Arrival((secondsLeft.toInt() and 0xFFFF) * ARRIVAL_STEP, destination)
		isCompanionOld = packet.size == OLD_PACKET_SIZE
		val message = if (isCompanionOld) 0 else plain.unsignedByte()
		val seenMessage = if (isCompanionOld) 0 else plain.unsignedByte()
		val battery = if (isCompanionOld) NO_BATTERY else plain.unsignedByte()
		val nameBytes = ByteArray(plain.remaining()).also { plain.get(it) }
		val report = Report(
			position, arrival,
			sos = flags and FLAG_SOS != 0,
			hasSeenSos = flags and FLAG_SEEN_SOS != 0,
			message = message,
			seenMessage = seenMessage,
			battery = battery.takeIf { it <= 100 },
			sosNumber = flags shr SOS_NUMBER_SHIFT and (Sos.NUMBERS - 1),
			name = nameBytes.decodeToString()
				.filterNot { it.isISOControl() }.trim().ifEmpty { null },
			knowsName = flags and FLAG_KNOWS_NAME != 0,
			isLeaving = battery == LEAVING,
			look = if (nameBytes.isEmpty()) null else Look.of(nameBytes.last().toInt()) ?: Look()
		)
		companionKnowsName = report.knowsName
		return Received(sender, stamp, report)
	}

	private fun cipher(mode: Int, head: ByteArray): Cipher {
		val nonce = head.copyOfRange(1, HEAD_SIZE).copyOf(NONCE_SIZE)
		return Cipher.getInstance("AES/GCM/NoPadding").apply {
			init(mode, secret, GCMParameterSpec(TAG_SIZE * 8, nonce))
			updateAAD(head)
		}
	}

	private fun ByteBuffer.unsignedByte(): Int = get().toInt() and 0xFF

	companion object {
		private const val MAX_AGE = 255L
		private const val MAGIC: Byte = 0x4D
		private const val HEAD_SIZE = 9
		private const val PLAIN_SIZE = 19
		private const val OLD_PLAIN_SIZE = 16
		private const val TAG_SIZE = 12
		private const val NONCE_SIZE = 12
		const val PACKET_SIZE = HEAD_SIZE + PLAIN_SIZE + TAG_SIZE
		const val OLD_PACKET_SIZE = HEAD_SIZE + OLD_PLAIN_SIZE + TAG_SIZE
		private const val NO_BATTERY = 255
		private const val LEAVING = 254 // instead of the battery, older versions take it for an unknown one
		private const val MAX_NAME_SIZE = 16
		private const val FIRST_PACKETS = 6
		private const val NAME_REPEAT = 20 // in case the rider changed the name

		private const val DEGREE_FACTOR = 1e7
		private const val KMH_PER_MS = 3.6f
		private const val FLAG_BEARING = 1
		private const val FLAG_SOS = 2
		private const val FLAG_SEEN_SOS = 4
		private const val FLAG_KNOWS_NAME = 128
		private const val SOS_NUMBER_SHIFT = 4 // 3 bits, always 0 up to version 0.5
		private const val FLAG_AGE_IN_MINUTES = 8 // without GPS a call for help goes out with the last known place
		private const val ARRIVAL_STEP = 10
		private const val NO_ARRIVAL: Short = -1

		private const val KEY_ROUNDS = 210_000
		// first name of this app, another value would lock out riders with an older version
		private val KEY_SALT = "de.mitfahrer.osmand/1".toByteArray()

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
