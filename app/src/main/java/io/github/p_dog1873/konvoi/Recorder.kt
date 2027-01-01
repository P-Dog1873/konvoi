// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

/** What a ride leaves in the folder of the rider. */
enum class Recording { OFF, MESSAGES, TRACK }

/**
 * Writes the own messages, and the own track if wanted, into the folder the rider picked: one GPX file
 * for each day. Nothing of the other riders gets there, they have not agreed to it.
 *
 * Called on the main thread. What cannot be written is kept and tried again with the next change.
 *
 * @param onTrouble called on another thread, once until writing works again
 */
class Recorder(context: Context, private val preferences: Preferences, private val onTrouble: () -> Unit) {

	private class Mark(val text: String, val time: Long)

	private val context = context.applicationContext
	private val worker = Executors.newSingleThreadExecutor()
	private val picker = TrackPicker()
	private val points = ArrayList<GpxPoint>()

	/** Messages from before the first position. */
	private val homeless = ArrayList<Mark>()

	// on the worker only
	private val unwrittenMarks = ArrayList<GpxMark>()
	private val unwrittenPoints = ArrayList<GpxPoint>()
	private val files = HashMap<String, Uri>()
	private var filesFolder: Uri? = null
	private var hasTrouble = false

	/** Tells at the start of a ride if the folder is gone, not hours later. */
	fun check() {
		if (preferences.recording != Recording.OFF) {
			worker.execute { report(isFolderThere(context, preferences.recordingFolder)) }
		}
	}

	fun onMessage(text: String, position: Position?, now: Long) {
		if (preferences.recording == Recording.OFF) {
			return
		}
		if (position == null) {
			homeless.add(Mark(text, now))
		} else {
			flush(listOf(GpxMark(text, position.latitude, position.longitude, now)))
		}
	}

	/** @param isExact good enough for the track */
	fun onPosition(position: Position, isExact: Boolean) {
		if (homeless.isNotEmpty()) {
			val marks = homeless.map { GpxMark(it.text, position.latitude, position.longitude, it.time) }
			homeless.clear()
			flush(marks)
		}
		if (preferences.recording != Recording.TRACK) {
			picker.reset()
		} else if (isExact) {
			picker.pick(position)?.let { points.add(it) }
		}
		if (points.size >= POINTS_AT_ONCE) {
			flush()
		}
	}

	fun close() {
		flush()
		worker.shutdown() // finishes what is left
	}

	private fun flush(marks: List<GpxMark> = emptyList()) {
		val newPoints = points.toList()
		points.clear()
		worker.execute {
			unwrittenMarks += marks
			unwrittenPoints += newPoints
			if (unwrittenPoints.size > MAX_UNWRITTEN) {
				unwrittenPoints.subList(0, unwrittenPoints.size - MAX_UNWRITTEN).clear()
			}
			if (unwrittenMarks.isNotEmpty() || unwrittenPoints.isNotEmpty()) {
				report(write())
			}
		}
	}

	private fun report(isFine: Boolean) {
		if (!isFine && !hasTrouble) {
			RideLog.note("recording failed")
			onTrouble()
		}
		hasTrouble = !isFine
	}

	private fun write(): Boolean {
		val folder = preferences.recordingFolder ?: return false
		if (folder != filesFolder) {
			files.clear()
			filesFolder = folder
		}
		return try {
			while (unwrittenMarks.isNotEmpty()) {
				val day = dayOf(unwrittenMarks.first().time)
				val marks = unwrittenMarks.takeWhile { dayOf(it.time) == day }
				edit(folder, day) { addMarks(marks) }
				unwrittenMarks.subList(0, marks.size).clear()
			}
			while (unwrittenPoints.isNotEmpty()) {
				val day = dayOf(unwrittenPoints.first().time)
				val part = unwrittenPoints.takeWhile { dayOf(it.time) == day }
				edit(folder, day) { addPoints(part, "Konvoi $day") }
				unwrittenPoints.subList(0, part.size).clear()
			}
			true
		} catch (e: IOException) {
			false
		} catch (e: RuntimeException) { // other apps provide the folders, and they throw all kinds of these
			false
		}
	}

	private fun dayOf(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

	/** Takes another file if the rider has changed the one of this day with some other app. */
	private fun edit(folder: Uri, day: LocalDate, change: GpxFile.() -> Unit) {
		for (number in 1..MAX_FILES) {
			val name = if (number == 1) "Konvoi $day.gpx" else "Konvoi $day-$number.gpx"
			if (tryEdit(folder, name, change)) {
				return
			}
		}
		throw IOException("no usable file")
	}

	private fun tryEdit(folder: Uri, name: String, change: GpxFile.() -> Unit): Boolean {
		val known = files[name]
		if (known != null) {
			try {
				return open(known, change)
			} catch (e: FileNotFoundException) {
				files.remove(name) // deleted or moved during the ride
			} catch (e: IllegalArgumentException) {
				files.remove(name)
			}
		}
		val file = find(folder, name) ?: create(folder, name)
		files[name] = file
		return open(file, change)
	}

	private fun open(file: Uri, change: GpxFile.() -> Unit): Boolean {
		val opened = context.contentResolver.openFileDescriptor(file, "rw") ?: throw FileNotFoundException()
		return opened.use {
			val gpx = GpxFile(FileInputStream(it.fileDescriptor).channel, FileOutputStream(it.fileDescriptor).channel)
			gpx.isUsable().also { isUsable -> if (isUsable) gpx.change() }
		}
	}

	private fun find(folder: Uri, name: String): Uri? {
		val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
		val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
		context.contentResolver.query(children, columns, null, null, null)?.use {
			while (it.moveToNext()) {
				if (it.getString(1) == name) {
					return DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0))
				}
			}
		}
		return null
	}

	/** With a type that fits every name, otherwise some phones append an ending of their own. */
	private fun create(folder: Uri, name: String): Uri =
		DocumentsContract.createDocument(context.contentResolver, documentOf(folder), "application/octet-stream", name)
			?: throw FileNotFoundException()

	companion object {
		private const val POINTS_AT_ONCE = 10 // about half a minute
		private const val MAX_UNWRITTEN = 20_000
		private const val MAX_FILES = 9
		private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

		/** Only folders on the phone, the others need a network. */
		fun pickIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
			.addFlags(ACCESS or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

		/** Keeps the access to the picked [folder] beyond a restart and gives back the one to the old folder. */
		fun use(context: Context, preferences: Preferences, folder: Uri) {
			val resolver = context.contentResolver
			resolver.takePersistableUriPermission(folder, ACCESS)
			preferences.recordingFolder = folder
			resolver.persistedUriPermissions.filter { it.uri != folder }.forEach { resolver.releasePersistableUriPermission(it.uri, ACCESS) }
		}

		/** As the rider knows it, for example Documents/Konvoi. */
		fun nameOf(folder: Uri): String = DocumentsContract.getTreeDocumentId(folder).let { id -> id.substringAfter(':').ifEmpty { id } }

		fun isFolderThere(context: Context, folder: Uri?): Boolean {
			val resolver = context.contentResolver
			if (folder == null || resolver.persistedUriPermissions.none { it.uri == folder && it.isWritePermission }) {
				return false
			}
			return try {
				resolver.query(documentOf(folder), arrayOf(Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } ?: false
			} catch (e: RuntimeException) {
				false
			}
		}

		private fun documentOf(folder: Uri): Uri =
			DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
	}
}
