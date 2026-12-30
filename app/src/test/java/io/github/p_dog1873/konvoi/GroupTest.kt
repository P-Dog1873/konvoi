// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phones of a group that send everything through encryption and packing, but without any server. */
class GroupTest {

	private val start = Position(48.0, 11.0, 20f, 90f, 0)
	private val texts = TestTexts("values-de").texts(Units.KILOMETERS_AND_METERS)
	private val names = listOf("Alex", "Max", "Tom", "Eva")
	private val key = Room.keyOf(ByteArray(32) { it.toByte() })
	private var now = 1_798_000_000_000L

	private inner class Phone(val number: Int) {
		private var stamp = 0
		val riders = Riders(names.indices.filter { it != number }.map { Rider(names[it], Look.of(it + 1)!!, it) }, true)
		val packets = GroupPackets(key, 7, number) { now -> maxOf((now / 1000).toInt(), stamp + 1).also { stamp = it } }
		var place = start.movedBy(number * 100.0, 90.0)
		var isLeaving = false

		fun sendTo(vararg others: Phone) {
			val own = Report(place.copy(time = now), isLeaving = isLeaving)
			val packet = packets.pack(riders.complete(own, now), now)
			others.filter { it !== this }.forEach { it.receive(packet) }
		}

		private fun receive(packet: ByteArray) {
			val arrived = packets.unpack(packet, now)!!
			assertTrue(arrived.isNew)
			val rider = riders[arrived.number]!!
			rider.onReport(arrived.report, now)
			rider.messages.onReport(arrived.report, now)
			rider.sos = rider.sos.after(arrived.report)
		}

		fun change(action: (Sos) -> Sos) = riders.all.forEach { it.sos = action(it.sos) }

		fun convoy(picked: Int = 0, featured: Int? = null) = Convoy(riders.all.map {
			Scene(
				it.name, it.report, emptyMap(), place, null, now, it.sos, it.messages.state,
				lostMinutes = it.lostMinutes(now, 0), look = it.look, number = it.number, hasLeft = it.hasLeft
			)
		}, picked, featured, isPicking = picked != 0)

		fun field(widget: CompanionWidget, picked: Int = 0) = widget.content(convoy(picked), texts).run { "$value/$note" }

		/** The field for the direction while the map shows north at the top. */
		val directions: String
			get() {
				val convoy = convoy()
				val all = GroupDirections.of(convoy) { MapDirections(0, null).directionTo(place, it.place!!) }
				return CompanionWidget.DISTANCE.content(convoy, texts, all).run { "$value/$note" }
			}

		fun overviewOf(featured: Int?) =
			CompanionWidget.OVERVIEW.content(convoy(featured = featured), texts).run { "$value/$note" }

		val overview: String
			get() = field(CompanionWidget.OVERVIEW)
	}

	private val phones = names.indices.map { Phone(it) }.toTypedArray()
	private val alex = phones[0]
	private val max = phones[1]
	private val tom = phones[2]
	private val eva = phones[3]

	/** Everybody sends once. */
	private fun round(vararg senders: Phone = phones) {
		now += 3_000
		senders.forEach { it.sendTo(*phones) }
	}

	@Test
	fun `overview tells who is there`() {
		assertEquals("0 von 3/wartet auf Max, Tom, Eva", alex.overview)
		round(max, tom)
		assertEquals("2 von 3/wartet auf Eva", alex.overview)
		round()
		assertEquals("3 von 3/alle da", alex.overview)
		assertEquals("200 m/Tom · jetzt", alex.field(CompanionWidget.DISTANCE, 2))
		assertEquals("72/Tom · km/h", alex.field(CompanionWidget.SPEED, 2))
		assertEquals("jetzt/Tom", alex.field(CompanionWidget.AGE, 2))
		repeat(80) { round(alex, max, tom) }
		assertEquals("fehlt/Eva · 4 min", alex.overview)
		repeat(20) { round(alex, max) }
		assertEquals("SOS/antippen", alex.field(CompanionWidget.SOS))
		repeat(60) { round(alex, max) }
		assertEquals("fehlen/Tom, Eva", alex.overview)
	}

