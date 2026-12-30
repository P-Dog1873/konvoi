// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random

/** A group on air: turns during the ride, and how it gathers without any turns. */
class RadioTest {

	private val packetSize = GroupCodec.PACKET_SIZE + MeshCoreFrame.AIR_OVERHEAD
	private val start = 1_798_000_000_000L

	private class OnAir(val from: Long, val until: Long, val sender: Int, val packet: ByteArray? = null) {
		fun disturbs(other: OnAir) = this !== other && from < other.until && other.from < until
	}

	@Test
	fun `turns never overlap, even if the clocks differ`() {
		val random = Random(1)
		for (beat in RadioBeat.entries) {
			for (size in 2..5) {
				val airtime = beat.radio.airtimeMillis(packetSize)
				val turns = Turns(beat.seconds * 1000L, size, airtime)
				val packets = (0 until size).flatMap { number ->
					val error = random.nextInt(1_401) - 700L // of the clock, on the way to the board and so on
					var now = start
					List(20) {
						now += turns.untilNext(number, now)
						OnAir(now + error, now + error + airtime, number)
					}
				}
				assertTrue("$beat, $size", packets.none { packet -> packets.any { it.disturbs(packet) } })
			}
		}
	}

	@Test
	fun `everybody has one turn in every beat`() {
		val turns = Turns(20_000, 4, 600)
		assertEquals(listOf(2_200L, 7_200L, 12_200L, 17_200L), (0..3).map { turns.untilNext(it, start) })
		assertEquals(20_000, turns.untilNext(0, start + 2_200)) // the next one, not the same one again
		assertEquals(0, turns.deviation(1, start + 7_800))
		assertEquals(-300, turns.deviation(0, start + 2_500))
		assertEquals(150, turns.deviation(3, start + 17_950))
	}

	@Test
	fun `group stays far below the legal limit`() {
		for (beat in RadioBeat.entries) {
			assertEquals(0.10, beat.radio.legalDutyCycle, 0.0)
			val share = beat.radio.airtimeMillis(packetSize) / (beat.seconds * 1000.0)
			assertTrue("$beat $share", share < 0.031)
		}
		assertEquals(RadioBeat.FAST, RadioBeat.of(10))
		assertNull(RadioBeat.of(5))
	}

	/** The timing of [HeltecLink] in a group. */
	@Test
	fun `riders use every turn and standing ones every second`() {
		for (beat in RadioBeat.entries.map { it.seconds * 1000L }) {
			val plan = SendPlan(beat * 2, { 0.0 }) { beat * 9 / 20 }
			var place = Position(48.0, 11.0)
			plan.onSent(Report(place), 0)
			for (turn in 1L..5) {
				place = place.movedBy(100.0, 90.0)
				assertTrue(plan.isDue(Report(place), turn * beat - 90))
				plan.onSent(Report(place), turn * beat - 90)
			}
			assertFalse(plan.isDue(Report(place), 6 * beat))
			assertTrue(plan.isDue(Report(place), 7 * beat - 200))
		}
	}

	@Test
	fun `only real news go out before the turn`() {
		val quiet = Report(Position(48.0, 11.0))
		val plan = SendPlan(40_000, { 0.0 }) { 9_000 }
		assertTrue(plan.isUrgent(quiet.copy(sos = true)))
		plan.onSent(quiet, 0)
		assertFalse(plan.isUrgent(quiet))
		assertFalse(plan.isUrgent(quiet.copy(hasSeenSos = true, seenMessage = 5))) // all would confirm at the same time
		assertTrue(plan.isUrgent(quiet.copy(message = 5)))
		assertTrue(plan.isUrgent(quiet.copy(isLeaving = true)))
		plan.onSent(quiet.copy(sos = true, sosNumber = 1), 2_000)
		assertFalse(plan.isUrgent(quiet.copy(sos = true, sosNumber = 1)))
		assertTrue(plan.isUrgent(quiet.copy(sos = true, sosNumber = 2)))
		assertFalse(plan.isUrgent(quiet))
	}

	@Test
	fun `everybody uses a way of the room`() {
		assertEquals(LinkType.INTERNET, LinkType.BOTH.common(LinkType.INTERNET))
		assertEquals(LinkType.HELTEC, LinkType.HELTEC.common(LinkType.BOTH))
		assertEquals(LinkType.BOTH, LinkType.BOTH.common(LinkType.BOTH))
		assertNull(LinkType.INTERNET.common(LinkType.HELTEC))
		assertNull(LinkType.SIMULATION.common(LinkType.BOTH))
	}

	@Test
	fun `board gets its settings like in MyMesh`() {
		val expected = ByteBuffer.allocate(11).order(ByteOrder.LITTLE_ENDIAN)
			.put(11).putInt(869_525).putInt(125_000).put(8).put(5).array()
		assertArrayEquals(expected, MeshCoreFrame.setRadio(RadioBeat.FAST.radio))
		assertArrayEquals(expected + 1, MeshCoreFrame.setRadio(RadioBeat.FAST.radio, true))
		assertTrue(LoraSettings.EUROPE.hears(LoraSettings.EUROPE.copy(codingRate = 5)))
		assertFalse(LoraSettings.EUROPE.hears(RadioBeat.FAST.radio))
		assertTrue(LoraSettings.EUROPE.isEuropean)
		assertFalse(LoraSettings(915_000, 250_000, 10, 5).isEuropean)
	}

