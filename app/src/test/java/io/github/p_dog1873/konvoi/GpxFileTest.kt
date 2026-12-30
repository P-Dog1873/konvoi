// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.File
import java.io.RandomAccessFile
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element

class GpxFileTest {

	@get:Rule
	val folder = TemporaryFolder()

	private val file by lazy { File(folder.root, "day.gpx") }

	/** Opens the file anew each time, as the recorder does. */
	private fun <T> edit(action: GpxFile.() -> T): T =
		RandomAccessFile(file, "rw").use { GpxFile(it.channel, it.channel).action() }

	private fun mark(text: String, time: Long = 0) = GpxMark(text, -25.5, 20.25, time)

	private fun point(number: Int, isStart: Boolean = false) = GpxPoint(-25.0 + number / 1000.0, 20.0, number * 3_000L, isStart)

	private fun read(): Element = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement

	private fun Element.all(name: String): List<Element> = getElementsByTagName(name).let { list -> (0 until list.length).map { list.item(it) as Element } }

	private fun Element.children(): List<String> = (0 until childNodes.length).mapNotNull { (childNodes.item(it) as? Element)?.tagName }

	@Test
	fun `message has text, place and time`() {
		edit { addMarks(listOf(mark("Tier", 1_000_500))) }
		val mark = read().all("wpt").single()
		assertEquals("Tier", mark.all("name").single().textContent)
		assertEquals("1970-01-01T00:16:40Z", mark.all("time").single().textContent)
		assertEquals("-25.500000", mark.getAttribute("lat"))
		assertEquals("20.250000", mark.getAttribute("lon"))
	}

	@Test
	fun `file is complete after every step and keeps the order of GPX`() {
		edit { addPoints(listOf(point(0, true), point(1)), "Konvoi") }
		assertEquals(listOf("trk"), read().children())
		edit { addMarks(listOf(mark("Löwe 🦁"))) }
		assertEquals(listOf("wpt", "trk"), read().children())
		edit { addPoints(listOf(point(2)), "Konvoi") }
		edit { addMarks(listOf(mark("Tier"), mark("Wasser"))) }
		edit { addPoints(listOf(point(3)), "Konvoi") }
		val gpx = read()
		assertEquals(listOf("wpt", "wpt", "wpt", "trk"), gpx.children())
		assertEquals(listOf("Löwe 🦁", "Tier", "Wasser"), gpx.all("wpt").map { it.all("name").single().textContent })
		assertEquals(4, gpx.all("trkseg").single().all("trkpt").size)
	}

	@Test
	fun `track starts after messages`() {
		edit { addMarks(listOf(mark("Tier"))) }
		edit { addPoints(listOf(point(0)), "Konvoi") }
		assertEquals(listOf("wpt", "trk"), read().children())
	}

	@Test
	fun `next ride of the day is a part of its own`() {
		edit { addPoints(listOf(point(0, true), point(1)), "Konvoi") }
		edit { addPoints(listOf(point(2, true), point(3), point(4)), "Konvoi") }
		assertEquals(listOf(2, 3), read().all("trk").single().all("trkseg").map { it.all("trkpt").size })
	}

	@Test
	fun `text cannot break the file`() {
		edit { addMarks(listOf(mark("<trk> & \"</gpx>\""))) }
		edit { addPoints(listOf(point(0, true)), "a < b") }
		edit { addMarks(listOf(mark("Tier"))) }
		assertEquals(listOf("<trk> & \"</gpx>\"", "Tier"), read().all("wpt").map { it.all("name").single().textContent })
	}

	@Test
	fun `file changed by another app is left alone`() {
		assertTrue(edit { isUsable() })
		edit { addMarks(listOf(mark("Tier"))) }
		assertTrue(edit { isUsable() })
		val own = file.readText()
		file.writeText(own.dropLast(3))
		assertFalse(edit { isUsable() })
		file.writeText(own.replace("Konvoi", "Other"))
		assertFalse(edit { isUsable() })
	}

	@Test
	fun `break adds a point a minute only`() {
		val picker = TrackPicker()
		val start = Position(50.0, 8.0)
		val picked = (0..100).mapNotNull { picker.pick(start.copy(time = it * 3_000L)) }
		assertEquals(listOf(0L, 60_000L, 120_000L, 180_000L, 240_000L, 300_000L), picked.map { it.time })
		assertEquals(listOf(true, false, false, false, false, false), picked.map { it.isStart })
	}

	@Test
	fun `movement adds every position and a long gap no line`() {
		val picker = TrackPicker()
		val start = Position(50.0, 8.0)
		assertNotNull(picker.pick(start))
		assertFalse(picker.pick(start.movedBy(40.0, 90.0).copy(time = 3_000))!!.isStart)
		assertNull(picker.pick(start.movedBy(42.0, 90.0).copy(time = 6_000)))
		assertTrue(picker.pick(start.movedBy(9_000.0, 90.0).copy(time = 600_000))!!.isStart)
	}
}
