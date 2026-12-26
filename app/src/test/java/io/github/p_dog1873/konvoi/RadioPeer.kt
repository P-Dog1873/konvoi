// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Two riders who gather and ride by radio with two real boards, but without phones. KONVOI_RADIO
 * names a program that passes frames to and from a board, one hex line each, KONVOI_BOARDS the
 * boards, separated by commas. With a single board it only tries to send. If KONVOI_JOIN names a file
 * with the shared password, it joins the room of a phone instead, which has to open and close the
 * room, start the ride and end it. KONVOI_BEAT is the beat of the own room in seconds. A beat with
 * other radio settings changes the boards for the ride and changes them back at the end.
 * tools/radio-test starts all this on Windows.
 */
class RadioPeer {

	private val loop = Executors.newSingleThreadScheduledExecutor()
	private val password = System.getenv("KONVOI_JOIN")?.let { java.io.File(it).readText().trim() }
	private val key = Room.keyOf(password?.let { ReportCodec.keyFromPassword(it) } ?: ByteArray(32).also { java.security.SecureRandom().nextBytes(it) })
	private val beat = RadioBeat.of(System.getenv("KONVOI_BEAT")?.toInt() ?: 20)!!
	private val begin = System.currentTimeMillis()

	private fun log(text: String) = println("%6.1f s  %s".format(java.util.Locale.ROOT, (System.currentTimeMillis() - begin) / 1000.0, text))

	private fun after(delay: Long, action: () -> Unit): ScheduledFuture<*> = loop.schedule({
		try {
			action()
		} catch (e: Throwable) {
			log("FAILED $e ${e.stackTrace.take(4)}")
		}
	}, delay, TimeUnit.MILLISECONDS)