	@Test
	fun `old settings of the board are kept with repeating`() {
		val offgrid = LoraSettings(869_495, 62_500, 8, 8)
		for (backup in listOf(RadioBackup(offgrid, true), RadioBackup(offgrid, false))) {
			assertEquals(backup, RadioBackup.unpack(backup.pack()))
		}
		assertEquals(RadioBackup(offgrid, false), RadioBackup.unpack("869495,62500,8,8")) // stored by 0.10-beta7
		assertNull(RadioBackup.unpack("869495,62500,8"))
		assertNull(RadioBackup.unpack("869495,62500,8,x"))
	}

	/** Boards that send at the same time are not heard by anybody, and nobody hears while sending. */
	private inner class Meeting(names: List<String>, private val loss: Double, seed: Long) {
		private val key = Room.keyOf(ByteArray(32) { it.toByte() })
		private val random = Random(seed)
		private val radio = LoraSettings.EUROPE
		private val air = ArrayList<OnAir>()
		private val events = java.util.PriorityQueue<Pair<Long, () -> Unit>>(compareBy { it.first })
		private var now = start
		private val hostStart: Long = start
		var hostAirtime = 0L
		val stored = HashMap<Int, Room>()
		private val stamps = IntArray(names.size)
		val talks = names.mapIndexed { index, name ->
			val me = Room.Member(100 + index, name, Look.of(index + 1)!!)
			val nextStamp = { time: Long -> maxOf((time / 1000).toInt(), stamps[index] + 1).also { stamps[index] = it } }
			val store = { room: Room, _: Int -> stored[index] = room }
			if (index == 0) RoomTalk.open(key, me, Room(7, listOf(me), link = LinkType.HELTEC), nextStamp, store)
			else RoomTalk.join(key, me, nextStamp, store)
		}

		init {
			events.add(now to { callOut() })
		}

		private fun callOut() {
			val airtime = send(0)
			hostAirtime += airtime
			events.add(now + RoomPace.pauseAfter(airtime) to { callOut() })
		}

		private fun send(index: Int): Long {
			val packet = talks[index].nextPacket(now, now)
			val airtime = radio.airtimeMillis(packet.size + MeshCoreFrame.AIR_OVERHEAD)
			val sent = OnAir(now, now + airtime, index, packet).also { air.add(it) }
			events.add(now + airtime to { arrive(sent) })
			return airtime
		}

		private fun arrive(sent: OnAir) {
			if (air.any { it.disturbs(sent) }) {
				return
			}
			talks.indices.filter { it != sent.sender && random.nextDouble() >= loss }.forEach { index ->
				if (talks[index].onPacket(sent.packet!!, now, now)) {
					val delay = RoomPace.answerDelay(talks[index].ownNumber, random.nextInt(RoomPace.NEWCOMER_TURNS))
					events.add(now + delay + random.nextInt(200) to { send(index) })
				}
			}
		}

		fun runUntil(maxSeconds: Int, isDone: () -> Boolean): Int {
			val begin = now
			while (!isDone()) {
				val (time, action) = events.poll()!!
				now = time
				assertTrue("took too long: ${talks.map { it.state }}", now - begin < maxSeconds * 1000L)
				action()
			}
			return ((now - begin) / 1000).toInt()
		}

		val share: Double
			get() = hostAirtime.toDouble() / (now - hostStart + 12_000)
	}

	@Test
	fun `five riders gather by radio alone`() {
		for (seed in 1L..40) {
			val loss = if (seed % 2 == 0L) 0.2 else 0.0
			val meeting = Meeting(listOf("Florian", "Maximilian", "Tom", "Jörg", "Eva"), loss, seed)
			meeting.runUntil(300) { meeting.talks[0].room!!.members.size == 5 }
			meeting.talks[0].close()
			meeting.runUntil(300) { meeting.talks[0].state == RoomTalk.State.DONE }
			assertEquals(5, meeting.stored.size)
			assertEquals(1, meeting.stored.values.map { room -> room.members.map { it.sender } }.distinct().size)
			assertTrue("${meeting.share}", meeting.share < 0.10)
		}
	}

	@Test
	fun `answers to the room do not overlap`() {
		val request = RoomCodec(ByteArray(32), 1).encode(RoomRequest("Maximilian-Anna", Look()), 1)
		val airtime = LoraSettings.EUROPE.airtimeMillis(request.size + MeshCoreFrame.AIR_OVERHEAD)
		val delays = (1..4).map { RoomPace.answerDelay(it, 0) } + (0 until RoomPace.NEWCOMER_TURNS).map { RoomPace.answerDelay(null, it) }
		delays.zipWithNext { first, second -> assertTrue(second - first > airtime) }
		// and they are over before the phone that opened the room talks again
		val longest = LoraSettings.EUROPE.airtimeMillis(RoomCodec.MAX_PACKET_SIZE + MeshCoreFrame.AIR_OVERHEAD)
		assertTrue(longest + delays.last() + airtime < RoomPace.pauseAfter(longest))
		assertTrue(longest < 0.10 * RoomPace.pauseAfter(longest))
	}
}
