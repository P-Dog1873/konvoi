// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.security.SecureRandom
import kotlin.random.Random

/** Here the riders of a group gather before the ride, see [RoomTalk]. */
class RoomActivity : Activity(), InternetServers.Listener {

	private val handler = Handler(Looper.getMainLooper())
	private lateinit var preferences: Preferences
	private lateinit var key: ByteArray
	private var servers: InternetServers? = null
	private var board: HeltecBoard? = null
	private val linkStates = LinkedHashMap<String, String>()

	/** How often this phone told by radio that everybody is ready. */
	private var lastCalls = 0

	private val step = object : Runnable {
		override fun run() {
			val talk = talk ?: return
			val packet = talk.nextPacket(System.currentTimeMillis(), SystemClock.elapsedRealtime())
			servers?.send(packet)
			show()
			handler.postDelayed(this, RoomTalk.PAUSE)
		}
	}

	/** By radio only the phone that opened the room talks without being asked. */
	private val radioStep = object : Runnable {
		override fun run() {
			val talk = talk ?: return
			if (!talk.isHost || talk.state == RoomTalk.State.DONE && ++lastCalls > LAST_CALLS) {
				return
			}
			handler.postDelayed(this, sendByRadio(talk)?.let { RoomPace.pauseAfter(it) } ?: RADIO_RETRY)
		}
	}

	private val radioAnswer = Runnable { talk?.let { sendByRadio(it) } }

	private val radioListener = object : HeltecBoard.Listener {
		override fun onStatus(text: String) = showLink(HELTEC, text)

		override fun onReady(info: MeshCoreFrame.SelfInfo) {
			showLink(HELTEC, getString(R.string.room_heltec, info.name))
			handler.removeCallbacks(radioStep)
			handler.post(radioStep)
		}

		override fun onLost() = handler.removeCallbacks(radioStep)

		override fun onPacket(data: MeshCoreFrame.RawData) {
			if (receive(data.payload)) {
				handler.removeCallbacks(radioAnswer)
				handler.postDelayed(radioAnswer, RoomPace.answerDelay(talk?.ownNumber, Random.nextInt(RoomPace.NEWCOMER_TURNS)))
			}
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.room)
		preferences = Preferences(this)
		val key = preferences.key
		if (key == null) {
			finish() // the main screen asks for it first
			return
		}
		this.key = Room.keyOf(key)
		findViewById<TextView>(R.id.room_check).text =
			getString(R.string.room_check, ReportCodec.checkNumber(key, preferences.server))
		findViewById<Button>(R.id.room_open).setOnClickListener { begin(openTalk(newRoom())) }
		findViewById<Button>(R.id.room_join).setOnClickListener { begin(RoomTalk.join(this.key, me(), preferences::nextStamp, storing())) }
		findViewById<Button>(R.id.room_close).setOnClickListener {
			talk?.close()
			hurry()
			if (board != null) {
				handler.removeCallbacks(radioStep)
				handler.post(radioStep)
			}
		}
		findViewById<Button>(R.id.room_end).setOnClickListener {
			val isDone = talk?.state == RoomTalk.State.DONE
			end()
			if (isDone) finish()
		}
		createBeatChoice()
		if (!this.key.contentEquals(talkKey) || talk?.sender != preferences.senderId) {
			talk = null // belongs to another password
		}
		talk?.change(preferences.ownName, preferences.ownLook)
		if (talk == null) {
			preferences.forgetFutureStamps(System.currentTimeMillis())
			talkKey = this.key
			talk = unfinished()?.let { openTalk(it) }
		}
	}

	override fun onStart() {
		super.onStart()
		talk?.let {
			it.resume(SystemClock.elapsedRealtime())
			connect()
		}
		show()
	}

	override fun onStop() {
		disconnect()
		super.onStop()
	}

	override fun onDestroy() {
		if (isFinishing && talk?.state == RoomTalk.State.DONE) {
			talk = null
		}
		super.onDestroy()
	}

	private fun me() = Room.Member(preferences.senderId, preferences.ownName, preferences.ownLook)

	private fun newRoom(): Room {
		val random = SecureRandom()
		val id = generateSequence { random.nextInt() }.first { it != 0 }
		return Room(id, listOf(me()), link = preferences.linkType, beat = chosenBeat())
	}

	private fun chosenBeat() = RadioBeat.entries[findViewById<SeekBar>(R.id.room_beat).progress]

