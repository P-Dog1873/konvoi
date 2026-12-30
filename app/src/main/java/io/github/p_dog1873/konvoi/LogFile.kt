// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.TreeMap

/** Text file with one line for each event. It drops its oldest lines when it gets longer than [limit] bytes. */
class LogFile(private val file: File, private val limit: Int = LIMIT, private val zone: ZoneId = ZoneId.systemDefault()) {

	private val counts = TreeMap<String, Int>()
	private val states = HashMap<String, String>()

	@Synchronized
	fun note(text: String, now: Long) {
		if (file.length() > limit) {
			shorten()
		}
		file.appendText("${TIME.format(Instant.ofEpochMilli(now).atZone(zone))} $text\n")
	}

	/** Notes the state of something only when it is another one than before. */
	@Synchronized
	fun change(what: String, state: String, now: Long) {
		if (states.put(what, state) != state) {
			note("$what: $state", now)
		}
	}

	/** Counts what happens too often for a line of its own until the next [summarize]. */
	@Synchronized
	fun count(what: String) {
		counts[what] = (counts[what] ?: 0) + 1
	}

	@Synchronized
	fun summarize(state: String, now: Long) {
		note((listOf(state) + counts.map { "${it.key} ${it.value}x" }).joinToString(", "), now)
		counts.clear()
	}

	private fun shorten() {
		val newest = file.readText().takeLast(limit / 2)
		file.writeText(newest.substring(newest.indexOf('\n') + 1))
	}

	private companion object {
		const val LIMIT = 500_000
		val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
	}
}