	@Test
	fun `overview shows the picked rider while all is well`() {
		round(max, tom)
		assertEquals("2 von 3/wartet auf Eva", alex.overviewOf(2)) // whoever is missing comes first
		round()
		assertEquals("200 m/Am weitesten: Tom", alex.overviewOf(2))
		assertEquals("300 m/Am weitesten: Eva", alex.overviewOf(3))
		assertEquals("200 m/Tom · jetzt", alex.field(CompanionWidget.DISTANCE, 2)) // the other fields have their own choice
		assertEquals("3 von 3/alle da", alex.overviewOf(null))
		max.change { it.called() }
		max.sendTo(alex)
		assertEquals("SOS/Max · 100 m", alex.overviewOf(2))
	}

	@Test
	fun `direction field shows everybody until it is tapped`() {
		assertEquals("?MTE/Richtung", alex.directions)
		round(max, tom)
		assertEquals("→2 ?1/→MT ?E", alex.directions)
		round()
		assertEquals("→MTE/Richtung", alex.directions)
		assertEquals("↔3/→E ←AM", tom.directions)
		assertEquals("200 m/Tom · jetzt", alex.field(CompanionWidget.DISTANCE, 2))
		assertFalse(alex.convoy(2).showsDirections)
		repeat(30) { round(alex, max, tom) } // an old position of Eva would only mislead
		assertEquals("→2 ?1/→MT ?E", alex.directions)
		max.isLeaving = true
		max.sendTo(alex)
		assertEquals("→T ?E/Richtung", alex.directions)
	}

	@Test
	fun `call for help tells whom it has reached`() {
		round()
		max.change { it.called() }
		max.sendTo(alex, tom)
		assertEquals("SOS/Max · 100 m", alex.overview)
		assertEquals("SOS/Max", tom.field(CompanionWidget.SOS))
		assertEquals("SOS/wird gesendet", max.overview)
		alex.sendTo(*phones)
		assertEquals("SOS/bei 1 von 3", max.overview)
		assertFalse(eva.convoy().sos.companion)
		round()
		round()
		assertEquals("SOS/angekommen", max.overview)
		// the end arrives, and an old confirmation does not count for the next call
		max.change { it.ended() }
		max.change { it.called() }
		tom.sendTo(max)
		assertEquals("SOS/wird gesendet", max.overview)
	}

	@Test
	fun `farewell is over when everybody has confirmed it`() {
		round()
		assertFalse(eva.riders.hasEverybodySeenFarewell)
		eva.isLeaving = true
		eva.sendTo(alex, max)
		round(alex, max, tom)
		assertFalse(eva.riders.hasEverybodySeenFarewell) // Tom has not heard it
		eva.sendTo(tom)
		round(tom)
		assertTrue(eva.riders.hasEverybodySeenFarewell)
		// nobody waits for those who are gone themselves
		round(max, tom)
		max.isLeaving = true
		tom.isLeaving = true
		max.sendTo(tom)
		tom.sendTo(max)
		assertFalse(max.riders.hasEverybodySeenFarewell)
		alex.sendTo(max)
		round(alex)
		max.sendTo(alex)
		round(alex)
		assertTrue(max.riders.hasEverybodySeenFarewell)
	}

	@Test
	fun `several calls for help stand side by side`() {
		round()
		max.change { it.called() }
		eva.change { it.called() }
		round()
		assertEquals("SOS/Max, Eva", alex.overview)
		alex.change { it.dismissed() }
		assertEquals("SOS/Max, Eva · läuft noch", alex.overview)
		tom.change { it.called() }
		round()
		assertEquals(listOf("Tom"), alex.convoy().alarms.map { it.name })
		assertEquals(listOf("Max", "Tom", "Eva"), alex.convoy().callers.map { it.name })
		max.change { it.ended() }
		round()
		assertEquals(listOf("Tom", "Eva"), alex.convoy().callers.map { it.name })
		assertEquals(listOf("Tom", "Eva"), alex.convoy().routes.map { it.name })
		assertTrue(eva.convoy().sos.own)
	}

