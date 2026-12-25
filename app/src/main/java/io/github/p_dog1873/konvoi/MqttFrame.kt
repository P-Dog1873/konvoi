// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** The few MQTT 3.1.1 messages needed to pass on small packets without delivery guarantee. */
object MqttFrame {

	const val CONNECT_ANSWER = 2
	const val PUBLISH = 3
	const val SUBSCRIBE_ANSWER = 9

	private const val MAX_BODY = 4096
	private const val CLEAN_SESSION = 0x02
	private const val HAS_PASSWORD = 0x40
	private const val HAS_USER = 0x80

	class Message(val type: Int, val body: ByteArray)

	/** The standard allows no password without a [user]. */
	fun connect(clientId: String, keepAliveSeconds: Int, user: String = "", password: String = ""): ByteArray {
		var flags = CLEAN_SESSION
		var login = ByteArray(0)
		if (user.isNotEmpty()) {
			flags = flags or HAS_USER
			login += text(user)
			if (password.isNotEmpty()) {
				flags = flags or HAS_PASSWORD
				login += text(password)
			}
		}
		return frame(0x10, text("MQTT") + byteArrayOf(4, flags.toByte()) + short(keepAliveSeconds) + text(clientId) + login)
	}

	fun subscribe(topic: String): ByteArray = frame(0x82, short(1) + text(topic) + byteArrayOf(0))

	/** The server passes the payload on, but does not keep it. */
	fun publish(topic: String, payload: ByteArray): ByteArray = frame(0x30, text(topic) + payload)

	fun ping(): ByteArray = frame(0xC0, ByteArray(0))

	/** Reads the rest of a message that begins with [first]. The body of an oversized one is dropped. */
	fun read(first: Int, input: InputStream): Message {
		var size = 0
		var shift = 0
		do {
			val part = input.read()
			if (part < 0) throw EOFException()
			if (shift > 21) throw IOException("Malformed length")
			size = size or ((part and 0x7F) shl shift)
			shift += 7
		} while (part and 0x80 != 0)

		val body = ByteArray(if (size <= MAX_BODY) size else 0)
		val buffer = if (size <= MAX_BODY) body else ByteArray(MAX_BODY)
		var done = 0
		while (done < size) {
			val offset = if (size <= MAX_BODY) done else 0
			val count = input.read(buffer, offset, minOf(size - done, buffer.size - offset))
			if (count < 0) throw EOFException()
			done += count
		}
		return Message(first shr 4, body)
	}

	/** Payload of a received [PUBLISH] message, null if it belongs to another topic. */
	fun payload(message: Message, topic: String): ByteArray? {
		val head = text(topic)
		val body = message.body
		if (body.size < head.size || !body.copyOf(head.size).contentEquals(head)) {
			return null
		}
		return body.copyOfRange(head.size, body.size)
	}

	private fun frame(first: Int, body: ByteArray): ByteArray {
		val out = ByteArrayOutputStream()
		out.write(first)
		var rest = body.size
		do {
			val part = rest and 0x7F
			rest = rest shr 7
			out.write(if (rest > 0) part or 0x80 else part)
		} while (rest > 0)
		out.write(body, 0, body.size)
		return out.toByteArray()
	}

	private fun text(value: String): ByteArray = value.toByteArray().let { short(it.size) + it }

	private fun short(value: Int) = byteArrayOf((value shr 8).toByte(), value.toByte())
}
