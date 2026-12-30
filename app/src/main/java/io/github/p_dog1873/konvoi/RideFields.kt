// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * The part that packets for two riders and for a group have in common: place, call for help and
 * arrival of the sender in [SIZE] bytes. Each format has [OWN_FLAGS] for itself.
 */
class RideFields(val position: Position, val arrival: Arrival?, val sos: Boolean, val sosNumber: Int, val flags: Int) {

	companion object {
		const val SIZE = 16
		const val OWN_FLAG_1 = 4
		const val OWN_FLAG_2 = 128
		private const val OWN_FLAGS = OWN_FLAG_1 or OWN_FLAG_2

		private const val MAX_AGE = 255L
		private const val DEGREE_FACTOR = 1e7
		private const val KMH_PER_MS = 3.6f
		private const val FLAG_BEARING = 1
		private const val FLAG_SOS = 2
		private const val SOS_NUMBER_SHIFT = 4 // 3 bits, always 0 up to version 0.5
		private const val FLAG_AGE_IN_MINUTES = 8 // without GPS a call for help goes out with the last known place
		private const val ARRIVAL_STEP = 10
		private const val NO_ARRIVAL: Short = -1

		fun write(plain: ByteBuffer, report: Report, ownFlags: Int, now: Long) {
			val position = report.position
			plain.putInt((position.latitude * DEGREE_FACTOR).roundToInt())
			plain.putInt((position.longitude * DEGREE_FACTOR).roundToInt())
			plain.put((position.speed * KMH_PER_MS).roundToInt().coerceIn(0, 255).toByte())
			plain.put(((position.bearing ?: 0f) / 360f * 256f).roundToInt().toByte())
			val age = ((now - position.time) / 1000).coerceAtLeast(0)
			val isOld = age > MAX_AGE
			plain.put((if (isOld) (age / 60).coerceAtMost(MAX_AGE) else age).toByte())
			var flags = ownFlags and OWN_FLAGS
			if (position.bearing != null) flags = flags or FLAG_BEARING
			if (report.sos) flags = flags or FLAG_SOS or (report.sosNumber shl SOS_NUMBER_SHIFT)
			if (isOld) flags = flags or FLAG_AGE_IN_MINUTES
			plain.put(flags.toByte())
			val arrival = report.arrival
			plain.putShort(
				if (arrival == null) NO_ARRIVAL
				else (arrival.secondsLeft / ARRIVAL_STEP).coerceIn(0, 0xFFFE).toShort()
			)
			plain.put((arrival?.destination?.latitudeCell ?: 0).toByte())
			plain.put((arrival?.destination?.longitudeCell ?: 0).toByte())
		}

		/** Returns null if the place makes no sense. */
		fun read(plain: ByteBuffer, now: Long): RideFields? {
			val latitude = plain.getInt() / DEGREE_FACTOR
			val longitude = plain.getInt() / DEGREE_FACTOR
			val speed = plain.unsignedByte() / KMH_PER_MS
			val bearing = plain.unsignedByte() * 360f / 256f
			val age = plain.unsignedByte()
			val flags = plain.unsignedByte()
			val secondsLeft = plain.getShort()
			val destination = DestinationMark(plain.unsignedByte(), plain.unsignedByte())
			if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
				return null
			}
			val position = Position(
				latitude, longitude, speed,
				bearing.takeIf { flags and FLAG_BEARING != 0 },
				now - age * if (flags and FLAG_AGE_IN_MINUTES != 0) 60_000L else 1000L
			)
			val arrival = if (secondsLeft == NO_ARRIVAL) null
			else Arrival((secondsLeft.toInt() and 0xFFFF) * ARRIVAL_STEP, destination)
			return RideFields(position, arrival, flags and FLAG_SOS != 0, flags shr SOS_NUMBER_SHIFT and (Sos.NUMBERS - 1), flags)
		}
	}
}

fun ByteBuffer.unsignedByte(): Int = get().toInt() and 0xFF
