// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.NotificationManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import java.io.File

/**
 * Writes down what happens during a ride if the rider wants it, to find out later why something
 * went wrong. The file stays on this phone until the rider sends it. As it may end up in public,
 * nothing in it may tell who rides where: no positions, distances, names, passwords, addresses of
 * servers or boards, and no messages.
 */
object RideLog {

	@Volatile
	private var log: LogFile? = null
	private var catchesCrashes = false

	fun file(context: Context) = File(context.filesDir, "konvoi-log.txt")

	fun open(context: Context, preferences: Preferences) {
		if (log != null) {
			return
		}
		log = LogFile(file(context))
		catchCrashes()
		note("--- log on ---")
		describe(context, preferences).forEach { note(it) }
	}

	fun close() {
		note("--- log off ---")
		log = null
	}

	fun note(text: String) = write { note(text, System.currentTimeMillis()) }

	fun change(what: String, state: String) = write { change(what, state, System.currentTimeMillis()) }

	fun count(what: String) = write { count(what) }

	fun summarize(state: String) = write { summarize(state, System.currentTimeMillis()) }

	/** A full memory must not end the ride. */
	private fun write(action: LogFile.() -> Unit) {
		try {
			log?.action()
		} catch (e: java.io.IOException) {
			log = null
		}
	}

	private fun describe(context: Context, preferences: Preferences): List<String> {
		val osmand = OsmAndMap.targetPackage(context, preferences.osmandPackage)
		val notifications = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
		val isUnrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
		return listOf(
			"Konvoi ${versionOf(context, context.packageName)}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}",
			if (osmand == null) "no OsmAnd" else "$osmand ${versionOf(context, osmand)}",
			"connection ${preferences.linkType}, ${describeParty(preferences)}, own server ${onOff(preferences.server != null)}, every ${preferences.updateSeconds} s, " +
					"distance warning ${onOff(preferences.warnDistance != 0)}, contact sound ${onOff(preferences.hasContactSound)}, " +
					"trail ${onOff(preferences.showsTrail)}, recording ${preferences.recording}",
			"notifications ${onOff(notifications)}, battery optimization ${onOff(!isUnrestricted)}"
		)
	}

	private fun describeParty(preferences: Preferences): String = when {
		preferences.ridesInGroup -> preferences.usableRoom?.room.let { "group of ${it?.members?.size} by ${it?.link}, radio every ${it?.beat?.seconds} s" }
		preferences.linkType == LinkType.SIMULATION -> "simulated ${preferences.simulatedRiders}"
		else -> "two riders"
	}

	private fun versionOf(context: Context, name: String): String? = context.packageManager.getPackageInfo(name, 0).versionName

	private fun onOff(isOn: Boolean) = if (isOn) "on" else "off"

	private fun catchCrashes() {
		if (catchesCrashes) {
			return
		}
		catchesCrashes = true
		val previous = Thread.getDefaultUncaughtExceptionHandler()
		Thread.setDefaultUncaughtExceptionHandler { thread, error ->
			note(describe(error))
			previous?.uncaughtException(thread, error)
		}
	}

	/** Without the messages of the errors, because those could quote anything. */
	fun describe(error: Throwable): String = generateSequence(error) { it.cause }.take(MAX_CAUSES).joinToString("\ncaused by ", "crash: ") {
		it.javaClass.name + it.stackTrace.take(MAX_FRAMES).joinToString("") { frame -> "\n\tat $frame" }
	}

	/** Lets the rider pick the app that sends the file. */
	fun sendIntent(context: Context): Intent {
		val uri = LogProvider.uri(context)
		val send = Intent(Intent.ACTION_SEND)
			.setType("text/plain")
			.putExtra(Intent.EXTRA_STREAM, uri)
			.putExtra(Intent.EXTRA_SUBJECT, "Konvoi log")
			.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
		send.clipData = ClipData.newRawUri(null, uri) // carries the permission through the choice of the app
		return Intent.createChooser(send, null)
	}

	private const val MAX_CAUSES = 4
	private const val MAX_FRAMES = 15
}