	@Test
	fun `message goes to everybody until all have confirmed it`() {
		round()
		alex.riders.send(QuickMessage.FUEL, now)
		assertEquals("Tanken/wird gesendet", alex.overview)
		alex.sendTo(max, tom)
		assertEquals("Tanken/Alex · jetzt", max.overview)
		max.sendTo(*phones)
		tom.sendTo(*phones)
		assertEquals("Tanken/bei 2 von 3", alex.overview)
		assertTrue(alex.riders.outgoing(now) != 0)
		round()
		round()
		assertEquals("Tanken/angekommen", alex.overview)
		assertEquals(0, alex.riders.outgoing(now))
		// answers of several riders, the last one comes first
		max.riders.send(QuickMessage.OK, now)
		round()
		tom.riders.send(QuickMessage.WAIT, now)
		round()
		assertEquals("Warte!/Tom · jetzt", alex.overview)
		assertEquals(listOf("Tom", "Max"), alex.convoy().unread.map { it.name })
		assertEquals(listOf("Tom", "Max"), alex.convoy().routes.map { it.name })
		alex.riders.markRead()
		assertEquals("3 von 3/alle da", alex.overview)
		assertTrue(alex.convoy().routes.isEmpty())
		// taken back everywhere
		max.riders.send(null, now)
		round()
		assertNull(alex.riders[1]!!.messages.state.received)
		assertEquals(QuickMessage.WAIT, alex.riders[2]!!.messages.state.received)
	}

	@Test
	fun `whoever left does not count any more`() {
		round()
		eva.isLeaving = true
		eva.sendTo(*phones)
		assertEquals("2 von 2/alle da", alex.overview)
		assertEquals("100 m/Max · jetzt", alex.field(CompanionWidget.DISTANCE, 3))
		assertTrue(alex.riders.complete(Report(start), now).seen.getValue(3).hasLeft)
		alex.riders.send(QuickMessage.GO, now)
		round(alex, max, tom)
		round(alex, max, tom)
		assertEquals("Weiter/angekommen", alex.overview)
		eva.isLeaving = false
		round()
		assertEquals(3, alex.convoy().present.size)
		listOf(max, tom, eva).forEach { it.isLeaving = true }
		round(max, tom, eva)
		assertEquals("0 von 0/keiner mehr dabei", alex.overview)
		assertEquals("–/keiner mehr dabei", alex.field(CompanionWidget.SPEED))
	}

	@Test
	fun `somebody who disappeared can be given up and comes back`() {
		round()
		repeat(70) { round(alex, max, tom) }
		assertEquals(Topic.LOST, alex.convoy().topic)
		assertTrue(alex.riders[3]!!.leave())
		assertEquals("2 von 2/alle da", alex.overview)
		round()
		assertEquals("3 von 3/alle da", alex.overview)
	}

	@Test
	fun `tap leads through everybody who is there`() {
		round()
		assertEquals(listOf(1, 2, 3, 1), generateSequence(1) { alex.riders.after(it)?.number }.take(4).toList())
		tom.isLeaving = true
		tom.sendTo(alex)
		assertEquals(3, alex.riders.after(1)?.number)
	}

	@Test
	fun `only those who lost everybody cause a warning`() {
		fun losses(phone: Phone) = phone.riders.losses(phone.place.copy(time = now), now, 60_000, 2_000).map { it.rider?.name }
		fun place(phone: Phone, meters: Double) { phone.place = start.movedBy(meters, 90.0) }
		round()
		phones.forEach { assertEquals(emptyList<String>(), losses(it)) }
		// two take another way together
		place(tom, 5_000.0)
		place(eva, 5_100.0)
		round()
		phones.forEach { assertEquals(emptyList<String>(), losses(it)) }
		// they part, so both are alone now
		place(eva, 9_000.0)
		round()
		assertEquals(listOf("Tom", "Eva"), losses(max))
		assertEquals(emptyList<String>(), losses(max)) // told once
		assertEquals(listOf("Eva", null), losses(tom))
		assertEquals(listOf("Tom", null), losses(eva))
	}

	@Test
	fun `riders in different rooms notice it`() {
		val other = GroupPackets(key, 8, 1) { (it / 1000).toInt() }
		val packet = other.pack(Report(start.copy(time = now)), now)
		assertNull(alex.packets.unpack(packet, now))
		assertEquals(StampFilter.Problem.OTHER_ROOM, alex.packets.problem(now))
		assertNull(alex.packets.problem(now + 10 * 60_000))
		assertNull(max.packets.unpack(packet, now + 10 * 60_000)) // recorded and sent again
		assertNull(max.packets.problem(now + 10 * 60_000))
	}

	@Test
	fun `simulated riders look different`() {
		for (color in PinColor.entries) {
			val own = Look(color)
			val looks = SimulatedLink.group(4, own).map { it.look } + own
			assertEquals(5, looks.map { it.color }.distinct().size)
		}
	}
}
