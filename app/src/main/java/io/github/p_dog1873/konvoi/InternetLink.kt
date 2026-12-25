package io.github.p_dog1873.konvoi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Exchanges encrypted positions over public MQTT servers, which need no account. Every packet goes
 * to all servers, so the riders still see each other when one of them is down.
 */
class InternetLink(
	private val context: Context,
	private val handler: Handler,
	private val preferences: Preferences,
	key: ByteArray,
	private val filter: StampFilter
) : CompanionLink, MqttConnection.Listener {

	private val connectivity = context.getSystemService(ConnectivityManager::class.java)
	private val codec = ReportCodec(key, preferences.senderId)
	private val sendPlan = SendPlan(LONGEST_PAUSE, { 0.0 }) { preferences.updateSeconds * 1000 - GPS_TOLERANCE }
	private val connections = SERVERS.map { MqttConnection(it, PORT, topicOf(key), this) }

	private var listener: CompanionLink.Listener? = null
	private var network: Network? = null
	private var hasNetwork = true

	private val networkCallback = object : ConnectivityManager.NetworkCallback() {

		override fun onAvailable(network: Network) {
			val previous = this@InternetLink.network
			this@InternetLink.network = network
			hasNetwork = true
			if (previous == null) {
				connections.forEach { it.retryNow() }
			} else if (previous != network) {
				connections.forEach { it.reconnect() }
			}
			showStatus()
		}

		override fun onLost(network: Network) {
			hasNetwork = false
			showStatus()
		}
	}

	override fun start(listener: CompanionLink.Listener) {
		this.listener = listener
		hasNetwork = connectivity.activeNetwork != null
		connections.forEach { it.open() }
		connectivity.registerDefaultNetworkCallback(networkCallback, handler)
		showStatus()
	}

	override fun stop() {
		listener = null
		connectivity.unregisterNetworkCallback(networkCallback)
		connections.forEach { it.close() }
	}

	override val longestPause = LONGEST_PAUSE

	override fun offer(own: Report) {
		val now = System.currentTimeMillis()
		if (connections.none { it.isConnected } || !sendPlan.isDue(own, now)) {
			return
		}
		sendPlan.onSent(own, now)
		val packet = codec.encode(own, preferences.nextStamp(now), now)
		connections.forEach { it.send(packet) }
	}

	override fun onConnectionChanged() {
		handler.post { showStatus() }
	}

	override fun onPacket(packet: ByteArray) {
		handler.post { onReceived(packet) }
	}

	private fun onReceived(packet: ByteArray) {
		val now = System.currentTimeMillis()
		val received = codec.decode(packet, now) ?: return
		if (filter.isNew(received.sender, received.stamp, now)) {
			listener?.onReport(received.report)
		}
	}

	private fun showStatus() {
		val text = when {
			!hasNetwork -> R.string.internet_none
			connections.any { it.isConnected } -> R.string.internet_ready
			else -> R.string.internet_connecting
		}
		listener?.onStatus(context.getString(text))
	}

	companion object {
		private val SERVERS = listOf("broker.emqx.io", "broker.hivemq.com")
		private const val PORT = 8883 // MQTT over TLS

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
