// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Random

/**
 * Plays the second phone over the real servers to try the app with a single one. It runs only if
 * KONVOI_PEER names a file with the shared password, and rides around the phone for a while.
 */
class InternetPeer {

	@Test
	fun ride() {
		val file = System.getenv("KONVOI_PEER")
		assumeTrue(file != null)
		val key = ReportCodec.keyFromPassword(File(file!!).readText().trim())
		val codec = ReportCodec(key, Random().nextInt())
		val counts = sortedMapOf<String, Int>()
		val times = ArrayList<Long>()
		val filter = StampFilter()
		var phone: Report? = null

		val connections = listOf("broker.emqx.io", "broker.hivemq.com").map { host ->
			lateinit var connection: MqttConnection
			connection = MqttConnection(MqttServer(host), InternetLink.topicOf(key), object : MqttConnection.Listener {
				override fun onConnectionChanged() = println("$host connected: ${connection.isConnected}")
				override fun onPacket(packet: ByteArray) {
					val now = System.currentTimeMillis()
					val received = codec.decode(packet, now) ?: return
					synchronized(counts) {
						counts.merge(host, 1, Int::plus)
						if (filter.isNew(received.sender, received.stamp, now)) {
							phone = received.report
							times += now
						}
					}
				}
			})
			connection.also { it.open() }
		}
		val end = System.currentTimeMillis() + 55_000
		var stamp = (System.currentTimeMillis() / 1000).toInt()
		while (System.currentTimeMillis() < end) {
			Thread.sleep(3_000)
			val now = System.currentTimeMillis()
			val center = synchronized(counts) { phone } ?: continue
			val place = center.position.movedBy(400.0, stamp % 360.0 * 3)
			val report = Report(Position(place.latitude, place.longitude, 14f, 90f, now))
			val packet = codec.encode(report, stamp++, now)
			connections.forEach { it.send(packet) }
		}
		connections.forEach { it.close() }
		println("received per server: $counts, pauses in s: ${times.zipWithNext { a, b -> (b - a) / 1000 }}")
		assertTrue("nothing received", times.isNotEmpty())
	}
}
