// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.abs

/** Turns reports into packets and back, for two riders or for a group. */
interface Packets {

	/**
	 * @property number of the sender, see [Rider.number]
	 * @property isNew false if the same or a later packet of the sender came before
	 */
	class Arrived(val number: Int, val report: Report, val isNew: Boolean)

	fun pack(own: Report, now: Long): ByteArray

	/** Returns null for own, foreign and damaged packets. */
	fun unpack(packet: ByteArray, now: Long): Arrived?
}

/** For two riders. Several ways to the same companion have to share the [filter]. */
class PairPackets(
	key: ByteArray,
	senderId: Int,
	private val nextStamp: (Long) -> Int,
	private val filter: StampFilter
) : Packets {

	private val codec = ReportCodec(key, senderId)

	override fun pack(own: Report, now: Long): ByteArray = codec.encode(own, nextStamp(now), now)

	override fun unpack(packet: ByteArray, now: Long): Packets.Arrived? {
		val received = codec.decode(packet, now) ?: return null
		return Packets.Arrived(0, received.report, filter.isNew(received.sender, received.stamp, now))
	}
}

/** For the riders of a closed [Room]. */
class GroupPackets(key: ByteArray, roomId: Int, ownNumber: Int, private val nextStamp: (Long) -> Int) : Packets {

	private val codec = GroupCodec(key, roomId, ownNumber)
	private val filter = GroupStampFilter()
	private var otherRoomTime: Long? = null

	override fun pack(own: Report, now: Long): ByteArray = codec.encode(own, nextStamp(now), now)

	override fun unpack(packet: ByteArray, now: Long): Packets.Arrived? {
		val received = codec.decode(packet, now)
		if (received == null) {
			val stamp = codec.stampFromOtherRoom(packet)
			if (stamp != null && abs(now / 1000 - stamp) < PROBLEM_DURATION / 1000) {
				otherRoomTime = now
			}
			return null
		}
		return Packets.Arrived(received.number, received.report, filter.isNew(received.number, received.stamp, now))
	}

	/** Why packets with the right password were dropped lately, null if everything is fine. */
	fun problem(now: Long): StampFilter.Problem? = when {
		otherRoomTime?.let { now - it < PROBLEM_DURATION } ?: false -> StampFilter.Problem.OTHER_ROOM
		filter.hasWrongClock(now) -> StampFilter.Problem.CLOCK
		else -> null
	}

	private companion object {
		const val PROBLEM_DURATION = 3 * 60_000L
	}
}
