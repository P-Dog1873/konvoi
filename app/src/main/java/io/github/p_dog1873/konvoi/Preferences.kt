package io.github.p_dog1873.konvoi

import android.content.Context
import android.util.Base64
import java.security.SecureRandom
import java.util.Locale

enum class LinkType(val usesInternet: Boolean, val usesHeltec: Boolean) {
	SIMULATION(false, false),
	INTERNET(true, false),
	HELTEC(false, true),
	BOTH(true, true)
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

	var linkType: LinkType
		get() = store.getString("link", null).let { name -> LinkType.entries.find { it.name == name } ?: LinkType.INTERNET }
		set(value) = store.edit().putString("link", value.name).apply()

	/** Pause between two updates in seconds, one of [UpdatePace.CHOICES]. */
	var updateSeconds: Int
		get() = store.getInt("update_seconds", UpdatePace.DEFAULT).takeIf { it in UpdatePace.CHOICES } ?: UpdatePace.DEFAULT
		set(value) = store.edit().putInt("update_seconds", value).apply()

	/** Distance in meters that triggers a warning, one of [DistanceGuard.CHOICES]. */
	var warnDistance: Int
		get() = store.getInt("warn_distance", DistanceGuard.DEFAULT).takeIf { it in DistanceGuard.CHOICES } ?: DistanceGuard.DEFAULT
		set(value) = store.edit().putInt("warn_distance", value).apply()

	/** Units OsmAnd used last. */
	var units: Units
		get() = Units.ofOsmand(store.getString("units", null)) ?: Units.ofCountry(Locale.getDefault().country)
		set(value) = store.edit().putString("units", value.name).apply()

	/** Whether the warning about a lost contact makes a sound. */
	var hasContactSound: Boolean
		get() = store.getBoolean("contact_sound", false)
		set(value) = store.edit().putBoolean("contact_sound", value).apply()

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

	/** Key derived from the shared password. The password itself is not stored. */
	var key: ByteArray?
		get() = store.getString("key", null)?.let { Base64.decode(it, Base64.NO_WRAP) }
		set(value) {
			val text = value?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
			val editor = store.edit().putString("key", text)
			if (text != store.getString("key", null)) {
				editor.remove("received_name") // probably another companion
			}
			editor.apply()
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
