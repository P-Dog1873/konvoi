// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.os.Handler
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Exchanges encrypted positions with the companion over [InternetServers]. */
class InternetLink(
	context: Context,
	handler: Handler,
	private val preferences: Preferences,
	key: ByteArray,
	private val filter: StampFilter
) : CompanionLink, InternetServers.Listener {

	private val codec = ReportCodec(key, preferences.senderId)
	private val sendPlan = SendPlan(LONGEST_PAUSE, { 0.0 }) { preferences.updateSeconds * 1000 - GPS_TOLERANCE }
	private val servers = InternetServers(context, handler, preferences.server, topicOf(key), this)
	private var listener: CompanionLink.Listener? = null

	override fun start(listener: CompanionLink.Listener) {
		this.listener = listener
		servers.open()
	}

	override fun stop() {
		listener = null
		servers.close()
	}

	override val longestPause = LONGEST_PAUSE

	override fun offer(own: Report) {
		val now = System.currentTimeMillis()
		if (!servers.isConnected || !sendPlan.isDue(own, now)) {
			return
		}
		sendPlan.onSent(own, now)
		servers.send(codec.encode(own, preferences.nextStamp(now), now))
		RideLog.count("internet sent")
	}

	override fun onPacket(packet: ByteArray) {
		val now = System.currentTimeMillis()
		val received = codec.decode(packet, now) ?: return
		if (filter.isNew(received.sender, received.stamp, now)) {
			RideLog.count("internet received")
			listener?.onReport(received.report)
		} else {
			RideLog.count("internet repeated")
		}
	}

	override fun onStatus(text: String) {
		listener?.onStatus(text)
	}

	companion object {
		/** GPS positions may come a bit early and should not have to wait for the next one then. */
		private const val GPS_TOLERANCE = 500L

		/** The companion counts as lost after a minute without news. */
		private const val LONGEST_PAUSE = 40_000L

		/** Meeting point on the servers. It follows from the password without giving it away. */
		fun topicOf(key: ByteArray): String {
			val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }
			return mac.doFinal("topic".toByteArray()).take(16).joinToString("") { "%02x".format(it) }
		}
	}
}
