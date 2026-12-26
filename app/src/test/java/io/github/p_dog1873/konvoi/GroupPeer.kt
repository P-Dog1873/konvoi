// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Random

/**
 * Three riders who join the room of a phone over the real servers and ride along afterwards. It
 * runs only if KONVOI_GROUP names a file with the shared password. The phone has to open and close
 * the room and start the ride. In the end Max calls for help for a while, then Eva leaves.
 */
class GroupPeer {

	private class Phone(private val key: ByteArray, name: String, look: Look) {
		private val me = Room.Member(Random().nextInt(), name, look)
		private var stamp = 0
		val talk = RoomTalk.join(key, me, ::nextStamp, ::store)
		private var packets: GroupPackets? = null
		var riders: Riders? = null
		var received = 0

		private val connections = InternetServers.PUBLIC_SERVERS.map { server ->
			MqttConnection(server, InternetLink.topicOf(key), object : MqttConnection.Listener {
				override fun onConnectionChanged() = Unit
				override fun onPacket(packet: ByteArray) = receive(packet, System.currentTimeMillis())
			}).also { it.open() }
		}

		@Synchronized
		private fun receive(packet: ByteArray, now: Long) {
			talk.onPacket(packet, now, now)
			val arrived = packets?.unpack(packet, now)?.takeIf { it.isNew } ?: return
			val rider = riders!![arrived.number] ?: return
			if (arrived.number == 0) {
				received++
			}
			rider.onReport(arrived.report, now)
			rider.messages.onReport(arrived.report, now)?.let { println("${me.name} got $it from ${rider.name}") }
			val old = rider.sos
			rider.sos = old.after(arrived.report)
			if (old.companion != rider.sos.companion) println("${me.name}: SOS of ${rider.name} ${rider.sos.companion}")
		}

		@Synchronized
		fun send(distance: Double, isLeaving: Boolean) {
			val now = System.currentTimeMillis()
			if (packets == null || talk.state != RoomTalk.State.DONE) {
				connections.forEach { it.send(talk.nextPacket(now, now)) }
			}
			val center = riders?.get(0)?.place ?: return
			val place = center.movedBy(distance, now / 1000 % 360 * 3.0).copy(speed = 14f, bearing = 90f, time = now)
			val packet = packets!!.pack(riders!!.complete(Report(place, battery = 70, isLeaving = isLeaving), now), now)
			connections.forEach { it.send(packet) }
		}

		@Synchronized
		fun call(isOn: Boolean) = riders!!.all.forEach { it.sos = if (isOn) it.sos.called() else it.sos.ended() }

		fun close() = connections.forEach { it.close() }

		private fun nextStamp(now: Long): Int = maxOf(stamp + 1, (now / 1000).toInt()).also { stamp = it }

		private fun store(room: Room, number: Int) {
			packets = GroupPackets(key, room.id, number, ::nextStamp)
			riders = Riders(room.members.mapIndexed { index, member -> Rider(member.name, member.look, index) }.filter { it.number != number }, true)
			println("${me.name} stored the room")
		}
	}

	@Test
	fun ride() {
		val file = System.getenv("KONVOI_GROUP")
		assumeTrue(file != null)
		val key = Room.keyOf(ReportCodec.keyFromPassword(File(file!!).readText().trim()))
		val looks = listOf(Look(PinColor.VIOLET), Look(PinColor.TEAL, PinSymbol.HELMET), Look(PinColor.ORANGE, PinSymbol.LETTER))
		val phones = listOf("Max", "Tom", "Eva").mapIndexed { index, name -> Phone(key, name, looks[index]) }
		val waiting = System.currentTimeMillis() + 90_000
		while (phones.any { it.received == 0 } && System.currentTimeMillis() < waiting) {
			phones.forEach { it.send(300.0, false) }
			Thread.sleep(2_000)
		}
		println("ride is on: ${phones.map { it.received }}")
		for (step in 0 until 32) {
			if (step == 12) phones[0].call(true)
			if (step == 22) phones[0].call(false)
			phones.forEachIndexed { index, phone -> if (index < 2 || step < 27) phone.send(300.0 * (index + 1), index == 2 && step >= 25) }
			Thread.sleep(2_000)
		}
		phones.forEach { it.close() }
		println("received from the phone: ${phones.map { it.received }}")
		assertTrue(phones.all { it.received > 5 })
	}
}
