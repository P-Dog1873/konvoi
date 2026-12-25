// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** Reads the texts of the app without Android, [folder] is the one with the language. */
class TestTexts(folder: String) {

	private val names = R.string::class.java.fields.associate { it.getInt(null) to it.name }

	val all: Map<String, String> = run {
		val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$folder/strings.xml"))
		val nodes = document.getElementsByTagName("string")
		(0 until nodes.length).associate { index ->
			val node = nodes.item(index)
			node.attributes.getNamedItem("name").nodeValue to node.textContent.replace("\\n", "\n")
		}
	}

	fun texts(units: Units) = Texts({ units }) { id, values ->
		val text = all.getValue(names.getValue(id))
		if (values.isEmpty()) text else String.format(Locale.ROOT, text, *values)
	}
}
