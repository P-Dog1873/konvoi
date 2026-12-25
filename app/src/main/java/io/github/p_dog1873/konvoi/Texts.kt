// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Puts values into words, in the language of the phone and the units of OsmAnd.
 *
 * @param string text of a resource with its values filled in
 */
class Texts(private val units: () -> Units, private val string: (Int, Array<out Any>) -> String) {

	constructor(context: Context) : this(Preferences(context), context)

	private constructor(preferences: Preferences, context: Context) : this(
		{ preferences.units },
		{ id, values -> if (values.isEmpty()) context.getString(id) else context.getString(id, *values) }
	)

	fun get(id: Int, vararg values: Any): String = string(id, values)

	fun distance(meters: Double): String {
		val units = units()
		val large = meters / units.metersPerLarge
		return when {
			meters < units.smallLimit -> "${(meters / units.metersPerSmall / 10).roundToInt() * 10} ${units.small}"
			large < 9.95 -> String.format(Locale.forLanguageTag(get(R.string.language)), "%.1f %s", large, units.large)
			else -> "${large.roundToInt()} ${units.large}"
		}
	}

	/** Rounded, so the text changes rarely enough not to redraw the map for nothing. */
	fun age(millis: Long): String {
		val seconds = (millis / 1000).coerceAtLeast(0)
		return when {
			seconds < 10 -> get(R.string.age_now)
			seconds < 60 -> get(R.string.age_seconds, seconds / 10 * 10)
			seconds < 3600 -> get(R.string.age_minutes, seconds / 60)
			else -> get(R.string.age_hours, seconds / 3600)
		}
	}

	/** Without the unit, which is [speedUnit]. */
	fun speed(metersPerSecond: Float): String = "${(metersPerSecond * 3600 / units().metersPerLarge).roundToInt()}"

	val speedUnit: String
		get() = units().speed

	/** Who will be first at the common destination, null if both ride to different places. */
	fun arrival(name: String, own: Arrival?, companion: Arrival?): String? {
		val lead = leadMinutes(own, companion) ?: return null
		return when {
			lead == 0 -> get(R.string.arrival_same)
			lead > 0 -> get(R.string.arrival_after, name, lead)
			else -> get(R.string.arrival_before, name, -lead)
		}
	}
}

/** Minutes the companion arrives earlier, negative if later, null if both ride to different places. */
fun leadMinutes(own: Arrival?, companion: Arrival?): Int? {
	if (own == null || companion == null || !own.destination.isSamePlace(companion.destination)) {
		return null
	}
	return ((own.secondsLeft - companion.secondsLeft) / 60.0).roundToInt()
}
