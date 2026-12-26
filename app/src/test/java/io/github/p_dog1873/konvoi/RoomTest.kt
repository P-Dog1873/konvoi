// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class RoomTest {

	private val key = Room.keyOf(ByteArray(32) { it.toByte() })
	private val names = listOf("Florian", "Max", "Tom", "Jörg", "Eva", "Ole")
	private val random = Random(1)
	private var now = 1_798_000_000_000L
	private var loss = 0.0

	private inner class Phone(number: Int) {
		val me = Room.Member(100 + number, names[number], Look.of(number + 1)!!)
		var stamp = 0
		var stored: Room? = null
		var storedNumber = -1
		var clockError = 0L
		lateinit var talk: RoomTalk

		fun open(room: Room = Room(random.nextInt(), listOf(me))) {
			talk = RoomTalk.open(key, me, room, ::nextStamp, ::store)
		}

		fun join() {
			talk = RoomTalk.join(key, me, ::nextStamp, ::store)
		}

		private fun nextStamp(now: Long): Int = maxOf(stamp + 1, (now / 1000).toInt()).also { stamp = it }

		private fun store(room: Room, number: Int) {
			stored = room
			storedNumber = number
		}
	}

	private val phones = List(6) { Phone(it) }

	/** Everybody hears everybody, apart from the packets that get lost. */
	private fun run(talking: List<Phone>, seconds: Int) = repeat(seconds / 2) {
		now += RoomTalk.PAUSE
		for (phone in talking) {
			val packet = phone.talk.nextPacket(now + phone.clockError, now)
			talking.filter { it != phone && random.nextDouble() >= loss }
				.forEach { it.talk.onPacket(packet, now + it.clockError, now) }
		}
	}

	private fun states(talking: List<Phone>) = talking.map { it.talk.state }

	@Test
	fun `everybody ends up with the same room`() {
		val group = phones.take(5)
		group[0].open()
		assertFalse(group[0].talk.canClose)
		group.drop(1).forEach { it.join() }
		assertEquals(RoomTalk.State.SEARCHING, group[1].talk.state)
		run(group, 6)
		assertEquals(listOf(RoomTalk.State.OPEN) + List(4) { RoomTalk.State.WAITING }, states(group))
		assertNull(group[1].stored)
		group[0].talk.close()
		assertEquals(RoomTalk.State.CLOSING, group[0].talk.state)
		run(group, 6)
		assertEquals(List(5) { RoomTalk.State.DONE }, states(group))
		assertEquals(listOf(0, 1, 2, 3, 4), group.map { it.storedNumber })
		for (phone in group) {
			assertTrue(phone.stored!!.isClosed)
			assertEquals(group.map { it.me.name }, phone.stored!!.members.map { it.name })
			assertEquals(group.map { it.me.look }, phone.stored!!.members.map { it.look })
		}
		assertTrue(group[0].stored!!.missing.isEmpty())
	}

	@Test
	fun `half of the packets may get lost`() {
		loss = 0.5
		val group = phones.take(5)
		group[0].open()
		group.drop(1).forEach { it.join() }
		run(group, 60)
		assertEquals(5, group[0].talk.room!!.members.size)
		group[0].talk.close()
		run(group, 60)
		assertEquals(List(5) { RoomTalk.State.DONE }, states(group))
		assertEquals(1, group.map { phone -> phone.stored!!.members.map { it.sender } }.distinct().size)
	}

	@Test
	fun `sixth rider stays outside until somebody leaves`() {
		phones[0].open()
		phones.drop(1).take(4).forEach { it.join() }
		run(phones.take(5), 6)
		phones[5].join()
		run(phones, 6)
		assertEquals(RoomTalk.State.FULL, phones[5].talk.state)
		phones[0].talk.onPacket(phones[2].talk.farewell(now)!!, now, now)
		run(phones - phones[2], 6)
		assertEquals(RoomTalk.State.WAITING, phones[5].talk.state)
		assertEquals(listOf("Florian", "Max", "Jörg", "Eva", "Ole"), phones[0].talk.room!!.members.map { it.name })
	}

	@Test
	fun `closed room lets nobody in, but a new one does`() {
		phones[0].open()
		phones[1].join()
		run(phones.take(2), 6)
		phones[0].talk.close()
		phones[2].join()
		run(phones.take(3), 6)
		assertEquals(RoomTalk.State.MISSED, phones[2].talk.state)
		assertNull(phones[2].stored)
		assertNull(phones[1].talk.farewell(now)) // too late
		phones[1].open()
		run(phones.take(3), 6)
		assertEquals(RoomTalk.State.WAITING, phones[2].talk.state)
		assertFalse(phones[1].talk.hasRival(now)) // the old room is no problem
	}

	@Test
	fun `silent phones make room and come back on their own`() {
		phones[0].open()
		phones[1].join()
		run(phones.take(2), 6)
		run(phones.take(1), 70)
		assertEquals(1, phones[0].talk.room!!.members.size)
		assertFalse(phones[0].talk.canClose)
		run(phones.take(2), 6)
		assertEquals(RoomTalk.State.WAITING, phones[1].talk.state)
		// the one who opened the room gave up
		run(listOf(phones[1]), 70)
		assertEquals(RoomTalk.State.SEARCHING, phones[1].talk.state)
		// but a break of the own app is nobody else's fault
		run(phones.take(2), 6)
		now += 60_000
		phones[0].talk.resume(now)
		phones[0].talk.nextPacket(now, now)
		assertEquals(2, phones[0].talk.room!!.members.size)
	}

	@Test
	fun `name and look may change until the room is closed`() {
		phones[0].open()
		phones[1].join()
		run(phones.take(2), 6)
		val teal = Look(PinColor.TEAL)
		phones[0].talk.change("Pat", teal)
		phones[1].talk.change("Maxi", teal)
		run(phones.take(2), 6)
		assertEquals(listOf("Pat" to teal, "Maxi" to teal), phones[1].talk.room!!.members.map { it.name to it.look })
		phones[0].talk.close()
		phones[0].talk.change("Florian", Look())
		run(phones.take(2), 6)
		assertEquals(RoomTalk.State.DONE, phones[1].talk.state)
		assertEquals(listOf("Pat", "Maxi"), phones[1].stored!!.members.map { it.name })
	}

	@Test
	fun `closing goes on after the app was restarted`() {
		phones[0].open()
		phones[1].join()
		phones[2].join()
		run(phones.take(3), 6)
		phones[0].talk.close()
		run(listOf(phones[0], phones[1]), 6) // the third one has no internet right now
		assertEquals(listOf("Tom"), phones[0].stored!!.missing.map { it.name })
		phones[0].open(phones[0].stored!!)
		assertEquals(RoomTalk.State.CLOSING, phones[0].talk.state)
		run(phones.take(3), 6)
		assertEquals(RoomTalk.State.DONE, phones[0].talk.state)
		assertEquals(2, phones[2].storedNumber)
	}

	@Test
	fun `two open rooms and wrong clocks are noticed`() {
		phones[0].open()
		phones[1].open()
		phones[2].join()
		run(phones.take(3), 8)
		assertTrue(phones[0].talk.hasRival(now))
		assertTrue(phones[1].talk.hasRival(now))
		assertEquals(phones[0].talk.room!!.id, phones[2].talk.room!!.id) // does not jump back and forth
		assertFalse(phones[0].talk.hasRival(now + 60_000))

		phones[3].clockError = 60 * 60_000
		phones[3].join()
		run(listOf(phones[0], phones[3]), 4)
		assertTrue(phones[0].talk.hasWrongClock(now))
		assertFalse(phones[0].talk.hasWrongClock(now + 120_000))
		assertEquals(RoomTalk.State.SEARCHING, phones[3].talk.state)
	}

	@Test
	fun `recorded packets do nothing`() {
		phones[0].open()
		phones[1].join()
		val request = phones[1].talk.nextPacket(now, now)
		run(phones.take(2), 6)
		phones[0].talk.onPacket(phones[1].talk.farewell(now)!!, now, now)
		assertEquals(1, phones[0].talk.room!!.members.size)
		phones[0].talk.onPacket(request, now, now)
		assertEquals(1, phones[0].talk.room!!.members.size)
	}

	@Test
	fun `packets survive the way and nothing else is accepted`() {
		val members = List(5) { Room.Member(it - 2, "\u00e4".repeat(12), Look.of(16 - it)!!, it % 2 == 0) }
		val room = Room(-7, members, true, LinkType.BOTH, RadioBeat.FAST, true)
		val host = RoomCodec(key, -2)
		val guest = RoomCodec(key, 9)
		val packet = host.encode(room, 5)
		assertEquals(RoomCodec.MAX_PACKET_SIZE, packet.size)
		val received = guest.decode(packet)!!
		assertEquals(5, received.stamp)
		assertEquals(room.copy(members = members.map { it.copy(name = "\u00e4".repeat(8)) }), received.news)
		assertEquals(received.news, RoomCodec.unpackRoom(RoomCodec.pack(received.news as Room)))

		val request = RoomRequest("Jörg 🏍", Look(PinColor.TEAL), 77, true)
		assertEquals(request, host.decode(guest.encode(request, 1))!!.news)

		assertNull(host.decode(packet)) // own
		assertNull(RoomCodec(ByteArray(32), 9).decode(packet)) // other password
		assertNull(guest.decode(RoomCodec(key, 3).encode(room, 5))) // not from the one who opened it
		assertNull(guest.decode(packet.copyOf(packet.size - 1)))
		assertNull(guest.decode(packet.clone().also { it[0] = 0x59 }))
		assertNull(guest.decode(ByteArray(0)))
		for (size in 0 until RoomCodec.pack(room).size) {
			assertNull(RoomCodec.unpackRoom(RoomCodec.pack(room).copyOf(size)))
		}
		assertNull(RoomCodec.unpackRoom(RoomCodec.pack(room.copy(members = listOf(members[0], members[0])))))
	}

	@Test
	fun `riders who look the same are found`() {
		fun room(vararg riders: Pair<String, Look>) = Room(1, riders.mapIndexed { index, (name, look) -> Room.Member(index, name, look) })
		assertNull(room("Max" to Look(), "Tom" to Look(PinColor.TEAL)).lookalikes())
		assertNotNull(room("Max" to Look(PinColor.TEAL), "Tom" to Look(), "Eva" to Look()).lookalikes())
		assertNull(room("Max" to Look(), "Tom" to Look(symbol = PinSymbol.MOON)).lookalikes())
		val letter = Look(symbol = PinSymbol.LETTER)
		assertNull(room("Max" to letter, "Tom" to letter).lookalikes())
		assertNotNull(room("Max" to letter, "Mia" to letter).lookalikes())
	}
}
