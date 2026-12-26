// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Brings a group together before the ride. One phone opens the room and repeats all the time who is
 * in it, the others repeat that they want to get in. So lost packets do no harm, and nobody has to
 * do anything in a certain order.
 *
 * A parameter called clock is the time since the phone started, now is the time of day. Both are in
 * milliseconds.
 *
 * @param nextStamp see [Preferences.nextStamp]
 * @param store keeps the closed room and returns only after that, because the others rely on it
 */
class RoomTalk private constructor(
	key: ByteArray,
	private var me: Room.Member,
	private val nextStamp: (Long) -> Int,
	private val store: (Room, Int) -> Unit,
	opened: Room?
) {

	enum class State {
		/** This phone opened the room. */
		OPEN,

		/** This phone closed the room, but not everybody has it yet. */
		CLOSING,

		/** No room is in sight. */
		SEARCHING,

		/** There is a room, but it does not know of this phone yet. */
		ASKING,
		FULL,

		/** In the room, which is not closed yet. */
		WAITING,

		/** The room was closed without this rider. */
		MISSED,

		/** This phone has the closed room, but the others do not know that yet. */
		STORED,
		DONE
	}

	private val codec = RoomCodec(key, me.sender)
	private val filter = GroupStampFilter()
	private val heard = HashMap<Int, Long>()
	private var rivalClock: Long? = null

	val isHost = opened != null

	val sender = me.sender

	/** The room this phone opened or found, null if there is none. */
	var room: Room? = opened
		private set

	val state: State
		get() {
			val room = room ?: return State.SEARCHING
			val self = room.numberOf(me.sender)?.let { room.members[it] }
			return when {
				isHost -> if (!room.isClosed) State.OPEN else if (room.missing.isEmpty()) State.DONE else State.CLOSING
				self == null -> if (room.isClosed) State.MISSED else if (room.isFull) State.FULL else State.ASKING
				!room.isClosed -> State.WAITING
				self.hasStored -> State.DONE
				else -> State.STORED
			}
		}

	val canClose: Boolean
		get() = isHost && room?.let { !it.isClosed && it.members.size >= Room.MIN_SIZE } ?: false

	/** Somebody else opened a room as well, so the riders would end up in different ones. */
	fun hasRival(clock: Long): Boolean = isHost && rivalClock?.let { clock - it < MAX_SILENCE } ?: false

	fun hasWrongClock(now: Long): Boolean = filter.hasWrongClock(now)

	/** Number of this phone in the room, null if it is not in there. */
	val ownNumber: Int?
		get() = room?.numberOf(me.sender)

	/** The packet to send now. Call it every [PAUSE], by radio as often as [RoomPace] tells. */
	fun nextPacket(now: Long, clock: Long): ByteArray {
		forgetSilent(clock)
		val room = room
		return pack(if (isHost && room != null) room else request(), now)
	}

	/** The packet to send when the rider gives up, null if nobody has to know. */
	fun farewell(now: Long): ByteArray? =
		if (isHost || room == null || room?.isClosed == true) null else pack(request().copy(isLeaving = true), now)

	/** Returns true if the phone that opened the room waits for an answer, see [RoomPace]. */
	fun onPacket(packet: ByteArray, now: Long, clock: Long): Boolean {
		val received = codec.decode(packet) ?: return false
		if (!filter.isNew(received.sender, received.stamp, now)) {
			return false
		}
		when (val news = received.news) {
			is Room -> if (isHost) onRival(news, clock) else onRoom(news, clock)
			is RoomRequest -> if (isHost) onRequest(received.sender, news, clock)
		}
		return !isHost && received.news is Room && state in WANTS_ANSWER
	}

	/** From now on nobody gets in or out. */
	fun close() {
		if (canClose) {
			keep(room!!.let { it.copy(isClosed = true, members = listOf(it.members[0].copy(hasStored = true)) + it.members.drop(1)) })
		}
	}

	/** The rider chose another name or look. Once the room is closed that is too late. */
	fun change(name: String, look: Look) {
		me = me.copy(name = name, look = look)
		val room = room
		if (isHost && room != null && !room.isClosed) {
			this.room = room.copy(members = room.members.replaced(0, me))
		}
	}

	/** The app was in the background for a while and could not hear anybody. */
	fun resume(clock: Long) {
		heard.keys.toList().forEach { heard[it] = clock }
	}

	private fun request() = RoomRequest(me.name, me.look, room?.takeIf { state == State.STORED || state == State.DONE }?.id ?: 0)

	private fun pack(news: RoomNews, now: Long) = codec.encode(news, nextStamp(now))

	private fun onRival(other: Room, clock: Long) {
		if (!other.isClosed && room?.isClosed == false) {
			rivalClock = clock
		}
	}

	private fun onRequest(sender: Int, request: RoomRequest, clock: Long) {
		val room = room ?: return
		val number = room.numberOf(sender)
		if (room.isClosed) {
			if (number != null && request.storedRoom == room.id && !room.members[number].hasStored) {
				keep(room.copy(members = room.members.replaced(number, room.members[number].copy(hasStored = true))))
			}
			return
		}
		heard[sender] = clock
		val member = Room.Member(sender, request.name, request.look)
		this.room = when {
			request.isLeaving -> room.copy(members = room.members.filter { it.sender != sender })
			number != null -> room.copy(members = room.members.replaced(number, member))
			room.isFull -> room
			else -> room.copy(members = room.members + member)
		}
	}

	private fun onRoom(news: Room, clock: Long) {
		val current = room
		if (current != null && current.id != news.id && (news.isClosed || !current.isClosed)) {
			return // the first one counts as long as it is there, but an open room beats a closed one
		}
		if (current != null && current.id == news.id && current.isClosed && !news.isClosed) {
			return // an old packet that took the longer way
		}
		heard[ROOM] = clock
		if (news.isClosed && news.numberOf(me.sender) != null && current?.let { it.id == news.id && it.isClosed } != true) {
			keep(news)
		} else {
			room = news
		}
	}

	private fun keep(room: Room) {
		store(room, room.numberOf(me.sender)!!)
		this.room = room
	}

	/** Whoever went away without a word makes room for others. They get in again on their own. */
	private fun forgetSilent(clock: Long) {
		val room = room ?: return
		fun isSilent(sender: Int) = heard[sender]?.let { clock - it > MAX_SILENCE } ?: false
		if (room.isClosed && (isHost || room.numberOf(me.sender) != null)) {
			return
		}
		if (isHost) {
			this.room = room.copy(members = room.members.filterNot { isSilent(it.sender) })
		} else if (isSilent(ROOM)) {
			this.room = null
		}
	}

	private fun List<Room.Member>.replaced(index: Int, member: Room.Member) = toMutableList().also { it[index] = member }

	companion object {
		const val PAUSE = 2_000L
		private const val MAX_SILENCE = 60_000L // by radio a phone is heard every 12 seconds at best
		private val WANTS_ANSWER = listOf(State.ASKING, State.FULL, State.WAITING, State.STORED)
		private const val ROOM = 0 // key for the room itself, a guest listens to nobody else

		/** Opens a new room, or goes on with a closed one that has not reached everybody yet. */
		fun open(key: ByteArray, me: Room.Member, room: Room, nextStamp: (Long) -> Int, store: (Room, Int) -> Unit) =
			RoomTalk(key, me, nextStamp, store, room)

		fun join(key: ByteArray, me: Room.Member, nextStamp: (Long) -> Int, store: (Room, Int) -> Unit) =
			RoomTalk(key, me, nextStamp, store, null)
	}
}
