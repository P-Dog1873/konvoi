// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A message of this rider and where it was sent. */
data class GpxMark(val text: String, val latitude: Double, val longitude: Double, val time: Long)

/** @property isStart begins a new part of the track, without a line from the point before */
data class GpxPoint(val latitude: Double, val longitude: Double, val time: Long, val isStart: Boolean)

/**
 * GPX file that grows during a ride. It is complete after every change, so it can be read even if the
 * phone goes off without a warning. Adding points only touches the end of the file.
 *
 * @param input and [output] belong to the same open file
 */
class GpxFile(private val input: FileChannel, private val output: FileChannel) {

	/** Whether Konvoi can add something: the file is empty or still as Konvoi has left it. */
	fun isUsable(): Boolean {
		val size = input.size()
		return size == 0L || size >= HEAD.length + END.length && read(0, HEAD.length) == HEAD && endsWith(END)
	}

	/** Waypoints have to come before the track. */
	fun addMarks(marks: List<GpxMark>) {
		create()
		val old = ByteArray(Math.toIntExact(input.size())).also { read(0, it) }.toString(Charsets.UTF_8)
		val place = old.indexOf(TRACK).takeIf { it >= 0 } ?: (old.length - END.length)
		val start = old.substring(0, place).toByteArray().size.toLong()
		write(start, marks.joinToString("") { describe(it) } + old.substring(place))
	}

	fun addPoints(points: List<GpxPoint>, title: String) {
		create()
		var isOpen = endsWith(TRACK_END)
		val place = input.size() - (if (isOpen) TRACK_END else END).length
		val text = StringBuilder()
		for (point in points) {
			if (!isOpen) {
				text.append("$TRACK\n<name>${escape(title)}</name>\n<trkseg>\n")
				isOpen = true
			} else if (point.isStart) {
				text.append("</trkseg>\n<trkseg>\n")
			}
			text.append("<trkpt ${place(point.latitude, point.longitude)}><time>${time(point.time)}</time></trkpt>\n")
		}
		write(place, text.append(TRACK_END).toString())
	}

	private fun create() {
		if (input.size() == 0L) {
			write(0, HEAD + END)
		}
	}

	private fun describe(mark: GpxMark) =
		"<wpt ${place(mark.latitude, mark.longitude)}><time>${time(mark.time)}</time><name>${escape(mark.text)}</name></wpt>\n"

	private fun place(latitude: Double, longitude: Double) = String.format(Locale.ROOT, "lat=\"%.6f\" lon=\"%.6f\"", latitude, longitude)

	private fun time(time: Long): String = Instant.ofEpochMilli(time).truncatedTo(ChronoUnit.SECONDS).toString()

	private fun escape(text: String) =
		text.filterNot { it.isISOControl() }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

	private fun endsWith(end: String): Boolean {
		val start = input.size() - end.length
		return start >= 0 && read(start, end.length) == end
	}

	private fun read(start: Long, length: Int): String = ByteArray(length).also { read(start, it) }.toString(Charsets.UTF_8)

	private fun read(start: Long, bytes: ByteArray) {
		val buffer = ByteBuffer.wrap(bytes)
		while (buffer.hasRemaining()) {
			if (input.read(buffer, start + buffer.position()) < 0) {
				throw IOException("file got shorter")
			}
		}
	}

	private fun write(start: Long, text: String) {
		val buffer = ByteBuffer.wrap(text.toByteArray())
		while (buffer.hasRemaining()) {
			output.write(buffer, start + buffer.position())
		}
	}

	private companion object {
		const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
				"<gpx version=\"1.1\" creator=\"Konvoi\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n"
		const val TRACK = "<trk>"
		const val END = "</gpx>\n"
		const val TRACK_END = "</trkseg>\n</trk>\n$END"
	}
}

/** Picks the positions worth a point on the track, so that a break does not fill the file. */
class TrackPicker {

	private var last: Position? = null

	/** Null if nothing has changed since the last point. */
	fun pick(position: Position): GpxPoint? {
		val last = last
		val pause = if (last == null) 0 else position.time - last.time
		val isStart = last == null || pause !in 0..LONGEST_PAUSE
		if (last != null && !isStart && pause < STANDING_EVERY && last.distanceTo(position) < MIN_DISTANCE) {
			return null
		}
		this.last = position
		return GpxPoint(position.latitude, position.longitude, position.time, isStart)
	}

	fun reset() {
		last = null
	}

	private companion object {
		const val MIN_DISTANCE = 5.0 // meters
		const val STANDING_EVERY = 60_000L
		const val LONGEST_PAUSE = 5 * 60_000L
	}
}
