// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.nio.BufferUnderflowException
import java.nio.ByteBuffer

/**
 * Packs the news of phones that gather in a room.
 *
 * Layout: kind (1), sender (4), stamp (4), encrypted news, authentication tag (12). The longest one
 * has [MAX_PACKET_SIZE] bytes, which fits into a packet of MeshCore.
 */
class RoomCodec(key: ByteArray, private val ownSender: Int) {

	class Received(val sender: Int, val stamp: Int, val news: RoomNews)

	private val cipher = PacketCipher(key)

	fun encode(news: RoomNews, stamp: Int): ByteArray = when (news) {
		is Room -> cipher.seal(PacketCipher.head(ROOM, ownSender, stamp), pack(news))
		is RoomRequest -> cipher.seal(PacketCipher.head(REQUEST, ownSender, stamp), pack(news))
	}

	/** Returns null for own, foreign and damaged packets. */
	fun decode(packet: ByteArray): Received? {
		if (packet.size < PacketCipher.HEAD_SIZE || packet[0] != ROOM && packet[0] != REQUEST) {
			return null
		}
		val head = ByteBuffer.wrap(packet, 1, PacketCipher.HEAD_SIZE - 1)
		val sender = head.getInt()
		val stamp = head.getInt()
		if (sender == ownSender) {
			return null
		}
		val plain = cipher.open(packet) ?: return null
		val bytes = ByteArray(plain.remaining()).also { plain.get(it) }
		val news = if (packet[0] == ROOM) unpackRoom(bytes)?.takeIf { it.numberOf(sender) == 0 } else unpackRequest(bytes)
		return news?.let { Received(sender, stamp, it) }
	}

	companion object {
		private const val ROOM: Byte = 0x58
		private const val REQUEST: Byte = 0x59
		private const val VERSION: Byte = 1
		private const val FLAG_CLOSED = 1
		private const val FLAG_RELAYS = 2
		private const val LINK_SHIFT = 4
		private const val FLAG_STORED = 128
		private const val LOOK_BITS = 63
		private const val MAX_NAME_SIZE = 16
		private const val ROOM_HEAD = 8
		private const val MEMBER_SIZE = 6 + MAX_NAME_SIZE
		const val MAX_PACKET_SIZE = PacketCipher.HEAD_SIZE + ROOM_HEAD + Room.MAX_SIZE * MEMBER_SIZE + PacketCipher.TAG_SIZE

		/** Also the way a room is stored on this phone. */
		fun pack(room: Room): ByteArray {
			val plain = ByteBuffer.allocate(ROOM_HEAD + room.members.size * MEMBER_SIZE)
			var flags = room.link.ordinal shl LINK_SHIFT
			if (room.isClosed) flags = flags or FLAG_CLOSED
			if (room.relays) flags = flags or FLAG_RELAYS
			plain.put(VERSION).putInt(room.id).put(flags.toByte()).put(room.beat.seconds.toByte()).put(room.members.size.toByte())
			for (member in room.members) {
				plain.putInt(member.sender)
				plain.put((member.look.code or if (member.hasStored) FLAG_STORED else 0).toByte())
				plain.putName(member.name)
			}
			return plain.array().copyOf(plain.position())
		}

		/** Returns null if the bytes make no sense or come from a version that does it differently. */
		fun unpackRoom(bytes: ByteArray): Room? = unpack(bytes) { plain ->
			val id = plain.getInt()
			val flags = plain.unsignedByte()
			val beat = RadioBeat.of(plain.unsignedByte())
			val size = plain.unsignedByte()
			val link = LinkType.entries.getOrNull(flags shr LINK_SHIFT)
			if (size !in 1..Room.MAX_SIZE || link == null || beat == null) {
				return@unpack null
			}
			val members = List(size) {
				val sender = plain.getInt()
				val marks = plain.unsignedByte()
				Room.Member(sender, plain.getName(), Look.of(marks and LOOK_BITS) ?: Look(), marks and FLAG_STORED != 0)
			}
			Room(id, members, flags and FLAG_CLOSED != 0, link, beat, flags and FLAG_RELAYS != 0)
				.takeIf { members.distinctBy { it.sender }.size == size }
		}

		private fun pack(request: RoomRequest): ByteArray {
			val plain = ByteBuffer.allocate(6 + 1 + 1 + MAX_NAME_SIZE)
			plain.put(VERSION).putInt(request.storedRoom).put(if (request.isLeaving) 1 else 0)
			plain.put(request.look.code.toByte())
			plain.putName(request.name)
			return plain.array().copyOf(plain.position())
		}

		private fun unpackRequest(bytes: ByteArray): RoomRequest? = unpack(bytes) { plain ->
			val storedRoom = plain.getInt()
			val isLeaving = plain.unsignedByte() != 0
			val look = Look.of(plain.unsignedByte()) ?: Look()
			RoomRequest(plain.getName(), look, storedRoom, isLeaving)
		}

		private fun <T> unpack(bytes: ByteArray, read: (ByteBuffer) -> T?): T? {
			val plain = ByteBuffer.wrap(bytes)
			return try {
				if (plain.get() == VERSION) read(plain) else null
			} catch (e: BufferUnderflowException) {
				null
			}
		}

		private fun ByteBuffer.putName(name: String) {
			val bytes = ReportCodec.shortName(name, MAX_NAME_SIZE)
			put(bytes.size.toByte()).put(bytes)
		}

		private fun ByteBuffer.getName(): String {
			val size = unsignedByte()
			if (size > remaining()) {
				throw BufferUnderflowException()
			}
			return ByteArray(size).also { get(it) }.decodeToString().filterNot { it.isISOControl() }.trim()
		}
	}
}
