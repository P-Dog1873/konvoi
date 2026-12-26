// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** News of a phone while the group gathers, see [RoomTalk]. */
sealed interface RoomNews

/**
 * What a group agreed on before the ride. Whoever opened the room is the first of the [members],
 * the place in the list is the number of a rider on air. Nothing changes once the room is closed.
 *
 * @property id random number that tells the rooms of the same riders apart
 * @property link way the group uses for the ride
 * @property beatSeconds pause between two radio packets of a rider
 * @property relays whether everybody passes on what they hear by radio
 */
data class Room(
	val id: Int,
	val members: List<Member>,
	val isClosed: Boolean = false,
	val link: LinkType = LinkType.INTERNET,
	val beatSeconds: Int = DEFAULT_BEAT,
	val relays: Boolean = false
) : RoomNews {

	/**
	 * @property sender see [Preferences.senderId]
	 * @property hasStored the phone of this rider has the closed room
	 */
	data class Member(val sender: Int, val name: String, val look: Look, val hasStored: Boolean = false)

	val isFull: Boolean
		get() = members.size >= MAX_SIZE

	/** Riders whose phone does not have the closed room yet. */
	val missing: List<Member>
		get() = members.filter { !it.hasStored }

	/** Number of a rider, null if they are not in the room. */
	fun numberOf(sender: Int): Int? = members.indexOfFirst { it.sender == sender }.takeIf { it >= 0 }

	/** The first two riders nobody could tell apart on the map, null if everybody looks different. */
	fun lookalikes(): Pair<Member, Member>? {
		for ((index, first) in members.withIndex()) {
			members.drop(index + 1).find { isAlike(first, it) }?.let { return first to it }
		}
		return null
	}

	private fun isAlike(first: Member, second: Member) =
		first.look == second.look && (first.look.symbol != PinSymbol.LETTER || initial(first) == initial(second))

	private fun initial(member: Member) = member.name.trim().take(1).uppercase(Locale.ROOT)

	companion object {
		const val MAX_SIZE = 5
		const val MIN_SIZE = 2
		const val DEFAULT_BEAT = 20

		/**
		 * Groups have a key of their own that follows from the one of the shared password. So they
		 * also meet at another place, and older versions never hear them.
		 */
		fun keyOf(key: ByteArray): ByteArray =
			Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal("group/1".toByteArray())
	}
}

/**
 * Somebody wants to get into a room.
 *
 * @property storedRoom id of the closed room this phone has stored, 0 for none
 * @property isLeaving changed their mind
 */
data class RoomRequest(val name: String, val look: Look, val storedRoom: Int = 0, val isLeaving: Boolean = false) : RoomNews

/** A closed [room] as this phone keeps it, with everything needed to ride without the others. */
class StoredRoom(val room: Room, val ownNumber: Int, val key: ByteArray)
