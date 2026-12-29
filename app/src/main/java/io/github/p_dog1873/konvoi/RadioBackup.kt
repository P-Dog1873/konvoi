// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * What a board had before Konvoi changed it for a group.
 *
 * @property isRepeating whether it passed on packets of others, a board forgets that with every change
 */
data class RadioBackup(val radio: LoraSettings, val isRepeating: Boolean) {

	fun pack(): String =
		radio.run { "$frequencyKhz,$bandwidthHz,$spreadingFactor,$codingRate" } + if (isRepeating) ",1" else ""

	companion object {

		/** Up to 0.10-beta7 there were only the four numbers of the radio. */
		fun unpack(text: String): RadioBackup? {
			val values = text.split(',').map { it.toIntOrNull() ?: return null }
			if (values.size !in 4..5) {
				return null
			}
			return RadioBackup(LoraSettings(values[0], values[1], values[2], values[3]), values.getOrNull(4) == 1)
		}
	}
}
