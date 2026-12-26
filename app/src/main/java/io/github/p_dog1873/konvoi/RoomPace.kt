// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Timing while a group gathers by radio. There are no turns yet, so only the phone that opened the
 * room talks on its own. The others answer one after the other as soon as they have heard it. All
 * times are in milliseconds.
 */
object RoomPace {

	private const val SHORTEST_PAUSE = 12_000L
	private const val LARGEST_SHARE = 0.09 // the law allows 10 %
	private const val FIRST_ANSWER = 300L
	private const val ANSWER = 1_000L

	/** Turns for phones that have no number yet. */
	const val NEWCOMER_TURNS = 3

	/** @param airtime of the packet that was just sent */
	fun pauseAfter(airtime: Long): Long = maxOf(SHORTEST_PAUSE, (airtime / LARGEST_SHARE).toLong())

	/**
	 * @param number of the phone in the room, null if it is not in there yet
	 * @param newcomerTurn a random one below [NEWCOMER_TURNS]
	 */
	fun answerDelay(number: Int?, newcomerTurn: Int): Long =
		FIRST_ANSWER + ANSWER * (if (number != null) number - 1 else Room.MAX_SIZE - 1 + newcomerTurn)
}