	private inner class Phone(val name: String, board: String, pin: String, isHost: Boolean) {
		private val me = Room.Member(Random.nextInt(), name, if (isHost) Look(PinColor.TEAL) else Look(PinColor.ORANGE))
		private var stamp = 0
		val talk = if (isHost) RoomTalk.open(key, me, Room(Random.nextInt(), listOf(me), link = LinkType.HELTEC, beat = this@RadioPeer.beat), ::nextStamp, ::store)
		else RoomTalk.join(key, me, ::nextStamp, ::store)

		val isRunning: Boolean
			get() = process.isAlive

		private val process = ProcessBuilder(System.getenv("KONVOI_RADIO"), board, "radio").start()
		private val input = process.outputStream.bufferedWriter()
		var radio: LoraSettings? = null
		private var asked = 0L
		val answers = ArrayList<Long>()
		var errors = 0
		var sent = 0
		var skipped = 0

		var packets: GroupPackets? = null
		var riders: Riders? = null
		private var number = 0
		private var turns: Turns? = null
		private var beat = RadioBeat.NORMAL
		private val plan by lazy { SendPlan(beat.seconds * 2_000L, { 0.0 }) { beat.seconds * 450L } }
		private var oldRadio: LoraSettings? = null
		private var place = Position(48.0, 11.0, 14f, 90f, 0)
		var isLeaving = false
		var received = 0
		val deviations = ArrayList<Long>()
		val signals = ArrayList<Pair<Int, Float>>()

		init {
			input.write(pin + "\n")
			input.flush()
			Thread { process.inputStream.bufferedReader().forEachLine { line -> after(0) { onLine(line) } } }.apply { isDaemon = true }.start()
			Thread { process.errorStream.bufferedReader().forEachLine { log("$name: $it") } }.apply { isDaemon = true }.start()
		}

		private fun onLine(line: String) {
			if (line == "OPEN") {
				write(MeshCoreFrame.appStart("Konvoi"))
				return
			}
			when (val frame = MeshCoreFrame.parse(line.chunked(2).map { it.toInt(16).toByte() }.toByteArray())) {
				is MeshCoreFrame.SelfInfo -> {
					if (radio != frame.radio) log("$name: board has ${frame.radio}")
					radio = frame.radio
				}
				is MeshCoreFrame.Ok, is MeshCoreFrame.Error -> {
					if (frame is MeshCoreFrame.Error) errors++
					answers.add(System.currentTimeMillis() - asked)
					asked = 0
				}
				is MeshCoreFrame.RawData -> onPacket(frame)
				else -> Unit
			}
		}

		private fun write(frame: ByteArray) {
			input.write(frame.joinToString("") { "%02X".format(it) } + "\n")
			input.flush()
		}

		fun send(payload: ByteArray): Long {
			if (asked != 0L) {
				skipped++
				return 500
			}
			asked = System.currentTimeMillis()
			sent++
			write(MeshCoreFrame.sendRawData(payload))
			return radio!!.airtimeMillis(payload.size + MeshCoreFrame.AIR_OVERHEAD)
		}

		fun callOut() {
			val now = System.currentTimeMillis()
			if (packets == null || talk.state != RoomTalk.State.DONE) {
				after(RoomPace.pauseAfter(send(talk.nextPacket(now, now)))) { callOut() }
			} else {
				send(talk.nextPacket(now, now))
			}
		}

		private fun onPacket(data: MeshCoreFrame.RawData) {
			val now = System.currentTimeMillis()
			val old = talk.state
			if (talk.onPacket(data.payload, now, now)) {
				after(RoomPace.answerDelay(talk.ownNumber, Random.nextInt(RoomPace.NEWCOMER_TURNS))) { send(talk.nextPacket(System.currentTimeMillis(), System.currentTimeMillis())) }
			}
			if (talk.state != old) log("$name: $old -> ${talk.state}, ${data.rssi} dBm")
			val arrived = packets?.unpack(data.payload, now)?.takeIf { it.isNew } ?: return
			val rider = riders!![arrived.number] ?: return
			received++
			signals.add(data.rssi to data.snr)
			turns?.let { deviations.add(it.deviation(arrived.number, now)) }
			if (rider.onReport(arrived.report, now)) log("$name: ${rider.name} ended the ride")
			val sos = rider.sos
			rider.sos = sos.after(arrived.report)
			if (password != null) log("$name: got a report, ${data.rssi} dBm, ${turns?.deviation(arrived.number, now)} ms off")
			rider.messages.onReport(arrived.report, now)?.let { log("$name: message $it") }
			if (rider.sos != sos) log("$name: SOS here ${rider.sos.isAlarm}, own confirmed ${rider.sos.isReceived}")
		}

		/** @param size as if the room had that many riders, so the turns are as short as they can get */
		fun ride(size: Int) {
			turns = Turns(beat.seconds * 1000L, size, radio!!.airtimeMillis(GroupCodec.PACKET_SIZE + MeshCoreFrame.AIR_OVERHEAD))
			awaitTurn()
			keepOffering()
		}

		/** Like the app with every position of the GPS, news that had to wait go out then. */
		private fun keepOffering() {
			after(3_000) {
				offer(false)
				keepOffering()
			}
		}

		private fun awaitTurn() {
			after(turns!!.untilNext(number, System.currentTimeMillis())) {
				place = (if (password == null) place else riders!!.all.first().place ?: place).movedBy(200.0, 90.0).copy(speed = 14f, bearing = 90f)
				offer(true)
				awaitTurn()
			}
		}

		fun offer(isTurn: Boolean) {
			val now = System.currentTimeMillis()
			val own = riders!!.complete(Report(place.copy(time = now), battery = 70, isLeaving = isLeaving), now)
			if ((isTurn || plan.isUrgent(own)) && plan.isDue(own, now)) {
				plan.onSent(own, now)
				if (!isTurn) log("$name sends out of turn")
				send(packets!!.pack(own, now))
			}
		}

		private fun nextStamp(now: Long): Int = maxOf(stamp + 1, (now / 1000).toInt()).also { stamp = it }

		private fun store(room: Room, number: Int) {
			this.number = number
			beat = room.beat
			packets = GroupPackets(key, room.id, number, ::nextStamp)
			riders = Riders(room.members.mapIndexed { index, member -> Rider(member.name, member.look, index) }.filter { it.number != number }, true)
			log("$name stored the room with ${room.members.map { it.name }}")
		}

		/** Changes the board if the room needs other radio settings, not to be called on the loop. */
		fun tune() {
			if (!radio!!.hears(beat.radio)) {
				oldRadio = radio
				assertTrue(change(beat.radio))
			}
		}

		private fun change(wanted: LoraSettings): Boolean = (1..4).any {
			after(0) {
				write(MeshCoreFrame.setRadio(wanted))
				after(1_000) { write(MeshCoreFrame.appStart("Konvoi")) }
			}
			waitFor("$name: change of the board", 4) { radio == wanted }
		}

		/** Whatever happened before, the board gets its settings back. */
		fun restore(): Boolean {
			val old = oldRadio ?: return true
			return change(old).also { log("$name: ${if (it) "old settings are back" else "SET THIS BOARD BACK BY HAND"}, $old") }
		}

		fun close() {
			input.write("\n")
			input.flush()
			process.waitFor(5, TimeUnit.SECONDS)
			process.destroy()
			log("$name: sent $sent, skipped $skipped, errors $errors, board answers after ${answers.sorted()} ms")
			log("$name: got $received, off the turn $deviations ms, signal $signals")
		}
	}

