// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MeshCoreFrameTest {

	/** Built like CMD_APP_START is answered in MyMesh.cpp of companion 1.19.0. */
	private fun selfInfo(spreadingFactor: Int = 8): ByteArray {
		val name = "Heltec Alex".toByteArray()
		return ByteBuffer.allocate(58 + name.size).order(ByteOrder.LITTLE_ENDIAN)
			.put(5).put(1).put(22).put(22) // code, type, power, highest power
			.put(ByteArray(32) { 0x7F }) // public key
			.putInt(48_137_154).putInt(11_575_432)
			.put(0).put(0).put(0).put(0) // acks, location policy, telemetry, contacts
			.putInt(869_618).putInt(62_500).put(spreadingFactor.toByte()).put(8)
			.put(name).array()
	}

	@Test
	fun `reads the radio settings`() {
		val expected = MeshCoreFrame.SelfInfo("Heltec Alex", LoraSettings(869_618, 62_500, 8, 8))
		assertEquals(expected, MeshCoreFrame.parse(selfInfo()))
	}

	/** Built like CMD_DEVICE_QUERY is answered in MyMesh.cpp of companion 1.19.0. */
	private fun deviceInfo(repeat: Byte): ByteArray = ByteBuffer.allocate(82).order(ByteOrder.LITTLE_ENDIAN)
		.put(13).put(14).put(50).put(8) // code, protocol, contacts, channels
		.putInt(123_456) // PIN
		.put("10 Dec 2026".toByteArray().copyOf(12))
		.put("Heltec V3".toByteArray().copyOf(40))
		.put("v1.19.0".toByteArray().copyOf(20))
		.put(repeat).put(1).array()

	@Test
	fun `reads whether the board repeats`() {
		assertArrayEquals(byteArrayOf(22, 9), MeshCoreFrame.deviceQuery())
		assertEquals(MeshCoreFrame.DeviceInfo(true), MeshCoreFrame.parse(deviceInfo(1)))
		assertEquals(MeshCoreFrame.DeviceInfo(false), MeshCoreFrame.parse(deviceInfo(0)))
		// before protocol 9 the answer ended with the version
		assertEquals(MeshCoreFrame.DeviceInfo(false), MeshCoreFrame.parse(deviceInfo(1).copyOf(80)))
	}

	@Test
	fun `rejects nonsense`() {
		assertNull(MeshCoreFrame.parse(ByteArray(0)))
		assertNull(MeshCoreFrame.parse(selfInfo().copyOf(40)))
		assertNull(MeshCoreFrame.parse(selfInfo(spreadingFactor = 0)))
		assertNull(MeshCoreFrame.parse(byteArrayOf(0x84.toByte(), 0, 0, 0)))
	}

	@Test
	fun `reads a raw packet with its signal`() {
		val frame = byteArrayOf(0x84.toByte(), -10, -97, 0xFF.toByte(), 1, 2, 3)
		val data = MeshCoreFrame.parse(frame) as MeshCoreFrame.RawData
		assertEquals(-2.5f, data.snr, 0f)
		assertEquals(-97, data.rssi)
		assertArrayEquals(byteArrayOf(1, 2, 3), data.payload)
	}

	@Test
	fun `sends to direct neighbours only`() {
		assertArrayEquals(byteArrayOf(25, 0, 9, 8, 7, 6), MeshCoreFrame.sendRawData(byteArrayOf(9, 8, 7, 6)))
	}

	@Test
	fun `other answers are recognized`() {
		assertEquals(MeshCoreFrame.Ok, MeshCoreFrame.parse(byteArrayOf(0)))
		assertEquals(MeshCoreFrame.Error(3), MeshCoreFrame.parse(byteArrayOf(1, 3)))
		assertEquals(MeshCoreFrame.Other(0x83), MeshCoreFrame.parse(byteArrayOf(0x83.toByte())))
	}
}
