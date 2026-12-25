package io.github.p_dog1873.konvoi

import java.util.Locale
import kotlin.math.roundToInt

fun distanceText(meters: Double): String = when {
	meters < 995 -> "${(meters / 10).roundToInt() * 10} m"
	meters < 9_950 -> String.format(Locale.GERMANY, "%.1f km", meters / 1000)
	else -> "${(meters / 1000).roundToInt()} km"
}

/** Rounded, so the text changes rarely enough not to redraw the map for nothing. */
fun ageText(millis: Long): String {
	val seconds = (millis / 1000).coerceAtLeast(0)
	return when {
		seconds < 10 -> "jetzt"
		seconds < 60 -> "vor ${seconds / 10 * 10} s"
		seconds < 3600 -> "vor ${seconds / 60} min"
		else -> "vor ${seconds / 3600} h"
	}
}

fun speedText(metersPerSecond: Float): String = "${(metersPerSecond * 3.6f).roundToInt()}"

/** Minutes the companion arrives earlier, negative if later, null if both ride to different places. */
fun leadMinutes(own: Arrival?, companion: Arrival?): Int? {
	if (own == null || companion == null || !own.destination.isSamePlace(companion.destination)) {
		return null
	}
	return ((own.secondsLeft - companion.secondsLeft) / 60.0).roundToInt()
}

/** Who will be first at the common destination, null if both ride to different places. */
fun arrivalText(name: String, own: Arrival?, companion: Arrival?): String? {
	val lead = leadMinutes(own, companion) ?: return null
	return when {
		lead == 0 -> "Gleichzeitig am Ziel"
		lead > 0 -> "$name ist ca. $lead min vor dir am Ziel"
		else -> "Du bist ca. ${-lead} min vor $name am Ziel"
	}
}
