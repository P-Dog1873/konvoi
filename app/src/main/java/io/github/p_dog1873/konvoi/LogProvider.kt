// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileNotFoundException

/** Hands the file of [RideLog] to the one app the rider picked for sending it. */
class LogProvider : ContentProvider() {

	override fun onCreate(): Boolean = true

	override fun getType(uri: Uri): String = "text/plain"

	override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
		if (mode != "r") {
			throw FileNotFoundException(uri.toString())
		}
		return ParcelFileDescriptor.open(RideLog.file(requireNotNull(context)), ParcelFileDescriptor.MODE_READ_ONLY)
	}

	/** Mail apps ask for name and size. */
	override fun query(
		uri: Uri, projection: Array<out String>?, selection: String?,
		selectionArgs: Array<out String>?, sortOrder: String?
	): Cursor {
		val file = RideLog.file(requireNotNull(context))
		val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
		return MatrixCursor(columns, 1).apply {
			addRow(columns.map {
				when (it) {
					OpenableColumns.DISPLAY_NAME -> file.name
					OpenableColumns.SIZE -> file.length()
					else -> null
				}
			})
		}
	}

	override fun insert(uri: Uri, values: ContentValues?): Uri? = null

	override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

	override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

	companion object {
		fun uri(context: Context): Uri = Uri.parse("content://${context.packageName}.log/${RideLog.file(context).name}")
	}
}
