// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageTest {

	private val place = Position(47.5, 11.1)
	private val rider = MessageBox()
	private val father = MessageBox()
	private val texts = TestTexts("values-de").texts(Units.KILOMETERS_AND_METERS)

	private fun report(box: MessageBox, now: Long) = Report(place, message = box.outgoing(now), seenMessage = box.seen)

	@Test
	fun `message arrives once and is confirmed`() {
		rider.send(QuickMessage.FUEL, 0)
		assertEquals(QuickMessage.FUEL, father.onReport(report(rider, 1), 1))
		assertNull(father.onReport(report(rider, 2), 2)) // repeated until it is confirmed
		assertFalse(rider.state.isDelivered)
		rider.onReport(report(father, 3), 3)
		assertTrue(rider.state.isDelivered)
		assertEquals(0, rider.outgoing(4))
	}

	@Test
	fun `same message twice counts twice even if packets get lost`() {
		rider.send(QuickMessage.WAIT, 0)
		assertEquals(QuickMessage.WAIT, father.onReport(report(rider, 1), 1))
		rider.onReport(report(father, 2), 2)
		rider.send(QuickMessage.WAIT, 3)
		assertEquals(QuickMessage.WAIT, father.onReport(report(rider, 4), 4))
	}

	@Test
	fun `message is given up after a while`() {
		rider.send(QuickMessage.BREAK, 0)
		assertTrue(rider.outgoing(MessageBox.GIVE_UP) != 0)
		assertEquals(0, rider.outgoing(MessageBox.GIVE_UP + 1))
		assertFalse(rider.state.isDelivered)
	}

	@Test
	fun `message is taken back on both phones`() {
		father.send(QuickMessage.OK, 0)
		rider.onReport(report(father, 0), 0)
		rider.send(QuickMessage.BREAK, 1)
		father.onReport(report(rider, 2), 2)
		rider.reset(3)
		assertNull(rider.state.sent)
		assertNull(rider.state.received)
		assertTrue(rider.outgoing(4) != 0)
		assertNull(MessageBox.messageOf(rider.outgoing(4))) // the simulated rider answers only messages
		assertNull(father.onReport(report(rider, 4), 4)) // no sound for that
		assertNull(father.state.received)
		rider.onReport(report(father, 5), 5)
		assertEquals(0, rider.outgoing(6))
		rider.send(QuickMessage.BREAK, 7)
		assertEquals(QuickMessage.BREAK, father.onReport(report(rider, 8), 8))
	}

	@Test
	fun `message goes out at once`() {
		val plan = SendPlan(random = { 0.0 }) { 20_000 }
		plan.onSent(report(rider, 0), 0)
		rider.send(QuickMessage.OK, 1_000)
		assertTrue(plan.isDue(report(rider, 1_000), 1_000))
		plan.onSent(report(rider, 1_000), 1_000)
		assertTrue(plan.isDue(report(rider, 21_000), 21_000))
	}

	@Test
	fun `field shows the latest message`() {
		fun shown(now: Long) = CompanionWidget.MESSAGE
			.content(Scene("Alex", null, emptyMap(), null, null, now, messages = rider.state), texts).run { "$value/$note" }
		val start = 1_000_000_000L
		father.send(QuickMessage.BREAK, start)
		rider.onReport(report(father, start), start)
		assertEquals("Pause/jetzt", shown(start))
		rider.send(QuickMessage.OK, start + 5_000)
		assertEquals("OK/wird gesendet", shown(start + 6_000))
		assertEquals("OK/nicht angekommen", shown(start + 5_001 + MessageBox.GIVE_UP))
		father.onReport(report(rider, start + 7_000), start + 7_000)
		rider.onReport(report(father, start + 8_000), start + 8_000)
		assertEquals("OK/angekommen", shown(start + 9_000))
		assertEquals("Pause/vor 2 min", shown(start + 120_000))
		assertEquals("–/antippen", shown(start + 11 * 60_000))
	}

	@Test
	fun `overview leaves out what was read or answered`() {
		fun shown(now: Long) = CompanionWidget.OVERVIEW
			.content(Scene("Alex", null, emptyMap(), null, null, now, messages = rider.state), texts).run { "$value/$note" }
		val start = 1_000_000_000L
		father.send(QuickMessage.BREAK, start)
		rider.onReport(report(father, start), start)
		assertEquals("Pause/Alex · jetzt", shown(start))
		rider.markRead()
		assertEquals("–/wartet", shown(start))
		rider.onReport(report(father, start + 1_000), start + 1_000) // repeated, but not new
		assertEquals("–/wartet", shown(start + 1_000))

		father.onReport(report(rider, start + 2_000), start + 2_000)
		father.send(QuickMessage.FUEL, start + 3_000)
		rider.onReport(report(father, start + 3_000), start + 3_000)
		assertEquals("Tanken/Alex · jetzt", shown(start + 3_000))
		rider.send(QuickMessage.OK, start + 4_000)
		assertEquals("OK/wird gesendet", shown(start + 5_000))
		father.onReport(report(rider, start + 6_000), start + 6_000)
		rider.onReport(report(father, start + 7_000), start + 7_000)
		assertEquals("OK/angekommen", shown(start + 8_000))
		assertEquals("–/wartet", shown(start + 120_000))
	}
	@Test
	fun `both ways together report through one listener`() {
		class Way : CompanionLink {
			var listener: CompanionLink.Listener? = null
			var offers = 0
			override fun start(listener: CompanionLink.Listener) { this.listener = listener }
			override fun stop() { listener = null }
			override val longestPause = 40_000L
			override fun offer(own: Report) { offers++ }
		}
		val internet = Way()
		val heltec = Way()
		val link = CombinedLink(linkedMapOf("Internet" to internet, "Heltec" to heltec))
		var reports = 0
		var status = ""
		link.start(object : CompanionLink.Listener {
			override fun onReport(report: Report, number: Int) { reports++ }
			override fun onStatus(text: String) { status = text }
		})
		heltec.listener!!.onStatus("verbunden")
		internet.listener!!.onStatus("weg")
		assertEquals("Internet: weg\nHeltec: verbunden", status)
		heltec.listener!!.onReport(Report(place))
		assertEquals(1, reports)
		link.offer(Report(place))
		assertEquals(listOf(1, 1), listOf(internet.offers, heltec.offers))
	}
}
