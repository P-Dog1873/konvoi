// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import kotlin.math.ceil
import kotlin.math.max

/** Radio settings of the Heltec board, they decide how often a position may be sent. */
data class LoraSettings(
	val frequencyKhz: Int,
	val bandwidthHz: Int,
	val spreadingFactor: Int,
	val codingRate: Int
) {

	/** Whether two boards with these settings hear each other. The coding rate travels with every packet. */
	fun hears(other: LoraSettings): Boolean =
		frequencyKhz == other.frequencyKhz && bandwidthHz == other.bandwidthHz && spreadingFactor == other.spreadingFactor

	/** The board and its antenna are made for the European frequencies around 868 MHz. */
	val isEuropean: Boolean
		get() = frequencyKhz in 863_000..870_000

	/** Time on air of a packet with explicit header and checksum (Semtech AN1200.13). */
	fun airtimeMillis(packetBytes: Int): Long {
		val symbolMillis = (1 shl spreadingFactor) * 1000.0 / bandwidthHz
		val slowSymbols = if (symbolMillis >= 16) 2 else 0
		val bits = 8 * packetBytes - 4 * spreadingFactor + 28 + 16
		val blocks = max(0.0, ceil(bits / (4.0 * (spreadingFactor - slowSymbols))))
		val preamble = (if (spreadingFactor <= 8) 32 else 16) + 4.25 // as MeshCore 1.19 sets it
		return ceil((preamble + 8 + blocks * codingRate) * symbolMillis).toLong()
	}

	/**
	 * Share of time a sender may be on air. European limits of ERC/REC 70-03, everything
	 * unknown is treated with the common 1 %.
	 */
	val legalDutyCycle: Double
		get() {
			val low = frequencyKhz - bandwidthHz / 2000.0
			val high = frequencyKhz + bandwidthHz / 2000.0
			return when {
				low >= 869_400 && high <= 869_650 -> 0.10
				low >= 433_050 && high <= 434_790 -> 0.10
				low >= 868_000 && high <= 868_600 -> 0.01
				low >= 865_000 && high <= 868_000 -> 0.01
				low >= 869_700 && high <= 870_000 -> 0.01
				low >= 863_000 && high <= 870_000 -> 0.001
				else -> 0.01
			}
		}

	/** Shortest pause between two packets that respects the law and leaves room for the mesh. */
	fun sendInterval(packetBytes: Int): Long {
		val share = minOf(legalDutyCycle * LEGAL_RESERVE, FAIR_SHARE)
		return max(MIN_INTERVAL, ceil(airtimeMillis(packetBytes) / share).toLong())
	}

	companion object {
		private const val LEGAL_RESERVE = 0.8
		private const val FAIR_SHARE = 0.025
		private const val MIN_INTERVAL = 10_000L

		/** The usual ones of MeshCore in Europe. Groups gather with them, no matter how they ride later. */
		val EUROPE = LoraSettings(869_618, 62_500, 8, 8)
	}
}
