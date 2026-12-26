// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupCodecTest {

	private val now = 1_798_000_000_000L
	private val key = Room.keyOf(ByteArray(32) { it.toByte() })
	private val position = Position(48.1371543, -11.5754321, 23.6f, 271f, now - 4_000)
	private val riders = List(Room.MAX_SIZE) { GroupCodec(key, 7, it) }

	@Test
	fun `everybody reads their own confirmation`() {
		for (sender in riders.indices) {
			val seen = riders.indices.filter { it != sender }.associateWith {
				when (it) {
					0 -> Seen(0x5F, 7)
					1 -> Seen(0xF1, 0)
					2 -> Seen(hasLeft = true)
					3 -> Seen()
					else -> Seen(0x21, hasLeft = true)
				}
			}
			val packet = riders[sender].encode(Report(position, seen = seen), 3, now)
			assertEquals(GroupCodec.PACKET_SIZE, packet.size)
			assertNull(riders[sender].decode(packet, now))
			for ((number, expected) in seen) {
				val received = riders[number].decode(packet, now)!!
				assertEquals(sender, received.number)
				assertEquals(3, received.stamp)
				assertEquals(expected, received.seen)
				assertEquals(expected.message, received.report.seenMessage)
				assertEquals(expected.call != null, received.report.hasSeenSos)
			}
		}
	}

	@Test
	fun `report survives the way`() {
		val arrival = Arrival(1_230, DestinationMark.of(52.3, 13.57))
		fun send(report: Report) = riders[4].decode(riders[1].encode(report, 1, now), now)!!.report
		val full = Report(position, arrival, sos = true, message = 0x35, battery = 63, sosNumber = 6, isLeaving = true)
		val received = send(full)
		assertEquals(position.latitude, received.position.latitude, 1e-7)
		assertEquals(271f, received.position.bearing!!, 0.8f)
		assertEquals(now - 4_000, received.position.time)
		assertEquals(full.copy(position = received.position), received)
		val empty = Report(position.copy(bearing = null))
		assertEquals(empty.copy(position = send(empty).position), send(empty))
	}

	@Test
	fun `only the same room counts`() {
		val packet = riders[0].encode(Report(position), 1, now)
		assertNull(GroupCodec(key, 8, 1).decode(packet, now))
		assertEquals(1, GroupCodec(key, 8, 1).stampFromOtherRoom(packet))
		assertNull(riders[1].stampFromOtherRoom(packet))
		assertNull(GroupCodec(ByteArray(32), 8, 1).stampFromOtherRoom(packet))
		assertNull(GroupCodec(ByteArray(32), 7, 1).decode(packet, now))
		assertNull(riders[1].decode(packet.clone().also { it[0] = 0x52 }, now)) // pretends to be somebody else
		assertNull(riders[1].decode(packet.copyOf(20), now))
		assertNull(riders[1].decode(ReportCodec(key, 5).encode(Report(position), 1, now), now))
	}

	@Test
	fun `news a later version adds are left alone`() {
		val packet = riders[0].encode(Report(position, battery = 50), 1, now)
		val cipher = PacketCipher(key)
		val plain = cipher.open(packet)!!
		val longer = cipher.seal(packet.copyOf(PacketCipher.HEAD_SIZE), ByteArray(plain.remaining() + 32).also { plain.get(it, 0, plain.remaining()) })
		assertEquals(50, riders[1].decode(longer, now)!!.report.battery)
	}
}
