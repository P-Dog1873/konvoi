// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.nio.ByteBuffer

/**
 * Packs the reports of a group. Everybody hears the same packet, so it tells every other rider
 * separately what has arrived from them.
 *
 * Layout: kind with the number of the sender (1), room (4), stamp (4), encrypted: [RideFields] (16),
 * message (1), battery (1), calls for help seen from the others (4 bits each), messages seen from the
 * others (1 byte each), an [OwnMessage] with its size in front (1) only while there is one, then the
 * authentication tag (12). What comes behind that is ignored, so a later version may add news it
 * passes on from others. Up to 0.10-beta7 the text is ignored as well.
 * Name and look are known from the [Room]. A rider must never use a stamp twice in the same room.
 */
class GroupCodec(key: ByteArray, private val roomId: Int, private val ownNumber: Int) {

	/**
	 * @property number place of the sender in the room
	 * @property seen what the sender has got from this phone
	 */
	class Received(val number: Int, val stamp: Int, val report: Report, val seen: Seen)

	private val cipher = PacketCipher(key)

	fun encode(report: Report, stamp: Int, now: Long): ByteArray {
		val text = report.ownMessage?.bytes
		val plain = ByteBuffer.allocate(PLAIN_SIZE + if (text == null) 0 else 1 + text.size)
		RideFields.write(plain, report, if (report.isLeaving) FLAG_LEAVING else 0, now)
		plain.put(report.message.toByte())
		plain.put((report.battery ?: NO_BATTERY).toByte())
		val others = (0 until Room.MAX_SIZE).filter { it != ownNumber }.map { report.seen[it] ?: Seen() }
		others.chunked(2) { (first, second) -> plain.put((mark(first) shl 4 or mark(second)).toByte()) }
		others.forEach { plain.put(it.message.toByte()) }
		text?.let { plain.put(it.size.toByte()).put(it) }
		return cipher.seal(PacketCipher.head((KIND + ownNumber).toByte(), roomId, stamp), plain.array())
	}

	/** Returns null for own packets, damaged ones and those of another room. */
	fun decode(packet: ByteArray, now: Long): Received? {
		if (packet.size < PACKET_SIZE) {
			return null
		}
		val head = ByteBuffer.wrap(packet)
		val number = head.get() - KIND
		if (number !in 0 until Room.MAX_SIZE || number == ownNumber || head.getInt() != roomId) {
			return null
		}
		val stamp = head.getInt()
		val plain = cipher.open(packet) ?: return null
		val ride = RideFields.read(plain, now) ?: return null
		val message = plain.unsignedByte()
		val battery = plain.unsignedByte()
		val marks = ByteArray(OTHERS / 2).also { plain.get(it) }
		val messages = ByteArray(OTHERS).also { plain.get(it) }
		val place = if (ownNumber < number) ownNumber else ownNumber - 1 // the sender left out themselves
		val mark = marks[place / 2].toInt() shr (if (place % 2 == 0) 4 else 0) and 15
		val seen = Seen(
			messages[place].toInt() and 0xFF,
			if (mark >= CALL) mark - CALL else null,
			mark == LEFT
		)
		val report = Report(
			ride.position, ride.arrival,
			sos = ride.sos,
			hasSeenSos = seen.call != null,
			message = message,
			seenMessage = seen.message,
			battery = battery.takeIf { it <= 100 },
			sosNumber = ride.sosNumber,
			isLeaving = ride.flags and FLAG_LEAVING != 0,
			seenSosNumber = seen.call,
			hasSeenFarewell = seen.hasLeft,
			ownMessage = readText(plain)
		)
		return Received(number, stamp, report, seen)
	}

	private fun readText(plain: ByteBuffer): OwnMessage? {
		val size = if (plain.hasRemaining()) plain.unsignedByte() else 0
		if (size > plain.remaining()) {
			return null
		}
		return OwnMessage.of(ByteArray(size).also { plain.get(it) }.decodeToString())
	}

	/** Stamp of a packet that somebody with the same password sent into another room, otherwise null. */
	fun stampFromOtherRoom(packet: ByteArray): Int? {
		if (packet.size < PACKET_SIZE) {
			return null
		}
		val head = ByteBuffer.wrap(packet)
		if (head.get() - KIND !in 0 until Room.MAX_SIZE || head.getInt() == roomId || cipher.open(packet) == null) {
			return null
		}
		return head.getInt()
	}

	private fun mark(seen: Seen): Int = when {
		seen.call != null -> CALL + seen.call
		seen.hasLeft -> LEFT
		else -> 0
	}

	companion object {
		private const val KIND = 0x50 // plus the number of the sender
		private const val OTHERS = Room.MAX_SIZE - 1
		private const val PLAIN_SIZE = RideFields.SIZE + 2 + OTHERS / 2 + OTHERS
		const val PACKET_SIZE = PacketCipher.HEAD_SIZE + PLAIN_SIZE + PacketCipher.TAG_SIZE
		private const val FLAG_LEAVING = RideFields.OWN_FLAG_1
		private const val NO_BATTERY = 255
		private const val LEFT = 1
		private const val CALL = 8 // plus its number
	}
}
