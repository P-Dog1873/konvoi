// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/**
 * Short messages both riders can send with one tap.
 *
 * @property code number on air, never change or reuse one
 * @property text resource
 * @property short resource of a text that fits into a field on the map
 */
enum class QuickMessage(val code: Int, val text: Int, val short: Int) {
	BREAK(1, R.string.message_break, R.string.message_break),
	FUEL(2, R.string.message_fuel, R.string.message_fuel),
	WAIT(3, R.string.message_wait, R.string.message_wait_short),
	GO(4, R.string.message_go, R.string.message_go_short),
	OK(5, R.string.message_ok, R.string.message_ok_short);

	companion object {
		fun of(code: Int): QuickMessage? = entries.find { it.code == code }
	}
}

/**
 * Last message in each direction. Times are 0 as long as there is none.
 *
 * @property isRead this rider confirmed or answered the received one, only this phone knows that
 */
data class MessageState(
	val received: QuickMessage? = null,
	val receivedTime: Long = 0,
	val sent: QuickMessage? = null,
	val sentTime: Long = 0,
	val isDelivered: Boolean = false,
	val isRead: Boolean = false
) {

	fun isReceivedShown(now: Long): Boolean = received != null && now - receivedTime < RECEIVED_SHOWN

	/** Longer if it does not arrive, so the rider notices that. */
	fun isSentShown(now: Long): Boolean =
		sent != null && sentTime >= receivedTime && now - sentTime < if (isDelivered) DELIVERED_SHOWN else SENT_SHOWN

	/** Resource that tells what became of the sent message. */
	fun progress(now: Long): Int = when {
		isDelivered -> R.string.field_delivered
		now - sentTime > MessageBox.GIVE_UP -> R.string.field_failed
		else -> R.string.field_sending
	}

	private companion object {
		const val MINUTE = 60_000L
		const val DELIVERED_SHOWN = MINUTE
		const val SENT_SHOWN = MessageBox.GIVE_UP + 5 * MINUTE
		const val RECEIVED_SHOWN = 10 * MINUTE
	}
}

/**
 * Hands messages over reliably although packets may get lost: a message is part of every report
 * until the companion returns it as seen. A running number tells two equal messages apart.
 */
class MessageBox {

	var state = MessageState()
		private set

	/** Last message of the companion as it came, 0 if there is none. */
	var seen = 0
		private set

	private var outgoing = 0
	private var number = 0

	fun send(message: QuickMessage, now: Long) {
		number = number % MAX_NUMBER + 1
		outgoing = message.code shl NUMBER_BITS or number
		state = state.copy(sent = message, sentTime = now, isDelivered = false, isRead = true)
	}

	fun markRead() {
		state = state.copy(isRead = true)
	}

	/** Forgets the messages of both riders and takes back the own one at the companion. */
	fun reset(now: Long) {
		number = number % MAX_NUMBER + 1
		outgoing = if (state.sent == null) 0 else TAKEN_BACK shl NUMBER_BITS or number
		state = MessageState(sentTime = now)
	}

	/** Message for the next report, 0 if none is waiting. */
	fun outgoing(now: Long): Int {
		if (now - state.sentTime > GIVE_UP) {
			outgoing = 0
		}
		return outgoing
	}

	/** Returns the message if the report brings a new one. */
	fun onReport(report: Report, now: Long): QuickMessage? {
		if (outgoing != 0 && report.seenMessage == outgoing) {
			outgoing = 0
			state = state.copy(isDelivered = state.sent != null)
		}
		if (report.message == seen) {
			return null
		}
		seen = report.message
		if (seen shr NUMBER_BITS == TAKEN_BACK) {
			state = state.copy(received = null, receivedTime = 0)
		}
		val message = messageOf(seen) ?: return null
		state = state.copy(received = message, receivedTime = now, isRead = false)
		return message
	}

	companion object {
		/** After that a message is outdated anyway. */
		const val GIVE_UP = 10 * 60_000L
		private const val NUMBER_BITS = 4
		private const val TAKEN_BACK = 15 // instead of the code of a message
		private const val MAX_NUMBER = 15

		/** The message in a report, null if there is none or it only takes back the last one. */
		fun messageOf(outgoing: Int): QuickMessage? = QuickMessage.of(outgoing shr NUMBER_BITS)
	}
}
