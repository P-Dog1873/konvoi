// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.security.SecureRandom
import java.util.Locale

enum class LinkType(val usesInternet: Boolean, val usesHeltec: Boolean) {
	SIMULATION(false, false),
	INTERNET(true, false),
	HELTEC(false, true),
	BOTH(true, true);

	/** The ways both have, null if there is none. */
	fun common(other: LinkType): LinkType? =
		entries.find { it != SIMULATION && it.usesInternet == (usesInternet && other.usesInternet) && it.usesHeltec == (usesHeltec && other.usesHeltec) }
}

/** Settings of the rider, stored on this phone only. */
class Preferences(context: Context) {

	private val store = context.applicationContext.getSharedPreferences("konvoi", Context.MODE_PRIVATE)

	/** Name the companion sees, empty as long as it was not entered. */
	var ownName: String
		get() = store.getString("own_name", null) ?: ""
		set(value) = store.edit().putString("own_name", value.trim()).apply()

	/** Name the companion sent last, null if there was none yet. */
	var companionName: String?
		get() = store.getString("received_name", null)
		set(value) = store.edit().putString("received_name", value).apply()

	/** As the rider typed it, empty if there is none at this [place]. */
	fun ownMessage(place: Int): String = store.getString("own_message_$place", null) ?: ""

	fun setOwnMessage(place: Int, text: String) = store.edit().putString("own_message_$place", text).apply()

	/** The ones the rider can send during a ride. */
	val ownMessages: List<OwnMessage>
		get() = (0 until OwnMessage.COUNT).mapNotNull { OwnMessage.of(ownMessage(it)) }.distinct()

	/** How the companion sees this rider. */
	var ownLook: Look
		get() = Look.of(store.getInt("own_look", 0)) ?: Look()
		set(value) = store.edit().putInt("own_look", value.code).apply()

	/** Look the companion sent last. */
	var companionLook: Look
		get() = Look.of(store.getInt("received_look", 0)) ?: Look()
		set(value) = store.edit().putInt("received_look", value.code).apply()

	var linkType: LinkType
		get() = store.getString("link", null).let { name -> LinkType.entries.find { it.name == name } ?: LinkType.INTERNET }
		set(value) = store.edit().putString("link", value.name).apply()

	/** Rides with the riders of the [storedRoom] instead of a single companion. */
	var ridesInGroup: Boolean
		get() = linkType != LinkType.SIMULATION && store.getBoolean("group", false)
		set(value) = store.edit().putBoolean("group", value).apply()

	/**
	 * Ways to use during the ride. In a group these are the ones of the room this rider has chosen as
	 * well, null if there is none.
	 */
	val rideLink: LinkType?
		get() = if (ridesInGroup) usableRoom?.let { linkType.common(it.room.link) } else linkType

	/** One of [SimulatedLink.COUNTS]. */
	var simulatedRiders: Int
		get() = store.getInt("simulated_riders", 1).takeIf { it in SimulatedLink.COUNTS } ?: 1
		set(value) = store.edit().putInt("simulated_riders", value).apply()

	/** Pause between two updates in seconds, one of [UpdatePace.CHOICES]. */
	var updateSeconds: Int
		get() = store.getInt("update_seconds", UpdatePace.DEFAULT).takeIf { it in UpdatePace.CHOICES } ?: UpdatePace.DEFAULT
		set(value) = store.edit().putInt("update_seconds", value).apply()

	/** Distance in meters that triggers a warning, one of [DistanceGuard.CHOICES]. */
	var warnDistance: Int
		get() = store.getInt("warn_distance", DistanceGuard.DEFAULT).takeIf { it in DistanceGuard.CHOICES } ?: DistanceGuard.DEFAULT
		set(value) = store.edit().putInt("warn_distance", value).apply()

	/** Address of the own MQTT server as typed, empty for the public ones. */
	var serverAddress: String
		get() = store.getString("server_address", null) ?: ""
		set(value) = store.edit().putString("server_address", value.trim()).apply()

	var serverUser: String
		get() = store.getString("server_user", null) ?: ""
		set(value) = store.edit().putString("server_user", value.trim()).apply()

	var serverPassword: String
		get() = store.getString("server_password", null) ?: ""
		set(value) = store.edit().putString("server_password", value).apply()

	/** Own MQTT server, null for the public ones and if the address is wrong. */
	val server: MqttServer?
		get() = MqttServer.parse(serverAddress, serverUser, serverPassword)

	val hasWrongServer: Boolean
		get() = serverAddress.isNotEmpty() && server == null

	/** Units OsmAnd used last. */
	var units: Units
		get() = Units.ofOsmand(store.getString("units", null)) ?: Units.ofCountry(Locale.getDefault().country)
		set(value) = store.edit().putString("units", value.name).apply()

