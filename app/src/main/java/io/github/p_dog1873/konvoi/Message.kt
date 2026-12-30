// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

/** What one rider writes to the others: one of the [QuickMessage]s or an [OwnMessage]. */
sealed interface Message {

	fun words(texts: Texts): String

	/** Fits into a field on the map. */
	fun shortWords(texts: Texts): String
}

/** A text the rider has prepared before the ride. It travels with the message, so nobody has to know it before. */
@ConsistentCopyVisibility
data class OwnMessage private constructor(val text: String) : Message {

	val bytes: ByteArray
		get() = text.toByteArray()

	override fun words(texts: Texts): String = text

	override fun shortWords(texts: Texts): String =
		if (text.length <= SHORT_LENGTH) text else shorten(text) { it.length < SHORT_LENGTH }.trimEnd() + "\u2026"

	companion object {
		/** How many a rider can prepare. */
		const val COUNT = 4
		const val MAX_LENGTH = 20

		/** Every byte costs time on air. That is enough for [MAX_LENGTH] with some umlauts. */
		const val MAX_BYTES = 28
		private const val SHORT_LENGTH = 8

		/** Null if nothing readable is left. The [text] may come from another phone, so it cannot be trusted. */
		fun of(text: String): OwnMessage? =
			shorten(text.filterNot { isInvisible(it) }.trim(), ::fits).trim().ifEmpty { null }?.let { OwnMessage(it) }

		fun fits(text: String): Boolean = text.length <= MAX_LENGTH && text.toByteArray().size <= MAX_BYTES

		private fun shorten(text: String, isShort: (String) -> Boolean): String {
			var short = text
			while (!isShort(short)) {
				short = short.dropLast(if (short.last().isLowSurrogate()) 2 else 1) // an emoji has two
			}
			return short
		}

		/** Line breaks and characters that turn the direction of writing would garble the map. */
		private fun isInvisible(char: Char) =
			char.isISOControl() || char in '\u2028'..'\u202E' || char in '\u2066'..'\u2069'
	}
}
