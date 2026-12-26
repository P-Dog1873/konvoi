// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts packets with AES-GCM. The first [HEAD_SIZE] bytes stay readable, but nobody can change
 * them unnoticed. They also form the nonce, so with one key no two packets may have the same head.
 *
 * @param nonceStart first byte of the head that belongs to the nonce
 */
class PacketCipher(key: ByteArray, private val nonceStart: Int = 0) {

	private val secret = SecretKeySpec(key, "AES")

	fun seal(head: ByteArray, plain: ByteArray): ByteArray = head + cipher(Cipher.ENCRYPT_MODE, head).doFinal(plain)

	/** Returns null if the packet was damaged or belongs to another key. */
	fun open(packet: ByteArray): ByteBuffer? {
		if (packet.size < HEAD_SIZE + TAG_SIZE) {
			return null
		}
		val head = packet.copyOf(HEAD_SIZE)
		return try {
			ByteBuffer.wrap(cipher(Cipher.DECRYPT_MODE, head).doFinal(packet, HEAD_SIZE, packet.size - HEAD_SIZE))
		} catch (e: GeneralSecurityException) {
			null
		}
	}

	private fun cipher(mode: Int, head: ByteArray): Cipher {
		val nonce = head.copyOfRange(nonceStart, HEAD_SIZE).copyOf(NONCE_SIZE)
		return Cipher.getInstance("AES/GCM/NoPadding").apply {
			init(mode, secret, GCMParameterSpec(TAG_SIZE * 8, nonce))
			updateAAD(head)
		}
	}

	companion object {
		const val HEAD_SIZE = 9
		const val TAG_SIZE = 12
		private const val NONCE_SIZE = 12

		/** Kind of the packet, who or where it comes from and when. */
		fun head(kind: Byte, origin: Int, stamp: Int): ByteArray =
			ByteBuffer.allocate(HEAD_SIZE).put(kind).putInt(origin).putInt(stamp).array()
	}
}