	/** Whether the warning about a lost contact makes a sound. */
	var hasContactSound: Boolean
		get() = store.getBoolean("contact_sound", false)
		set(value) = store.edit().putBoolean("contact_sound", value).apply()

	/** Whether the map shows where the companion came from. */
	var showsTrail: Boolean
		get() = store.getBoolean("trail", false)
		set(value) = store.edit().putBoolean("trail", value).apply()

	/** Whether rides are written down in [RideLog]. */
	var writesLog: Boolean
		get() = store.getBoolean("log", false)
		set(value) = store.edit().putBoolean("log", value).apply()

	/** What [Recorder] writes. Off without a folder. */
	var recording: Recording
		get() = store.getString("recording", null)
			.let { name -> Recording.entries.find { it.name == name } }?.takeIf { recordingFolder != null } ?: Recording.OFF
		set(value) = store.edit().putString("recording", value.name).apply()

	/** Folder the rider picked for it, null if there is none yet. */
	var recordingFolder: Uri?
		get() = store.getString("recording_folder", null)?.let { Uri.parse(it) }
		set(value) = store.edit().putString("recording_folder", value?.toString()).apply()

	/** Package of the OsmAnd app to draw in, null for the first one installed. */
	var osmandPackage: String?
		get() = store.getString("osmand_package", null)
		set(value) = store.edit().putString("osmand_package", value).apply()

	val heltecAddress: String?
		get() = store.getString("heltec_address", null)

	val heltecName: String?
		get() = store.getString("heltec_name", null)

	fun setHeltec(address: String, name: String) =
		store.edit().putString("heltec_address", address).putString("heltec_name", name).apply()

	/** Null if Konvoi did not change the board. */
	fun radioBackup(address: String): RadioBackup? =
		store.getString("radio_$address", null)?.let { RadioBackup.unpack(it) }

	/** On disk when it returns, because the board changes right after that. */
	fun setRadioBackup(address: String, backup: RadioBackup?) {
		check(store.edit().putString("radio_$address", backup?.pack()).commit()) { "Radio settings not stored" }
	}

	/** Key derived from the shared password. The password itself is not stored. */
	var key: ByteArray?
		get() = store.getString("key", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
		set(value) {
			val text = value?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
			val editor = store.edit().putString("key", text)
			if (text != store.getString("key", null)) {
				editor.remove("received_name").remove("received_look") // probably another companion
			}
			editor.apply()
		}

	/** The group this phone rides with, null if there is none. Survives a change of the password. */
	val storedRoom: StoredRoom?
		get() {
			val room = store.getString("room", null)?.let { RoomCodec.unpackRoom(Base64.decode(it, Base64.NO_WRAP)) }
			val key = store.getString("room_key", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
			val number = store.getInt("room_number", -1)
			return if (room == null || key == null || number !in room.members.indices) null else StoredRoom(room, number, key)
		}

	/**
	 * The room if this phone can ride with it. After [forgetFutureStamps] it cannot, because stamps
	 * might come twice in the same room.
	 */
	val usableRoom: StoredRoom?
		get() = storedRoom?.takeIf { it.room.numberOf(senderId) == it.ownNumber }

	/** On disk when it returns. The next ride will be with this group, in a way the group uses. */
	fun storeRoom(room: StoredRoom) {
		val editor = store.edit()
			.putString("room", Base64.encodeToString(RoomCodec.pack(room.room), Base64.NO_WRAP))
			.putString("room_key", Base64.encodeToString(room.key, Base64.NO_WRAP))
			.putInt("room_number", room.ownNumber)
			.putBoolean("group", true)
		if (linkType.common(room.room.link) == null) {
			editor.putString("link", room.room.link.name)
		}
		check(editor.commit()) { "Room not stored" }
	}

	/** Random number that tells the packets of this phone from those of the other one. */
	val senderId: Int
		get() {
			if (!store.contains("sender_id")) {
				store.edit().putInt("sender_id", SecureRandom().nextInt()).commit()
			}
			return store.getInt("sender_id", 0)
		}

	/**
	 * Drops stamps from a time when the clock was ahead, because the companion would refuse them
	 * until that time is reached. A new sender may begin anew without using a stamp twice.
	 */
	fun forgetFutureStamps(now: Long) {
		if (store.getInt("last_stamp", 0) > now / 1000 + MAX_AHEAD) {
			store.edit().remove("sender_id").remove("last_stamp").commit()
		}
	}

	/** Unix time in seconds, but never the same number twice, because the encryption relies on it. */
	@Synchronized
	fun nextStamp(now: Long): Int {
		val stamp = maxOf((now / 1000).toInt(), store.getInt("last_stamp", 0) + 1)
		check(store.edit().putInt("last_stamp", stamp).commit()) { "Stamp not stored" }
		return stamp
	}

	private companion object {
		const val MAX_AHEAD = 60
	}
}
