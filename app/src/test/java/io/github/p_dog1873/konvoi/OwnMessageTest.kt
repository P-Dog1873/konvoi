// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnMessageTest {

	private val now = 1_798_000_000_000L
	private val key = ByteArray(32) { it.toByte() }
	private val place = Position(47.5, 11.1, time = now)
	private val texts = TestTexts("values-de").texts(Units.KILOMETERS_AND_METERS)
	private val photo = OwnMessage.of("Fotostopp da vorne")!!

	@Test
	fun `text is made fit for the way and the map`() {
		assertEquals("Fotostopp da vorne", photo.text)
		assertEquals("Fotosto\u2026", photo.shortWords(texts))
		assertEquals("Bin da", OwnMessage.of(" Bin\n da\u202E ")!!.shortWords(texts))
		assertNull(OwnMessage.of(" \n "))
		assertEquals("a".repeat(20), OwnMessage.of("a".repeat(50))!!.text)
		assertEquals("\u00e4".repeat(14), OwnMessage.of("\u00e4".repeat(20))!!.text)
		assertEquals("\uD83C\uDFCD".repeat(7), OwnMessage.of("\uD83C\uDFCD".repeat(9))!!.text)
		assertEquals("abcdef\u2026", OwnMessage.of("abcdef\uD83C\uDFCDxyz")!!.shortWords(texts))
	}

	private inner class Phone(number: Int) {
		val box = MessageBox()
		val codec = ReportCodec(key, number + 1)
		private var stamp = 0

		fun pack() = codec.encode(
			Report(place, message = box.outgoing(now), seenMessage = box.seen, ownMessage = box.outgoingText(now)), ++stamp, now
		)

		fun receive(packet: ByteArray): Message? = box.onReport(codec.decode(packet, now)!!.report, now)
	}

	@Test
	fun `text arrives once and is confirmed between two`() {
		val alex = Phone(0)
		val max = Phone(1)
		alex.box.send(photo, now)
		alex.pack() // lost
		assertNull(max.receive(alex.pack())) // without the text it is not confirmed
		alex.box.onReport(max.codec.decode(ReportCodec(key, 9).encode(Report(place, seenMessage = max.box.seen), 1, now), now)!!.report, now)
		assertFalse(alex.box.state.isDelivered)
		assertEquals(photo, max.receive(alex.pack()))
		assertNull(max.receive(alex.pack()))
		assertNull(max.receive(alex.pack()))
		alex.receive(max.pack())
		assertTrue(alex.box.state.isDelivered)
		assertNull(alex.box.outgoingText(now))
		assertEquals(ReportCodec.PACKET_SIZE, alex.pack().size)

		alex.box.send(photo, now) // the same once more
		assertEquals(photo, max.receive(alex.pack()))
		max.box.send(QuickMessage.OK, now)
		assertEquals(QuickMessage.OK, alex.receive(max.pack()))
		alex.box.reset(now)
		assertNull(max.receive(alex.pack()))
		assertNull(max.box.state.received)
	}

	/** They drop packets with another first byte and return the plain message as seen. */
	@Test
	fun `older versions keep getting positions and are told apart`() {
		val alex = Phone(0)
		alex.box.send(photo, now)
		val packets = List(4) { alex.pack() }
		assertEquals(listOf<Byte>(0x4E, 0x4D, 0x4E, 0x4D), packets.map { it[0] })
		assertEquals(ReportCodec.PACKET_SIZE, packets[1].size)
		val seen = ReportCodec(key, 9).decode(packets[1], now)!!.report.message
		assertNull(MessageBox.messageOf(seen))
		alex.box.onReport(Report(place, seenMessage = seen), now)
		assertFalse(alex.box.state.isDelivered)
		assertEquals(0, alex.box.outgoing(now))
		val scene = Scene("Max", null, emptyMap(), null, null, now + 5_000, messages = alex.box.state)
		assertEquals(CompanionWidget.Content("Fotosto\u2026", "braucht neue Version"), CompanionWidget.MESSAGE.content(scene, texts))
		alex.box.send(QuickMessage.OK, now)
		assertFalse(alex.box.state.isUnsupported)
	}

	@Test
	fun `name and text do not get mixed up`() {
		val report = Report(place, message = 0x61, name = "Alex", look = Look(PinColor.TEAL), ownMessage = photo)
		val alex = ReportCodec(key, 1)
		val max = ReportCodec(key, 2)
		val (first, second) = List(2) { max.decode(alex.encode(report, it + 1, now), now)!!.report }
		assertEquals(photo, first.ownMessage)
		assertNull(first.name)
		assertNull(first.look)
		assertEquals("Alex", second.name)
		assertEquals(report.look, second.look)
		assertNull(second.ownMessage)
	}

	@Test
	fun `everybody in a group confirms on their own`() {
		val groupKey = Room.keyOf(key)
		val riders = List(3) { number -> Riders((0..2).filter { it != number }.map { Rider("$it", Look(), it) }, true) }
		val codecs = List(3) { GroupCodec(groupKey, 7, it) }
		var stamp = 0
		fun send(from: Int, change: (Report) -> Report = { it }) {
			val packet = codecs[from].encode(change(riders[from].complete(Report(place), now)), ++stamp, now)
			for (to in 0..2) if (to != from) {
				riders[to][from]!!.messages.onReport(codecs[to].decode(packet, now)!!.report, now)
			}
		}
		fun progress() = Convoy(riders[0].all.map { Scene(it.name, null, emptyMap(), null, null, now, messages = it.messages.state, number = it.number) })
			.messageProgress(texts)
		riders[0].send(photo, now)
		send(0)
		assertEquals(photo, riders[1][0]!!.messages.state.received)
		assertEquals(photo, riders[2][0]!!.messages.state.received)
		assertEquals("wird gesendet", progress())
		send(2) { it.copy(seen = mapOf(0 to Seen(0x61))) } // an older version
		assertEquals("braucht neue Version", progress())
		assertTrue(riders[0].outgoing(now) != 0) // the other one has not confirmed yet
		send(1)
		assertEquals("bei 1 von 2", progress())
		assertEquals(0, riders[0].outgoing(now))
		assertNull(riders[0].complete(Report(place), now).ownMessage)
	}

	@Test
	fun `packets stay short enough for the board`() {
		val longest = OwnMessage.of("\u00e4".repeat(8) + "a".repeat(12))!!
		assertEquals(OwnMessage.MAX_BYTES, longest.bytes.size)
		val codec = GroupCodec(key, 7, 0)
		val packet = codec.encode(Report(place, message = 0x61, ownMessage = longest), 1, now)
		assertEquals(GroupCodec.PACKET_SIZE + 29, packet.size)
		assertEquals(longest, GroupCodec(key, 7, 1).decode(packet, now)!!.report.ownMessage)
		for (beat in RadioBeat.entries) {
			val turn = beat.seconds * 1000L / Room.MAX_SIZE
			val airtime = beat.radio.airtimeMillis(packet.size + MeshCoreFrame.AIR_OVERHEAD)
			val usual = beat.radio.airtimeMillis(GroupCodec.PACKET_SIZE + MeshCoreFrame.AIR_OVERHEAD)
			assertTrue((turn - usual) / 2 + airtime < turn) // starts as usual and still ends in its own turn
		}
	}
}
