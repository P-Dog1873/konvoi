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
enum class QuickMessage(val code: Int, val text: Int, val short: Int) : Message {
	BREAK(1, R.string.message_break, R.string.message_break),
	FUEL(2, R.string.message_fuel, R.string.message_fuel),
	WAIT(3, R.string.message_wait, R.string.message_wait_short),
	GO(4, R.string.message_go, R.string.message_go_short),
	OK(5, R.string.message_ok, R.string.message_ok_short);

	override fun words(texts: Texts): String = texts.get(text)

	override fun shortWords(texts: Texts): String = texts.get(short)

	companion object {
		fun of(code: Int): QuickMessage? = entries.find { it.code == code }
	}
}

/**
 * Last message in each direction. Times are 0 as long as there is none.
 *
 * @property isUnsupported the companion got the sent one, but has a version of Konvoi that cannot show it
 * @property isRead this rider confirmed or answered the received one, only this phone knows that
 */
data class MessageState(
	val received: Message? = null,
	val receivedTime: Long = 0,
	val sent: Message? = null,
	val sentTime: Long = 0,
	val isDelivered: Boolean = false,
	val isUnsupported: Boolean = false,
	val isRead: Boolean = false
) {

	fun isReceivedShown(now: Long): Boolean = received != null && now - receivedTime < RECEIVED_SHOWN

	/** Longer if it does not arrive, so the rider notices that. */
	fun isSentShown(now: Long): Boolean =
		sent != null && sentTime >= receivedTime && now - sentTime < if (isDelivered) DELIVERED_SHOWN else SENT_SHOWN

	/** Resource that tells what became of the sent message. */
	fun progress(now: Long): Int = when {
		isDelivered -> R.string.field_delivered
		isUnsupported -> R.string.field_unsupported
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
 *
 * All [OwnMessage]s share one code. Up to 0.10-beta7 Konvoi returns that code as seen without showing
 * anything, so whoever has the text returns another one.
 */
class MessageBox {

	var state = MessageState()
		private set

	/** What this phone returns for the last message of the companion, 0 if there is none. */
	var seen = 0
		private set

	private var outgoing = 0
	private var number = 0

	fun send(message: Message, now: Long) {
		number = number % MAX_NUMBER + 1
		val code = when (message) {
			is QuickMessage -> message.code
			is OwnMessage -> OWN_TEXT
		}
		outgoing = code shl NUMBER_BITS or number
		state = state.copy(sent = message, sentTime = now, isDelivered = false, isUnsupported = false, isRead = true)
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

	/** The text that belongs to [outgoing], null if that needs none. */
	fun outgoingText(now: Long): OwnMessage? = if (outgoing(now) == 0) null else state.sent as? OwnMessage

	/** Returns the message if the report brings a new one. */
	fun onReport(report: Report, now: Long): Message? {
		if (outgoing != 0 && report.seenMessage == seenAs(outgoing)) {
			outgoing = 0
			state = state.copy(isDelivered = state.sent != null)
		} else if (outgoing != 0 && report.seenMessage == outgoing) {
			outgoing = 0
			state = state.copy(isUnsupported = true)
		}
		val isOwnText = report.message shr NUMBER_BITS == OWN_TEXT
		if (seenAs(report.message) == seen || isOwnText && report.ownMessage == null) {
			return null // known already, or the text comes with another packet
		}
		seen = seenAs(report.message)
		if (report.message shr NUMBER_BITS == TAKEN_BACK) {
			state = state.copy(received = null, receivedTime = 0)
		}
		val message = (if (isOwnText) report.ownMessage else messageOf(report.message)) ?: return null
		state = state.copy(received = message, receivedTime = now, isRead = false)
		return message
	}

	companion object {
		/** After that a message is outdated anyway. */
		const val GIVE_UP = 10 * 60_000L
		private const val NUMBER_BITS = 4
		private const val TAKEN_BACK = 15 // instead of the code of a message
		private const val SEEN_OWN_TEXT = 14 // returned for OWN_TEXT
		private const val OWN_TEXT = 6
		private const val MAX_NUMBER = 15

		/** The message in a report, null if it has none, a text of its own or only takes back the last one. */
		fun messageOf(outgoing: Int): QuickMessage? = QuickMessage.of(outgoing shr NUMBER_BITS)

		/** Whether there is something to read, not only a message that is taken back. */
		fun isReadable(outgoing: Int): Boolean = messageOf(outgoing) != null || outgoing shr NUMBER_BITS == OWN_TEXT

		/** What a phone returns once it has shown a message. */
		fun seenAs(message: Int): Int =
			if (message shr NUMBER_BITS == OWN_TEXT) SEEN_OWN_TEXT shl NUMBER_BITS or (message and MAX_NUMBER) else message
	}
}
