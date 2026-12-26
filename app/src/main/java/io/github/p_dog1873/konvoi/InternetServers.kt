// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler

/**
 * Connections to public MQTT servers, which need no account, or to the own server of the riders.
 * Every packet goes to all public servers, so the riders still reach each other when one of them is
 * down. The same packet may therefore arrive several times. All calls happen on the main thread.
 */
class InternetServers(
	private val context: Context,
	private val handler: Handler,
	private val ownServer: MqttServer?,
	topic: String,
	private val listener: Listener
) : MqttConnection.Listener {

	interface Listener {

		fun onPacket(packet: ByteArray)

		fun onStatus(text: String)
	}

	private val connectivity = context.getSystemService(ConnectivityManager::class.java)
	private val connections = (ownServer?.let { listOf(it) } ?: PUBLIC_SERVERS).map { MqttConnection(it, topic, this) }
	private var network: Network? = null
	private var hasNetwork = true
	private var isOpen = false

	val isConnected: Boolean
		get() = connections.any { it.isConnected }

	private val networkCallback = object : ConnectivityManager.NetworkCallback() {

		override fun onAvailable(network: Network) {
			val previous = this@InternetServers.network
			this@InternetServers.network = network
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

	fun open() {
		isOpen = true
		hasNetwork = connectivity.activeNetwork != null
		connections.forEach { it.open() }
		connectivity.registerDefaultNetworkCallback(networkCallback, handler)
		showStatus()
	}

	/** They cannot be opened again after that. */
	fun close() {
		isOpen = false
		connectivity.unregisterNetworkCallback(networkCallback)
		connections.forEach { it.close() }
	}

	fun send(packet: ByteArray) = connections.forEach { it.send(packet) }

	override fun onConnectionChanged() {
		handler.post { showStatus() }
	}

	override fun onPacket(packet: ByteArray) {
		handler.post {
			if (isOpen) {
				listener.onPacket(packet)
			}
		}
	}

	private fun showStatus() {
		if (!isOpen) {
			return
		}
		val text = when {
			!hasNetwork -> R.string.internet_none
			isConnected -> R.string.internet_ready
			ownServer == null -> R.string.internet_connecting // the public ones are not in the hands of the riders
			else -> when (connections.first().failure) {
				MqttConnection.Failure.REFUSED -> R.string.server_refused
				MqttConnection.Failure.INSECURE -> R.string.server_insecure
				MqttConnection.Failure.UNREACHABLE -> R.string.server_unreachable
				null -> R.string.internet_connecting
			}
		}
		val states = connections.joinToString { if (it.isConnected) "connected" else it.failure?.name ?: "connecting" }
		RideLog.change("internet", "${context.resources.getResourceEntryName(text)} ($states)")
		val server = if (hasNetwork && ownServer != null) " (${ownServer.address})" else ""
		listener.onStatus(context.getString(text) + server)
	}

	companion object {
		val PUBLIC_SERVERS = listOf(MqttServer("broker.emqx.io"), MqttServer("broker.hivemq.com"))
	}
}
