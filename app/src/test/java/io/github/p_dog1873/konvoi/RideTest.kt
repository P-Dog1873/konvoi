// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideTest {

	private val start = Position(48.0, 11.0, 20f, 90f, 0)
	private val texts = TestTexts("values-de").texts(Units.KILOMETERS_AND_METERS)

	@Test
	fun `distance and bearing fit together`() {
		for (bearing in listOf(0.0, 45.0, 135.0, 271.0)) {
			val other = start.movedBy(1_500.0, bearing)
			assertEquals(1_500.0, start.distanceTo(other), 1.0)
			assertEquals(bearing.toFloat(), start.bearingTo(other), 0.1f)
		}
	}

	@Test
	fun `trail keeps the last minutes`() {
		val track = CompanionTrack()
		for (step in 0..200) {
			track.add(Report(start.movedBy(step * 100.0, 90.0).copy(time = step * 5_000L)))
		}
		val now = 200 * 5_000L
		val trail = track.trail(now).values.toList()
		assertEquals(40, trail.size)
		assertTrue(trail.zipWithNext().all { (a, b) -> a.time < b.time })
		assertEquals(199 * 5_000L, trail.last().time)
		assertTrue(track.trail(now + 10 * 60_000L).isEmpty())
	}

	@Test
	fun `late reports and standing leave no trail`() {
		val track = CompanionTrack()
		track.add(Report(start.copy(time = 10_000)))
		track.add(Report(start.movedBy(500.0, 0.0).copy(time = 5_000)))
		assertEquals(10_000, track.latest!!.position.time)
		repeat(20) { track.add(Report(start.copy(time = 11_000L + it))) }
		assertEquals(1, track.trail(12_000).size)
	}

	@Test
	fun `common destination is recognized`() {
		val home = DestinationMark.of(52.30012, 13.57001)
		assertTrue(home.isSamePlace(DestinationMark.of(52.3013, 13.5689)))
		assertFalse(home.isSamePlace(DestinationMark.of(52.31, 13.57)))
		assertTrue(DestinationMark(255, 0).isSamePlace(DestinationMark(0, 255)))
	}

	@Test
	fun `tells who is first`() {
		val place = DestinationMark.of(52.3, 13.57)
		assertEquals("Alex ist ca. 3 min vor dir am Ziel", texts.arrival("Alex", Arrival(600, place), Arrival(420, place)))
		assertEquals("Du bist ca. 2 min vor Alex am Ziel", texts.arrival("Alex", Arrival(600, place), Arrival(710, place)))
		assertEquals("Gleichzeitig am Ziel", texts.arrival("Alex", Arrival(600, place), Arrival(620, place)))
		assertNull(texts.arrival("Alex", Arrival(600, place), Arrival(420, DestinationMark.of(48.0, 11.0))))
		assertNull(texts.arrival("Alex", null, Arrival(420, place)))
	}

	@Test
	fun `arrows follow the rotation of the map`() {
		val east = start.movedBy(1_000.0, 90.0)
		val northUp = MapDirections(0, 200f)
		assertEquals(90f, northUp.directionTo(start, east)!!, 0.1f)
		// riding west with the map turned that way, east is behind
		val turned = MapDirections(1, 270f)
		assertEquals(180f, turned.directionTo(start, east)!!, 0.1f)
		// never moved yet
		assertNull(MapDirections(1, null).directionTo(start, east))
		// without any help of OsmAnd as the rider sees it
		assertEquals(180f, MapDirections(null, 270f).directionTo(start, east)!!, 0.1f)
	}

	@Test
	fun `arrows match what is drawn on the map`() {
		for (top in 0 until 360 step 15) for (bearing in 0 until 360 step 15) {
			val other = start.movedBy(800.0, bearing.toDouble())
			val onScreen = normalizeDegrees((bearing - top).toFloat())
			fun check(directions: MapDirections) {
				val difference = normalizeDegrees(directions.directionTo(start, other)!! - onScreen + 180f) - 180f
				assertEquals("top $top, bearing $bearing", 0f, difference, 0.5f)
			}
			check(MapDirections(1, top.toFloat())) // riding
			check(MapDirections(1, 77f, top.toFloat())) // standing, the GPS still turns the map
			check(MapDirections(3, 77f, 88f, normalizeDegrees(-top.toFloat()))) // turned by hand
			check(MapDirections(3, 77f, 88f, -top.toFloat()))
			check(MapDirections(1, null, null, -top.toFloat())) // before the first movement
		}
	}

	@Test
	fun `arrows ignore the direction of travel while north is up`() {
		val west = start.movedBy(1_000.0, 270.0)
		assertEquals(270f, MapDirections(0, 200f, 90f, 45f).directionTo(start, west)!!, 0.1f)
		assertEquals(270f, MapDirections(0, null).directionTo(start, west)!!, 0.1f)
		// OsmAnd has not told the angle yet
		assertEquals(180f, MapDirections(3, 90f).directionTo(start, west)!!, 0.1f)
	}

	@Test
	fun `texts are short`() {
		assertEquals("350 m", texts.distance(347.0))
		assertEquals("1,2 km", texts.distance(1_234.0))
		assertEquals("12 km", texts.distance(12_345.0))
		assertEquals("jetzt", texts.age(9_000))
		assertEquals("vor 40 s", texts.age(47_000))
		assertEquals("vor 2 min", texts.age(150_000))
	}

	@Test
	fun `fields for the map show what is known`() {
		val now = 1_000_000L
		val place = DestinationMark.of(47.5, 11.1)
		val companion = start.movedBy(1_234.0, 90.0).copy(speed = 23.6f, time = now - 5_000)
		val scene = Scene("Alex", Report(companion, Arrival(420, place)), emptyMap(), start, null, now)
		fun fields(scene: Scene) = CompanionWidget.entries.map { it.content(scene, texts).run { "$value/$note" } }

		assertEquals(listOf("da/Alex", "1,2 km/jetzt", "SOS/antippen", "–/antippen", "85/km/h", "jetzt/Alex", "–/Alex"), fields(scene))

		// the speed of an old report would be misleading
		val later = Scene("Alex", scene.companion, emptyMap(), start, null, now + 120_000)
		assertEquals(listOf("da/Alex", "1,2 km/vor 2 min", "SOS/antippen", "–/antippen", "–/vor 2 min", "vor 2 min/Alex", "–/Alex"), fields(later))

		val waiting = Scene("Alex", null, emptyMap(), start, null, now)
		assertEquals(List(2) { "–/wartet" } + "SOS/antippen" + "–/antippen" + List(3) { "–/wartet" }, fields(waiting))

		fun sosText(sos: Sos) = CompanionWidget.SOS.content(Scene("Alex", null, emptyMap(), start, null, now, sos), texts).note
		assertEquals("wird gesendet", sosText(Sos(own = true)))
		assertEquals("angekommen", sosText(Sos(own = true, isReceived = true)))
		assertEquals("Alex", sosText(Sos(own = true, isReceived = true, companion = true)))
	}

	@Test
	fun `field for the last report tells when the contact is lost`() {
		val now = 1_000_000L
		val report = Report(start.copy(time = now - 200_000))
		fun field(lostMinutes: Int?) = CompanionWidget.AGE
			.content(Scene("Alex", report, emptyMap(), start, null, now, lostMinutes = lostMinutes), texts).run { "$value/$note" }
		assertEquals("vor 3 min/Alex", field(null))
		assertEquals("3 min/kein Kontakt", field(3))
	}

	@Test
	fun `the other one of two is always reachable by route`() {
		val now = 1_000_000L
		val report = Report(start.copy(time = now - 2_000))
		fun routes(report: Report?) = Convoy(listOf(Scene("Alex", report, emptyMap(), start, null, now))).run { routes.map { it.name } to callers }
		assertEquals(Pair(listOf("Alex"), emptyList<Scene>()), routes(report)) // nobody calls, so the SOS window has none
		assertEquals(emptyList<String>(), routes(null).first)
	}

	@Test
	fun `overview shows the most important first`() {
		val now = 1_000_000_000L
		val report = Report(start.movedBy(900.0, 0.0).copy(time = now - 2_000))
		val sent = MessageState(sent = QuickMessage.OK, sentTime = now - 1_000)
		val received = MessageState(QuickMessage.FUEL, now - 60_000)
		fun field(sos: Sos = Sos(), lostMinutes: Int? = null, messages: MessageState = MessageState()) = CompanionWidget.OVERVIEW
			.content(Scene("Alex", report, emptyMap(), start, null, now, sos, messages, lostMinutes = lostMinutes), texts)
			.run { "$value/$note" }

		assertEquals("SOS/Alex · 900 m", field(Sos(companion = true), 4, received))
		assertEquals("SOS/angekommen", field(Sos(own = true, isReceived = true), 4, received))
		assertEquals("SOS/Alex · 900 m", field(Sos(own = true, companion = true), 4, received))
		assertEquals("fehlt/Alex · 4 min", field(Sos(companion = true, isDismissed = true), 4, received))
		assertEquals("SOS/Alex", field(Sos(companion = true, isDismissed = true), null, received))
		assertEquals("Tanken/Alex · vor 1 min", field(messages = received))
		assertEquals("OK/wird gesendet", field(messages = sent))
		assertEquals("da/Alex", field()) // the other field shows the distance
		fun calm(report: Report?, later: Long, silence: Long? = later) = CompanionWidget.OVERVIEW
			.content(Scene("Alex", report, emptyMap(), start, null, now + later, silence = silence), texts).run { "$value/$note" }
		assertEquals("2 min/still", calm(report, 120_000))
		assertEquals("da/Alex", calm(report, 300_000, silence = 5_000)) // without GPS the position gets old, but there is contact
		assertEquals("–/wartet", calm(null, 0))
	}
	@Test
	fun `warns once when the riders lose each other`() {
		val guard = DistanceGuard()
		fun warnings(limit: Int, vararg distances: Int) = distances.map { guard.isLosing(it.toDouble(), limit) }
		// far apart from the start is no news
		assertEquals(listOf(false, false), warnings(2_000, 300_000, 5_000))
		assertEquals(listOf(false, false, true, false), warnings(2_000, 100, 1_900, 2_100, 5_000))
		// waving around the limit does not annoy
		assertEquals(listOf(false, false, false, true), warnings(2_000, 1_900, 2_100, 1_500, 2_100))
		assertEquals(listOf(false, false), warnings(0, 100, 50_000))
	}

	@Test
	fun `OsmAnd can tell the fields apart`() {
		val ids = CompanionWidget.entries.map { it.id }
		assertEquals(ids, ids.filter { id -> ids.count { id.startsWith(it) } == 1 })
	}

	@Test
	fun `map updates slow down when needed`() {
		val pace = UpdatePace()
		assertEquals(3_000, pace.interval(3_000, true, null, false, 0))
		assertEquals(6_000, pace.interval(3_000, true, true, true, 0))
		assertEquals(10_000, pace.interval(3_000, true, true, false, 2))
		assertEquals(6_000, pace.interval(3_000, true, false, false, 0))
		assertEquals(15_000, pace.interval(3_000, false, true, false, 0))
		repeat(10) { pace.onUpdated(400) }
		assertEquals(6_000, pace.interval(3_000, true, true, false, 0))
		repeat(20) { pace.onUpdated(10) }
		assertEquals(3_000, pace.interval(3_000, true, true, false, 0))
		// a longer pause set by the rider is never shortened
		assertEquals(30_000, pace.interval(30_000, true, true, false, 0))
		assertEquals(30_000, pace.interval(30_000, false, true, false, 2))
	}
}
