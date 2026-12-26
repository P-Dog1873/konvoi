// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.security.SecureRandom

/** Here the riders of a group gather before the ride, see [RoomTalk]. */
class RoomActivity : Activity(), InternetServers.Listener {

	private val handler = Handler(Looper.getMainLooper())
	private lateinit var preferences: Preferences
	private lateinit var key: ByteArray
	private var servers: InternetServers? = null

	private val step = object : Runnable {
		override fun run() {
			val talk = talk ?: return
			val packet = talk.nextPacket(System.currentTimeMillis(), SystemClock.elapsedRealtime())
			servers?.send(packet)
			show()
			handler.postDelayed(this, RoomTalk.PAUSE)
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
		}
		findViewById<Button>(R.id.room_end).setOnClickListener {
			val isDone = talk?.state == RoomTalk.State.DONE
			end()
			if (isDone) finish()
		}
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
		return Room(generateSequence { random.nextInt() }.first { it != 0 }, listOf(me()))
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
		talk?.farewell(System.currentTimeMillis())?.let { servers?.send(it) }
		talk = null
		disconnect(FAREWELL_DURATION)
		show()
	}

	private fun connect() {
		window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		servers = InternetServers(applicationContext, handler, preferences.server, InternetLink.topicOf(key), this).also { it.open() }
		handler.post(step)
	}

	private fun disconnect(delay: Long = 0) {
		window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		handler.removeCallbacks(step)
		servers?.let { old -> if (delay == 0L) old.close() else handler.postDelayed({ old.close() }, delay) }
		servers = null
	}

	/** Tells the others at once. */
	private fun hurry() {
		handler.removeCallbacks(step)
		handler.post(step)
	}

	override fun onPacket(packet: ByteArray) {
		val talk = talk ?: return
		val state = talk.state
		talk.onPacket(packet, System.currentTimeMillis(), SystemClock.elapsedRealtime())
		if (talk.state != state) {
			hurry()
		}
		show()
	}

	override fun onStatus(text: String) {
		findViewById<TextView>(R.id.room_link).text = text
	}

	private fun show() {
		val talk = talk
		val stored = preferences.storedRoom?.room
		val room = if (talk == null) stored else talk.room
		showIf(R.id.room_note, talk == null)
		showIf(R.id.room_stored, talk == null && stored != null)
		showIf(R.id.room_link, talk != null)
		showIf(R.id.room_open, talk == null)
		showIf(R.id.room_join, talk == null)
		showIf(R.id.room_close, talk?.state == RoomTalk.State.OPEN)
		findViewById<Button>(R.id.room_close).isEnabled = talk?.canClose == true
		showIf(R.id.room_end, talk != null)
		findViewById<Button>(R.id.room_end).setText(if (talk?.state == RoomTalk.State.DONE) R.string.room_done else android.R.string.cancel)
		showText(R.id.room_state, talk?.let { describe(it) })
		showText(R.id.room_problem, talk?.let { problem(it) })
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
			val picture = BitmapDrawable(resources, picture(member, (PICTURE * density).toInt()))
			row.setCompoundDrawablesRelativeWithIntrinsicBounds(picture, null, null, null)
			list.addView(row)
		}
	}

	/** Round like on the map. */
	private fun picture(member: Room.Member, size: Int): Bitmap {
		val square = PinPainter.draw(member.look, PinPainter.letter(member.look, member.name), PICTURE_DIRECTION, size)
		val round = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
		Canvas(round).drawCircle(size / 2f, size / 2f, size / 2f, paint)
		return round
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
		const val PICTURE = 40
		const val PICTURE_DIRECTION = 45f
	}
}
