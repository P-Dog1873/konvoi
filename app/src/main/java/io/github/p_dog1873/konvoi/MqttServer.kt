// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.util.Locale

/** MQTT server that is reached over TLS. */
data class MqttServer(val host: String, val port: Int = DEFAULT_PORT, val user: String = "", val password: String = "") {

	val address: String
		get() = "$host:$port"

	companion object {
		const val DEFAULT_PORT = 8883

		private val FORMAT = Regex("(?:(?:mqtts|ssl|tls)://)?([a-z0-9](?:[a-z0-9.-]*[a-z0-9])?)(?::([0-9]{1,5}))?/?")

		/** Returns null if the [address] makes no sense or asks for a connection without TLS. */
		fun parse(address: String, user: String = "", password: String = ""): MqttServer? {
			val (host, port) = FORMAT.matchEntire(address.trim().lowercase(Locale.ROOT))?.destructured ?: return null
			val number = if (port.isEmpty()) DEFAULT_PORT else port.toInt()
			return if (number in 1..65_535) MqttServer(host, number, user, password) else null
		}
	}
}
