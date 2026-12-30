// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup.LayoutParams
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Lies over the map after a tap on the message field and sends one message with one tap. */
class MessageActivity : Activity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.message)
		val list = findViewById<LinearLayout>(R.id.messages)
		val convoy = CompanionStatus.convoy
		if (convoy == null) {
			list.addView(TextView(this).apply { setText(R.string.no_ride) })
			return
		}
		title = getString(R.string.message_title, if (convoy.isGroup) getString(R.string.everybody) else convoy.present.first().name)
		val texts = Texts(this)
		val now = System.currentTimeMillis()
		val received = convoy.present.filter { it.messages.received != null }.sortedByDescending { it.messages.receivedTime }
		if (received.isNotEmpty()) {
			list.addView(TextView(this).apply {
				text = received.joinToString("\n") { it.lastMessage(texts, now).orEmpty() }
				textSize = 18f
			})
		}
		val height = (BUTTON_HEIGHT * resources.displayMetrics.density).toInt()
		for (message in QuickMessage.entries + Preferences(this).ownMessages) {
			list.addView(button(message.words(texts)) { CompanionService.sendMessage(this, message) }, LayoutParams.MATCH_PARENT, height)
		}
		list.addView(button(getString(R.string.message_reset)) { CompanionService.sendMessage(this, null) }, LayoutParams.MATCH_PARENT, height)
		list.addView(button(getString(R.string.message_cancel)) {}, LayoutParams.MATCH_PARENT, height)
	}

	private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
		text = label
		textSize = 20f
		isAllCaps = false
		setOnClickListener {
			onClick()
			finish()
		}
	}

	private companion object {
		const val BUTTON_HEIGHT = 68 // dp, for gloves
	}
}
