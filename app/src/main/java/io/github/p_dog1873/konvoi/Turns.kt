// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * How often everybody in a group sends by radio. Fast ones need other radio settings, which reach
 * less far, but keep the group out of the way of the public mesh.
 */
enum class RadioBeat(val seconds: Int, val radio: LoraSettings) {
	SLOW(30, LoraSettings.EUROPE),
	NORMAL(20, LoraSettings.EUROPE),
	FAST(10, LoraSettings(869_525, 125_000, 8, 5));

	companion object {
		fun of(seconds: Int): RadioBeat? = entries.find { it.seconds == seconds }
	}
}

/**
 * Gives every rider of a group a turn of their own, so that they do not talk over each other. The
 * turns follow from the time of day alone, nobody has to hear the others for that. All times are in
 * milliseconds.
 *
 * @param beat time until everybody had a turn once
 * @param size riders in the room
 * @param airtime of one packet, it is placed in the middle of the turn because no clock is perfect
 */
class Turns(private val beat: Long, size: Int, private val airtime: Long) {

	private val length = beat / size

	/** Time until the rider with [number] may send next, never 0. */
	fun untilNext(number: Int, now: Long): Long = beat - Math.floorMod(now - start(number), beat)

	/** How far a packet of the rider with [number] that arrived just now was away from its turn. */
	fun deviation(number: Int, now: Long): Long =
		Math.floorMod(now - start(number) - airtime + beat / 2, beat) - beat / 2

	private fun start(number: Int): Long = number * length + (length - airtime) / 2
}