	private fun createBeatChoice() {
		val slider = findViewById<SeekBar>(R.id.room_beat)
		slider.max = RadioBeat.entries.lastIndex
		slider.progress = RadioBeat.NORMAL.ordinal
		showBeat()
		slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
			override fun onProgressChanged(slider: SeekBar, progress: Int, fromUser: Boolean) = showBeat()
			override fun onStartTrackingTouch(slider: SeekBar) = Unit
			override fun onStopTrackingTouch(slider: SeekBar) = Unit
		})
	}

	private fun showBeat() {
		val beat = chosenBeat()
		val note = when (beat) {
			RadioBeat.SLOW -> R.string.beat_slow
			RadioBeat.NORMAL -> R.string.beat_normal
			RadioBeat.FAST -> R.string.beat_fast
		}
		findViewById<TextView>(R.id.room_beat_value).text = getString(note, beat.seconds)
	}

	/** The room this phone closed, if some of the others may still be waiting for it. */
	private fun unfinished(): Room? = preferences.storedRoom
		?.takeIf { it.ownNumber == 0 && it.key.contentEquals(key) && it.room.missing.isNotEmpty() }?.room
		?.takeIf { it.numberOf(preferences.senderId) == 0 }

	private fun openTalk(room: Room) = RoomTalk.open(key, me(), room, preferences::nextStamp, storing())

	/** Does not hold on to this page, because the talk outlives it. */
	private fun storing(): (Room, Int) -> Unit {
		val preferences = preferences
		val key = key
		return { room, ownNumber -> preferences.storeRoom(StoredRoom(room, ownNumber, key)) }
	}

	private fun begin(new: RoomTalk) {
		talk = new
		connect()
		show()
	}

	private fun end() {
		talk?.farewell(System.currentTimeMillis())?.let {
			servers?.send(it)
			board?.send(it)
		}
		talk = null
		disconnect(FAREWELL_DURATION)
		show()
	}

	private fun connect() {
		window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		linkStates.clear()
		lastCalls = 0
		val address = preferences.heltecAddress
		if (preferences.linkType.usesHeltec && address != null && CompanionService.hasBluetoothPermission(this)) {
			board = HeltecBoard(applicationContext, handler, preferences, address, LoraSettings.EUROPE, radioListener).also { it.open() }
		}
		servers = InternetServers(applicationContext, handler, preferences.server, InternetLink.topicOf(key), this).also { it.open() }
		handler.post(step)
	}

	private fun disconnect(delay: Long = 0) {
		window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		handler.removeCallbacks(step)
		handler.removeCallbacks(radioStep)
		handler.removeCallbacks(radioAnswer)
		val oldServers = servers
		val oldBoard = board
		servers = null
		board = null
		val close = Runnable {
			oldServers?.close()
			oldBoard?.close()
		}
		if (delay == 0L) close.run() else handler.postDelayed(close, delay)
	}

	/** Returns the time the packet is on air, null if the board cannot send now. */
	private fun sendByRadio(talk: RoomTalk): Long? {
		val board = board ?: return null
		val radio = board.info?.radio
		if (radio == null || !board.isIdle) {
			return null
		}
		val packet = talk.nextPacket(System.currentTimeMillis(), SystemClock.elapsedRealtime())
		board.send(packet)
		return radio.airtimeMillis(packet.size + MeshCoreFrame.AIR_OVERHEAD)
	}

	/** Tells the others at once. */
	private fun hurry() {
		handler.removeCallbacks(step)
		handler.post(step)
	}

	override fun onPacket(packet: ByteArray) {
		receive(packet)
	}

	/** Returns true if the others wait for an answer. */
	private fun receive(packet: ByteArray): Boolean {
		val talk = talk ?: return false
		val state = talk.state
		val wantsAnswer = talk.onPacket(packet, System.currentTimeMillis(), SystemClock.elapsedRealtime())
		if (talk.state != state) {
			hurry()
		}
		show()
		return wantsAnswer
	}

	override fun onStatus(text: String) = showLink(INTERNET, text)

	private fun showLink(name: String, text: String) {
		linkStates[name] = text
		findViewById<TextView>(R.id.room_link).text =
			if (board == null) text else linkStates.entries.joinToString("\n") { "${it.key}: ${it.value}" }
	}

	private fun show() {
		val talk = talk
		val stored = preferences.storedRoom?.room
		val room = if (talk == null) stored else talk.room
		showIf(R.id.room_note, talk == null)
		showIf(R.id.room_stored, talk == null && stored != null)
		showIf(R.id.room_link, talk != null)
		showIf(R.id.room_beat_settings, talk == null && preferences.linkType.usesHeltec)
		showIf(R.id.room_open, talk == null)
		showIf(R.id.room_join, talk == null)
		showIf(R.id.room_close, talk?.state == RoomTalk.State.OPEN)
		findViewById<Button>(R.id.room_close).isEnabled = talk?.canClose == true
		showIf(R.id.room_end, talk != null)
		findViewById<Button>(R.id.room_end).setText(if (talk?.state == RoomTalk.State.DONE) R.string.room_done else android.R.string.cancel)
		showText(R.id.room_state, talk?.let { describe(it) })
		showText(R.id.room_problem, talk?.let { problem(it) })
		showText(R.id.room_way, room?.let { describeWay(it) })
		showMembers(room, talk != null)
	}

	private fun describe(talk: RoomTalk): String {
		val members = talk.room?.members ?: emptyList()
		return when (talk.state) {
			RoomTalk.State.OPEN ->
				if (members.size < Room.MIN_SIZE) getString(R.string.room_opened) else getString(R.string.room_close_when, members.size)
			RoomTalk.State.CLOSING -> getString(R.string.room_closing, talk.room?.missing.orEmpty().joinToString { it.name })
			RoomTalk.State.SEARCHING -> getString(R.string.room_searching)
			RoomTalk.State.ASKING -> getString(R.string.room_asking)
			RoomTalk.State.FULL -> getString(R.string.room_full, Room.MAX_SIZE)
			RoomTalk.State.WAITING -> getString(R.string.room_waiting, members.first().name)
			RoomTalk.State.MISSED -> getString(R.string.room_missed)
			RoomTalk.State.STORED -> getString(R.string.room_confirming)
			RoomTalk.State.DONE ->
				if (talk.room?.missing.isNullOrEmpty()) getString(R.string.room_all_done)
				else getString(R.string.room_stored_here)
		}
	}

	private fun describeWay(room: Room): String {
		val text = when {
			!room.link.usesHeltec -> R.string.room_way_internet
			!room.link.usesInternet -> R.string.room_way_heltec
			else -> R.string.room_way_both
		}
		return getString(text, room.beat.seconds)
	}

	private fun problem(talk: RoomTalk): String? {
		val room = talk.room
		val alike = if (room == null || room.isClosed) null else room.lookalikes()
		return when {
			talk.hasWrongClock(System.currentTimeMillis()) -> getString(R.string.room_clock)
			talk.hasRival(SystemClock.elapsedRealtime()) -> getString(R.string.room_rival)
			alike != null -> getString(R.string.room_alike, alike.first.name, alike.second.name)
			else -> null
		}
	}

	/** @param hasMarks a room stored earlier does not know who got it after this phone */
	private fun showMembers(room: Room?, hasMarks: Boolean) {
		val list = findViewById<LinearLayout>(R.id.room_members)
		val shown = room to hasMarks
		if (list.tag == shown) {
			return // otherwise a screen reader would start over every time
		}
		list.tag = shown
		list.removeAllViews()
		val density = resources.displayMetrics.density
		for (member in room?.members ?: emptyList()) {
			val name = if (member.sender == preferences.senderId) getString(R.string.room_you, member.name) else member.name
			val row = TextView(this, null, 0, R.style.RoomMember)
			row.text = if (hasMarks && member.hasStored) getString(R.string.room_has_stored, name) else name
			val picture = BitmapDrawable(resources, PinPainter.round(member.look, member.name, PICTURE_DIRECTION, (PICTURE * density).toInt()))
			row.setCompoundDrawablesRelativeWithIntrinsicBounds(picture, null, null, null)
			list.addView(row)
		}
	}

	private fun showText(id: Int, text: String?) {
		val view = findViewById<TextView>(id)
		if (view.text.toString() != text.orEmpty()) {
			view.text = text // a screen reader reads every change
		}
		showIf(id, text != null)
	}

	private fun showIf(id: Int, isShown: Boolean) {
		findViewById<View>(id).visibility = if (isShown) View.VISIBLE else View.GONE
	}

	private companion object {
		/**
		 * Stays when the page goes away. Otherwise a rider who turns the phone, or looks at another
		 * app and comes back with the icon of this one, would lose the open room.
		 */
		var talk: RoomTalk? = null
		var talkKey: ByteArray? = null

		/** The last packet needs a moment until it is out. */
		const val FAREWELL_DURATION = 500L
		const val RADIO_RETRY = 500L
		const val LAST_CALLS = 3
		const val INTERNET = "Internet"
		const val HELTEC = "Heltec"
		const val PICTURE = 40
		const val PICTURE_DIRECTION = 45f
	}
}
