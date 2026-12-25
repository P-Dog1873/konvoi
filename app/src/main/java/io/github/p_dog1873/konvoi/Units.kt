// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** Units for distance and speed. The names are those of OsmAnd, so its setting can be taken over. */
enum class Units(
	val large: String, val metersPerLarge: Double,
	val small: String, val metersPerSmall: Double,
	/** From this distance in meters on the large unit is used. */
	val smallLimit: Double,
	val speed: String
) {
	KILOMETERS_AND_METERS("km", 1_000.0, "m", 1.0, 995.0, "km/h"),
	MILES_AND_FEET("mi", 1_609.344, "ft", 0.3048, 300.0, "mph"),
	MILES_AND_YARDS("mi", 1_609.344, "yd", 0.9144, 300.0, "mph"),
	MILES_AND_METERS("mi", 1_609.344, "m", 1.0, 300.0, "mph");

	companion object {

		/** Setting of OsmAnd, null if it does not share it. Nautical miles are of no use on the road. */
		fun ofOsmand(name: String?): Units? = if (name == null) null else entries.find { it.name == name } ?: KILOMETERS_AND_METERS

		/** Usual units in a [country], as long as OsmAnd was not asked yet. */
		fun ofCountry(country: String): Units = when (country) {
			"US", "LR", "MM" -> MILES_AND_FEET
			"GB" -> MILES_AND_YARDS
			else -> KILOMETERS_AND_METERS
		}
	}
}
