// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class MqttTest {

	private val server = ServerSocket(0)
	private val received = LinkedBlockingQueue<ByteArray>()
	private val changes = LinkedBlockingQueue<Unit>()
	private val connection = MqttConnection(
		MqttServer("localhost", server.localPort, "me", "secret"), "abc",
		object : MqttConnection.Listener {
			override fun onConnectionChanged() = changes.put(Unit)
			override fun onPacket(packet: ByteArray) = received.put(packet)
		},
		{ host, port -> Socket(host, port) }
	)

	@After
	fun close() {
		connection.close()
		server.close()
	}

	@Test
	fun `messages match the MQTT standard`() {
		assertArrayEquals(
			byteArrayOf(0x10, 14, 0, 4, 77, 81, 84, 84, 4, 2, 0, 60, 0, 2, 105, 100), MqttFrame.connect("id", 60)
		)
		assertArrayEquals(byteArrayOf(0x82.toByte(), 8, 0, 1, 0, 3, 97, 98, 99, 0), MqttFrame.subscribe("abc"))
		assertArrayEquals(byteArrayOf(0x30, 7, 0, 3, 97, 98, 99, 1, 2), MqttFrame.publish("abc", byteArrayOf(1, 2)))
		assertArrayEquals(byteArrayOf(0xC0.toByte(), 0), MqttFrame.ping())
	}

	@Test
	fun `login is part of the first message`() {
		assertArrayEquals(
			byteArrayOf(0x10, 21, 0, 4, 77, 81, 84, 84, 4, 0xC2.toByte(), 0, 60, 0, 2, 105, 100, 0, 1, 117, 0, 2, 112, 119),
			MqttFrame.connect("id", 60, "u", "pw")
		)
		assertEquals(0x82.toByte(), MqttFrame.connect("id", 60, "u")[9])
		assertArrayEquals(MqttFrame.connect("id", 60), MqttFrame.connect("id", 60, "", "pw"))
	}

	@Test
	fun `tells why the server cannot be used`() {
		connection.open()
		server.soTimeout = 5_000
		val phone = server.accept().apply { soTimeout = 5_000 }
		assertTrue(String(phone.next().body).endsWith("me\u0000\u0006secret"))
		phone.getOutputStream().write(byteArrayOf(0x20, 2, 0, 5))
		awaitChange()
		assertEquals(MqttConnection.Failure.REFUSED, connection.failure)
		connection.retryNow()
		welcome()
		assertNull(connection.failure)
	}

	@Test
	fun `server address is understood in the usual ways`() {
		assertEquals(MqttServer("mqtt.example.org", 8883, "u", "p"), MqttServer.parse(" MQTT.example.org ", "u", "p"))
		assertEquals("mqtt.example.org:1234", MqttServer.parse("mqtts://mqtt.example.org:1234/")!!.address)
		assertEquals("192.168.1.5:8883", MqttServer.parse("192.168.1.5")!!.address)
		for (wrong in listOf("", "mqtt://example.org", "https://example.org", "example.org:0", "example.org:70000", "my server", "a.org/path")) {
			assertNull(wrong, MqttServer.parse(wrong))
		}
	}

	@Test
	fun `check number covers the own server`() {
		val key = ByteArray(32) { it.toByte() }
		val own = ReportCodec.checkNumber(key, MqttServer.parse("mqtt.example.org", "one"))
		assertEquals(own, ReportCodec.checkNumber(key, MqttServer.parse("mqtt.example.org:8883", "two")))
		assertNotEquals(own, ReportCodec.checkNumber(key))
	}

	@Test
	fun `long messages and foreign topics`() {
		val payload = ByteArray(300) { it.toByte() }
		val message = parse(MqttFrame.publish("abc", payload))
		assertEquals(MqttFrame.PUBLISH, message.type)
		assertArrayEquals(payload, MqttFrame.payload(message, "abc"))
		assertNull(MqttFrame.payload(message, "abd"))
		assertNull(MqttFrame.payload(message, "ab"))

		// an oversized message is skipped and the next one still understood
		val stream = (MqttFrame.publish("abc", ByteArray(20_000)) + MqttFrame.publish("abc", payload)).inputStream()
		assertEquals(0, MqttFrame.read(stream.read(), stream).body.size)
		assertArrayEquals(payload, MqttFrame.payload(MqttFrame.read(stream.read(), stream), "abc"))
	}

	@Test
	fun `exchanges packets and comes back after an interruption`() {
		connection.open()
		var phone = welcome()
		connection.send(byteArrayOf(5, 6))
		assertArrayEquals(byteArrayOf(5, 6), MqttFrame.payload(phone.next(), "abc"))
		phone.getOutputStream().write(MqttFrame.publish("abc", byteArrayOf(7)))
		assertArrayEquals(byteArrayOf(7), received.poll(5, TimeUnit.SECONDS))

		phone.close()
		awaitChange()
		assertFalse(connection.isConnected)
		connection.send(byteArrayOf(9)) // dropped, not queued
		connection.retryNow()
		phone = welcome()
		connection.send(byteArrayOf(8))
		assertArrayEquals(byteArrayOf(8), MqttFrame.payload(phone.next(), "abc"))

		connection.close()
		awaitChange()
		assertEquals(-1, phone.getInputStream().read())
	}

	@Test
	fun `changing the network opens a new connection`() {
		connection.open()
		welcome()
		connection.reconnect()
		awaitChange()
		welcome()
	}

	@Test
	fun `topic depends on the password only`() {
		val key = ByteArray(32) { it.toByte() }
		assertEquals(32, InternetLink.topicOf(key).length)
		assertEquals(InternetLink.topicOf(key), InternetLink.topicOf(key.copyOf()))
		assertNotEquals(InternetLink.topicOf(key), InternetLink.topicOf(ByteArray(32)))
	}

	/** Plays the server until the connection is ready. */
	private fun welcome(): Socket {
		server.soTimeout = 5_000
		val phone = server.accept().apply { soTimeout = 5_000 }
		assertEquals(1, phone.next().type)
		phone.getOutputStream().write(byteArrayOf(0x20, 2, 0, 0))
		assertEquals(8, phone.next().type)
		phone.getOutputStream().write(byteArrayOf(0x90.toByte(), 3, 0, 1, 0))
		awaitChange()
		assertTrue(connection.isConnected)
		return phone
	}

	private fun awaitChange() = assertEquals(Unit, changes.poll(5, TimeUnit.SECONDS))

	private fun Socket.next() = getInputStream().let { MqttFrame.read(it.read(), it) }

	private fun parse(frame: ByteArray) = frame.inputStream().let { MqttFrame.read(it.read(), it) }
}
