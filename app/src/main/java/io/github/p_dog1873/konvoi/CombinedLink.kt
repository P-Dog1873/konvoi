// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Uses several ways at once, so the riders still see each other when one of them fails. The links
 * have to share one [StampFilter], otherwise a slow way could bring back outdated news.
 */
class CombinedLink(private val links: Map<String, CompanionLink>) : CompanionLink {

	private val states = LinkedHashMap<String, String>()

	override fun start(listener: CompanionLink.Listener) {
		for ((name, link) in links) {
			link.start(object : CompanionLink.Listener {
				override fun onReport(report: Report, number: Int) = listener.onReport(report, number)

				override fun onStatus(text: String) {
					states[name] = text
					listener.onStatus(links.keys.mapNotNull { key -> states[key]?.let { "$key: $it" } }.joinToString("\n"))
				}
			})
		}
	}

	override fun stop() = links.values.forEach { it.stop() }

	override fun offer(own: Report) = links.values.forEach { it.offer(own) }

	override fun finish(onDone: () -> Unit) {
		var missing = links.size
		links.values.forEach { link ->
			link.finish { if (--missing == 0) onDone() }
		}
	}

	override val longestPause: Long
		get() = links.values.maxOf { it.longestPause }
}
