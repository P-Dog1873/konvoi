// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.view.View
import android.view.ViewGroup

/**
 * Fills a list in a window with one view for each entry. It stays as it is until the entries change,
 * otherwise a tap could get lost and a screen reader would start over.
 */
fun <T> ViewGroup.showEntries(entries: List<T>, create: (T) -> View) {
	if (tag != entries) {
		tag = entries
		removeAllViews()
		entries.forEach { addView(create(it)) }
	}
	visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
}
