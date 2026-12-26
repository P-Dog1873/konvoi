// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReportCodecTest {

	private val now = 1_798_000_000_000L
	private val key = ByteArray(32) { it.toByte() }
	private val rider = ReportCodec(key, 0x11223344)
	private val father = ReportCodec(key, 0x55667788)
	private val position = Position(48.1371543, -11.5754321, 23.6f, 271f, now - 4_000)

	@Test
	fun `position survives the way`() {
		val arrival = Arrival(1_234, DestinationMark.of(52.3, 13.57))
		val received = father.decode(rider.encode(Report(position, arrival), 7, now), now)!!
		assertEquals(0x11223344, received.sender)
		assertEquals(7, received.stamp)
		val result = received.report.position
		assertEquals(position.latitude, result.latitude, 1e-7)
		assertEquals(position.longitude, result.longitude, 1e-7)
		assertEquals(position.speed, result.speed, 0.15f)
		assertEquals(271f, result.bearing!!, 0.8f)
		assertEquals(now - 4_000, result.time)
		assertEquals(1_230, received.report.arrival!!.secondsLeft)
		assertEquals(arrival.destination, received.report.arrival!!.destination)
	}

	@Test
	fun `standing rider without destination`() {
		val report = Report(position.copy(speed = 0f, bearing = null))
		val received = father.decode(rider.encode(report, 1, now), now)!!.report
		assertNull(received.position.bearing)
		assertNull(received.arrival)
	}

	@Test
	fun `call for help survives the way`() {
		fun send(report: Report) = father.decode(rider.encode(report, 1, now), now)!!.report
		for (sos in listOf(false, true)) for (seen in listOf(false, true)) {
			val received = send(Report(position, sos = sos, hasSeenSos = seen))
			assertEquals(sos, received.sos)
			assertEquals(seen, received.hasSeenSos)
			assertNotNull(received.position.bearing)
		}
		// the last known place without GPS must not look fresh
		val old = send(Report(position.copy(time = now - 40 * 60_000), sos = true))
		assertEquals(now - 40 * 60_000, old.position.time)
	}

	@Test
	fun `companion with an older version is still understood`() {
		val report = Report(position, message = 0x35, seenMessage = 0x21, battery = 63)
		val fresh = rider.encode(report, 1, now)
		assertEquals(report.copy(position = position), father.decode(fresh, now)!!.report.copy(position = position))
		assertNull(father.decode(rider.encode(Report(position), 2, now), now)!!.report.battery)

		// version 0.4 recorded with the key and sender of the rider
		val old = OLD_PACKET.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
		val received = father.decode(old, now)!!.report
		assertEquals(position.latitude, received.position.latitude, 1e-7)
		assertEquals(0, received.message)
		assertNull(received.battery)
		assertEquals(ReportCodec.OLD_PACKET_SIZE, father.encode(report, 3, now).size)
		father.decode(fresh, now)
		assertEquals(ReportCodec.PACKET_SIZE, father.encode(report, 4, now).size)
	}

	@Test
	fun `names are exchanged until both know them`() {
		var stamp = 1
		fun send(knowsName: Boolean) = rider.encode(Report(position, name = "Jörg 🏍 Müllermeister"), stamp++, now).also {
			rider.decode(father.encode(Report(position, knowsName = knowsName), stamp++, now), now)
		}
		fun nameIn(packet: ByteArray) = father.decode(packet, now)!!.report.name
		assertEquals("Jörg 🏍 Müll", nameIn(send(false)))
		// version 0.5 understands packets of this size only
		assertEquals(ReportCodec.PACKET_SIZE, send(false).size)
		repeat(10) { send(true) }
		assertEquals(1, (1..20).count { nameIn(send(true)) != null })
		send(false) // the phone of the companion was restarted
		assertEquals(10, (1..20).count { nameIn(send(false)) != null })
	}

	@Test
	fun `every look survives the way together with the name`() {
		var stamp = 1
		for (color in PinColor.entries) for (symbol in PinSymbol.entries) {
			val look = Look(color, symbol)
			assertEquals(look, Look.of(look.code))
			val codec = ReportCodec(key, 1) // the first packet has the name
			val received = father.decode(codec.encode(Report(position, name = "Alex", look = look), stamp++, now), now)!!.report
			assertEquals(look, received.look)
			assertEquals("Alex", received.name)
		}
		assertEquals(30, PinColor.entries.size * PinSymbol.entries.size)
		for (code in listOf(-1, 0, 31, 32)) {
			assertNull(Look.of(code))
		}
	}

	/** Version 0.9 has four symbols for each of the first four colors. */
	@Test
	fun `colors stay the same between old and new versions`() {
		for (code in 1..16) {
			val look = Look.of(code)!!
			assertEquals(PinColor.entries[(code - 1) / 4], look.color)
			assertEquals(code, look.code)
		}
		assertEquals(Look(PinColor.TEAL, PinSymbol.HELMET), Look.of(11))
		assertEquals(Look(PinColor.VIOLET, PinSymbol.LETTER), Look.of(8))
		assertEquals(1, Look().code)
		val codes = PinColor.entries.flatMap { color -> PinSymbol.entries.map { Look(color, it).code } }
		assertEquals((1..30).toList(), codes.sorted())
	}

	@Test
	fun `letter comes from the name`() {
		val look = Look(symbol = PinSymbol.LETTER)
		assertEquals('R'.code, look.letter(" robert"))
		assertEquals('\u00c4'.code, look.letter("\u00e4nne"))
		assertEquals(0x1F3CD, look.letter("\uD83C\uDFCD Alex"))
		assertEquals(0, look.letter(" "))
		assertEquals(0, Look().letter("Robert"))
	}

	@Test
	fun `look fits next to a long name and is optional`() {
		val look = Look(PinColor.BLACK, PinSymbol.SUN)
		val name = "\u00e4".repeat(12) // 24 bytes
		val packet = ReportCodec(key, 1).encode(Report(position, name = name, look = look), 1, now)
		assertEquals(true, packet.size <= ReportCodec.PACKET_SIZE + 16) // more is refused by version 0.7
		val received = father.decode(packet, now)!!.report
		assertEquals(look, received.look)
		assertEquals("\u00e4".repeat(7), received.name)

		// the standard look needs no room, so packets are the same as those of version 0.7
		val standard = ReportCodec(key, 1).encode(Report(position, name = "Alex", look = Look()), 1, now)
		val without = ReportCodec(key, 1).encode(Report(position, name = "Alex"), 1, now)
		assertEquals(without.toList(), standard.toList())
		assertEquals(Look(), father.decode(without, now)!!.report.look)
		assertNull(father.decode(rider.encode(Report(position), 1, now), now)!!.report.look) // nothing new
	}

	/** Recorded with 0.9-beta2, so riders with the public versions still understand this one. */
	@Test
	fun `packets are the same as those of 0_9`() {
		val codec = ReportCodec(key, 0x01020304)
		val full = Report(
			Position(48.137154, -11.576124, 23.4f, 271.5f, now - 7_000), Arrival(4_210, DestinationMark(12, 250)),
			sos = true, hasSeenSos = true, message = 0x23, seenMessage = 0x31, battery = 63, sosNumber = 5,
			name = "Alex", knowsName = true, look = Look(PinColor.TEAL, PinSymbol.HELMET)
		)
		val old = Report(Position(-33.9, 151.2, 0f, null, now - 600_000), isLeaving = true)
		fun hex(packet: ByteArray) = packet.joinToString("") { "%02x".format(it) }
		assertEquals(FULL_PACKET, hex(codec.encode(full, 1_797_999_999, now)))
		assertEquals(LEAVING_PACKET, hex(codec.encode(old, 1_798_000_000, now)))
		assertEquals("714f19029722c7ce079b14df24552ae0", InternetLink.topicOf(key))
	}

	@Test
	fun `version 0_7 leaves out the look`() {
		for (color in PinColor.entries) for (symbol in PinSymbol.entries) {
			val sent = "Alex".toByteArray() + Look(color, symbol).code.toByte()
			assertEquals("Alex", sent.decodeToString().filterNot { it.isISOControl() }.trim()) // the way it reads names
		}
	}

	@Test
	fun `bearing close to north wraps around`() {
		val report = Report(position.copy(bearing = 359.9f))
		val bearing = father.decode(rider.encode(report, 1, now), now)!!.report.position.bearing!!
		assertEquals(0f, bearing, 0.01f)
	}

	@Test
	fun `foreign, changed and own packets are ignored`() {
		val packet = rider.encode(Report(position), 1, now)
		assertEquals(ReportCodec.PACKET_SIZE, packet.size)
		assertNull(ReportCodec(ByteArray(32), 5).decode(packet, now))
		assertNull(rider.decode(packet, now))
		assertNull(father.decode(packet.copyOf(20), now))
		for (index in packet.indices) {
			val changed = packet.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }
			assertNull("byte $index", father.decode(changed, now))
		}
	}

	@Test
	fun `position is not readable on air`() {
		val packet = rider.encode(Report(position), 1, now).toList()
		val latitude = java.nio.ByteBuffer.allocate(4).putInt((position.latitude * 1e7).toInt()).array().toList()
		assertFalse(packet.windowed(4).contains(latitude))
	}

	@Test
	fun `same password gives the same key`() {
		val first = ReportCodec.keyFromPassword("Kurvenspaß 2027")
		val second = ReportCodec.keyFromPassword("Kurvenspaß 2027")
		assertEquals(32, first.size)
		assertEquals(ReportCodec.checkNumber(first), ReportCodec.checkNumber(second))
		assertNotNull(ReportCodec(first, 1).decode(ReportCodec(second, 2).encode(Report(position), 1, now), now))
	}

	private companion object {
		const val FULL_PACKET = "4d010203046b2b4d7f6927c3ac35592c207c38c3d6ebc620160dfa4838e1f6ee9eaa06cb0b12da973b654e8e6e"
		const val LEAVING_PACKET = "4d010203046b2b4d800a558b94a7ca2bf380449bd71905bab3f39aa09c677d44f037ece092593c38"
		const val OLD_PACKET = "4d11223344000000078e49da42c70f12ff41f5d771d6d0c0f84a7caa4e26c8b9c0432acc54"
	}
}
