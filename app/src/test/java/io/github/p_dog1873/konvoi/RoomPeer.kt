// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Random

/**
 * Gathers a group over the real servers. It runs only if KONVOI_ROOM names a file with the shared
 * password. Three riders join the room of a phone. If KONVOI_ROOM_HOST has a number, a fourth
 * one opens the room and closes it with that many riders. So 4 needs no phone, and 5 waits for one.
 */
class RoomPeer {

	private class Phone(key: ByteArray, name: String, look: Look, isHost: Boolean) {
		private val me = Room.Member(Random().nextInt(), name, look)
		private var stamp = 0
		var stored: Room? = null
		val talk = if (isHost) RoomTalk.open(key, me, Room(Random().nextInt(), listOf(me)), ::nextStamp, ::store)
		else RoomTalk.join(key, me, ::nextStamp, ::store)

		private val connections = InternetServers.PUBLIC_SERVERS.map { server ->
			MqttConnection(server, InternetLink.topicOf(key), object : MqttConnection.Listener {
				override fun onConnectionChanged() = Unit
				override fun onPacket(packet: ByteArray) {
					synchronized(talk) { talk.onPacket(packet, System.currentTimeMillis(), clock()) }
				}
			}).also { it.open() }
		}

		fun send() {
			val packet = synchronized(talk) { talk.nextPacket(System.currentTimeMillis(), clock()) }
			connections.forEach { it.send(packet) }
		}

		fun close() = connections.forEach { it.close() }

		private fun nextStamp(now: Long): Int = maxOf(stamp + 1, (now / 1000).toInt()).also { stamp = it }

		private fun store(room: Room, number: Int) {
			stored = room
			println("${room.members[number].name} stored the room as number $number")
		}

		private fun clock() = System.nanoTime() / 1_000_000
	}

	@Test
	fun gather() {
		val file = System.getenv("KONVOI_ROOM")
		assumeTrue(file != null)
		val key = Room.keyOf(ReportCodec.keyFromPassword(File(file!!).readText().trim()))
		val size = System.getenv("KONVOI_ROOM_HOST")?.toInt()
		val host = if (size != null) Phone(key, "Florian", Look(), true) else null
		val guests = listOf("Max", "Tom", "Eva").mapIndexed { index, name -> Phone(key, name, Look.of(index + 6)!!, false) }
		val phones = listOfNotNull(host) + guests
		val start = System.currentTimeMillis()
		var states = ""
		while (System.currentTimeMillis() - start < 55_000 && phones.any { it.talk.state != RoomTalk.State.DONE }) {
			phones.forEach { it.send() }
			if (host != null && host.talk.room!!.members.size == size) {
				synchronized(host.talk) { host.talk.close() }
			}
			Thread.sleep(RoomTalk.PAUSE)
			val new = phones.joinToString { it.talk.state.name }
			if (new != states) {
				states = new
				println("after ${(System.currentTimeMillis() - start) / 1000} s: $states")
			}
		}
		phones.forEach { it.close() }
		assertEquals(phones.map { RoomTalk.State.DONE }, phones.map { it.talk.state })
		assertEquals(1, phones.map { phone -> phone.stored!!.members.map { it.sender } }.distinct().size)
	}
}