	private fun joinPhone(max: Phone) {
		assertTrue(waitFor("room of the phone", 240) { max.packets != null })
		waitFor("everybody has the room", 20) { max.talk.state == RoomTalk.State.DONE }
		max.tune()
		after(0) { max.ride(max.riders!!.all.size + 1) }
		assertTrue(waitFor("reports of the phone", 240) { max.received >= 3 })
		log("Max calls for help")
		after(0) {
			max.riders!!.all.forEach { it.sos = it.sos.called() }
			max.offer(false)
		}
		assertTrue(waitFor("SOS is confirmed", 65) { max.riders!!.all.all { it.sos.isReceived } })
		after(0) { max.riders!!.all.forEach { it.sos = it.sos.ended() } }
		assertTrue(waitFor("the phone leaves", 300) { max.riders!!.all.all { it.hasLeft } })
		Thread.sleep(45_000) // two turns to confirm it
	}

	private fun waitFor(what: String, seconds: Int, isDone: () -> Boolean): Boolean {
		val end = System.currentTimeMillis() + seconds * 1000L
		while (System.currentTimeMillis() < end) {
			if (loop.submit<Boolean> { isDone() }.get()) return true
			Thread.sleep(100)
		}
		log("NOT DONE in $seconds s: $what")
		return false
	}

	@Test
	fun ride() {
		assumeTrue(System.getenv("KONVOI_RADIO") != null)
		val boards = System.getenv("KONVOI_BOARDS")!!.split(',')
		val pins = System.getenv("KONVOI_PINS").orEmpty().split(',')
		val phones = ArrayList<Phone>()
		try {
			for ((index, board) in boards.withIndex().reversed()) { // one after the other, the search disturbs the connecting
				val phone = Phone(listOf("Alex", "Max")[if (password == null) index else 1], board, pins.getOrElse(index) { "" }, index == 0 && password == null)
				phones.add(0, phone)
				waitFor("board of ${phone.name}", 90) { phone.radio != null || !phone.isRunning }
				assertTrue(phone.radio != null)
			}
			assertTrue(phones.all { it.radio!!.hears(LoraSettings.EUROPE) })
			if (password != null) {
				joinPhone(phones[0])
				return
			}
			val alex = phones[0]
			after(0) { alex.callOut() }
			if (phones.size == 1) {
				waitFor("three calls", 35) { alex.answers.size == 3 }
				assertEquals(0, alex.errors)
				return
			}
			val max = phones[1]
			assertTrue(waitFor("Max is in", 90) { alex.talk.canClose })
			after(0) { alex.talk.close() }
			assertTrue(waitFor("room is stored", 120) { alex.talk.state == RoomTalk.State.DONE })
			assertTrue(waitFor("Max knows it", 60) { max.talk.state == RoomTalk.State.DONE })
			phones.forEach { it.tune() }
			after(3_000) { phones.forEach { it.ride(5) } }
			Thread.sleep(100_000)
			log("Max calls for help")
			after(0) {
				max.riders!!.all.forEach { it.sos = it.sos.called() }
				max.offer(false)
			}
			assertTrue(waitFor("SOS is confirmed", 60) { max.riders!!.all.all { it.sos.isReceived } })
			after(0) { max.riders!!.all.forEach { it.sos = it.sos.ended() } }
			assertTrue(waitFor("SOS is over", 60) { alex.riders!!.all.none { it.sos.companion } })
			log("Max leaves")
			after(0) {
				max.isLeaving = true
				max.offer(false)
			}
			assertTrue(waitFor("farewell is confirmed", 65) { max.riders!!.hasEverybodySeenFarewell })
			log("farewell confirmed")
		} finally {
			val areBack = phones.map { it.restore() }.all { it }
			loop.shutdownNow()
			phones.forEach { it.close() }
			assertTrue(areBack)
		}
	}
}
