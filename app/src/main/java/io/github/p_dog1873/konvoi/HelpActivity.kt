// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Explains the fields and buttons, see [Help]. It works without a ride and without a network. */
class HelpActivity : Activity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.help)
		showFields(R.id.help_what, Help.what)
		showFields(R.id.help_where, Help.where)
		showFields(R.id.help_others, Help.others)
		val list = findViewById<LinearLayout>(R.id.help_actions)
		for (action in Help.actions) {
			val title = action.titles.joinToString { if (action.name == null) getString(it) else getString(it, action.name) }
			list.addView(entry(list, title, action.text))
		}
	}

	private fun showFields(id: Int, fields: List<Help.Field>) {
		val texts = Texts(this)
		val list = findViewById<LinearLayout>(id)
		for (field in fields) {
			val content = field.content(texts)
			val view = entry(list, getString(field.title), field.text)
			view.findViewById<View>(R.id.help_field).visibility = View.VISIBLE
			view.findViewById<ImageView>(R.id.help_icon)
				.setImageURI(Uri.parse(PinImages.field(this, field.widget, field.convoy, field.directions, Help::directionTo)))
			view.findViewById<TextView>(R.id.help_value).text = content.value
			view.findViewById<TextView>(R.id.help_note).text = content.note
			list.addView(view)
		}
	}

	private fun entry(list: ViewGroup, title: String, text: Int): View =
		layoutInflater.inflate(R.layout.help_entry, list, false).also {
			it.findViewById<TextView>(R.id.help_title).text = title
			it.findViewById<TextView>(R.id.help_text).setText(text)
		}
}
