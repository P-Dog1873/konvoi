package io.github.p_dog1873.konvoi

/** Way to exchange positions with the companion. All calls happen on the main thread. */
interface CompanionLink {

	fun start(listener: Listener)

	fun stop()

	/**
	 * Hands over the newest own report. The link decides itself when it sends one.
	 *
	 * @param isUrgent the position does not matter, so it may be old
	 */
	fun offer(own: Report, isUrgent: Boolean)

	interface Listener {

		fun onReport(report: Report)

		fun onStatus(text: String)
	}
}
