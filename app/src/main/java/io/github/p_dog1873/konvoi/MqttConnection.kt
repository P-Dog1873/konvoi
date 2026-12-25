// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread

/** Stays connected to one MQTT server and exchanges packets on one topic until it is closed. */
class MqttConnection(
	private val server: MqttServer,
	private val topic: String,
	private val listener: Listener,
	private val openSocket: (String, Int) -> Socket = ::openSecureSocket
) {

	enum class Failure { UNREACHABLE, INSECURE, REFUSED }

	/** Called on background threads. */
	interface Listener {

		/** [isConnected] or [failure] has a new value. */
		fun onConnectionChanged()

		fun onPacket(packet: ByteArray)
	}

	@Volatile
	var isConnected = false
		private set

	/** Why the last try failed, null while connected and before the first try. */
	@Volatile
	var failure: Failure? = null
		private set

	@Volatile
	private var isClosed = false

	@Volatile
	private var socket: Socket? = null

	private val writer = Executors.newSingleThreadExecutor()
	private val writeLock = Any()
	private val hurry = Semaphore(0)

	fun open() {
		thread(name = "mqtt-${server.host}", isDaemon = true) { stayConnected() }
	}

	/** Sends a packet if there is a connection, otherwise it is dropped. */
	fun send(packet: ByteArray) {
		if (!isConnected || isClosed) {
			return
		}
		writer.execute {
			try {
				write(MqttFrame.publish(topic, packet))
			} catch (e: IOException) {
				closeSocket()
			}
		}
	}

	/** Tries again at once if it is waiting after a failure. */
	fun retryNow() = hurry.release()

	/** Starts over, because the phone changed to another network. */
	fun reconnect() {
		hurry.release()
		thread { closeSocket() }
	}

	fun close() {
		isClosed = true
		writer.shutdown()
		reconnect()
	}

	private fun stayConnected() {
		var failures = 0
		while (!isClosed) {
			var reason = failure
			try {
				talk { failures = 0 }
			} catch (e: RefusedException) {
				reason = Failure.REFUSED
			} catch (e: SSLException) {
				reason = Failure.INSECURE
			} catch (e: IOException) {
				reason = Failure.UNREACHABLE // no network or the server is gone, the next try follows
			} finally {
				closeSocket()
				setState(false, reason)
			}
			if (!isClosed) {
				val pause = (RETRY_MIN shl failures.coerceAtMost(4)).coerceAtMost(RETRY_MAX)
				failures++
				hurry.tryAcquire(pause, TimeUnit.MILLISECONDS)
				hurry.drainPermits()
			}
		}
	}

	private fun talk(onReady: () -> Unit) {
		val socket = openSocket(server.host, server.port)
		this.socket = socket
		if (isClosed) {
			return
		}
		socket.soTimeout = READ_TIMEOUT
		val input = socket.getInputStream().buffered()
		write(MqttFrame.connect(UUID.randomUUID().toString().take(23), KEEP_ALIVE_SECONDS, server.user, server.password))

		var lastReceived = System.nanoTime()
		var lastPing = lastReceived
		while (!isClosed) {
			val first = try {
				input.read()
			} catch (e: SocketTimeoutException) {
				NOTHING
			}
			if (first == END) {
				throw EOFException()
			}
			val now = System.nanoTime()
			if (first != NOTHING) {
				lastReceived = now
				handle(MqttFrame.read(first, input), onReady)
			} else if (now - lastReceived > MAX_SILENCE) {
				throw IOException("No answer")
			}
			if (now - lastPing > PING_INTERVAL) {
				lastPing = now
				write(MqttFrame.ping())
			}
		}
	}

	private fun handle(message: MqttFrame.Message, onReady: () -> Unit) {
		when (message.type) {
			MqttFrame.CONNECT_ANSWER -> {
				if (message.body.getOrNull(1) != ACCEPTED) throw RefusedException()
				write(MqttFrame.subscribe(topic))
			}
			MqttFrame.SUBSCRIBE_ANSWER -> {
				if (message.body.getOrNull(2) != ACCEPTED) throw RefusedException()
				onReady()
				setState(true, null)
			}
			MqttFrame.PUBLISH -> MqttFrame.payload(message, topic)?.let { listener.onPacket(it) }
		}
	}

	private fun write(frame: ByteArray) {
		val output = socket?.getOutputStream() ?: throw IOException("Not connected")
		synchronized(writeLock) {
			output.write(frame)
			output.flush()
		}
	}

	private fun setState(isConnected: Boolean, failure: Failure?) {
		if (this.isConnected != isConnected || this.failure != failure) {
			this.isConnected = isConnected
			this.failure = failure
			listener.onConnectionChanged()
		}
	}

	/** The server is there, but does not want this user or topic. */
	private class RefusedException : IOException("Refused")

	private fun closeSocket() {
		try {
			socket?.close()
		} catch (e: IOException) {
			// it is not used anymore anyway
		}
	}

	private companion object {
		const val END = -1
		const val NOTHING = -2
		const val ACCEPTED: Byte = 0

		const val CONNECT_TIMEOUT = 10_000
		const val READ_TIMEOUT = 10_000
		const val KEEP_ALIVE_SECONDS = 60
		const val PING_INTERVAL = 25_000_000_000L // ns
		const val MAX_SILENCE = 45_000_000_000L // ns
		const val RETRY_MIN = 2_000L
		const val RETRY_MAX = 30_000L

		/** TLS connection that is only accepted with a valid certificate for [host]. */
		fun openSecureSocket(host: String, port: Int): Socket {
			val plain = Socket()
			try {
				plain.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT)
				plain.soTimeout = READ_TIMEOUT
				val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
				val secure = factory.createSocket(plain, host, port, true) as SSLSocket
				secure.sslParameters = secure.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
				secure.startHandshake()
				return secure
			} catch (e: IOException) {
				plain.close()
				throw e
			}
		}
	}
}
