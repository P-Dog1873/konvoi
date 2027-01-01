// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import kotlin.math.roundToInt

/**
 * Draws the images OsmAnd shows for the other riders. OsmAnd caches them by address, so every
 * direction has its own one.
 */
class PinImages : ContentProvider() {

	override fun onCreate(): Boolean = true

	override fun getType(uri: Uri): String = "image/png"

	override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
		val segments = uri.pathSegments
		val step = segments.getOrNull(1)?.toIntOrNull()?.takeIf { it in NO_DIRECTION until STEPS }
		if (mode != "r" || segments.size != 2 || step == null) {
			throw FileNotFoundException(uri.toString())
		}
		if ('/' in segments[0]) {
			throw FileNotFoundException(uri.toString())
		}
		val file = File(requireNotNull(context).cacheDir, "${segments[0]}_$step.png")
		synchronized(this) {
			if (!file.exists()) {
				val bitmap = when (segments[0]) {
					SPEED -> drawSpeed()
					CLOCK -> drawClock()
					LOST -> drawLost()
					MESSAGE -> drawMessage()
					BATTERY -> drawBattery()
					THERE -> drawThere()
					RIDERS -> drawRiders()
					PEOPLE -> drawPeople()
					SOS_READY -> drawSos(Color.WHITE, SOS_CALM_COLOR)
					SOS_BRIGHT -> drawSos(Color.WHITE, SOS_COLOR)
					SOS_DARK -> drawSos(SOS_COLOR, null)
					SOS_PIN_BRIGHT -> drawSosPin(Color.WHITE, SOS_COLOR)
					SOS_PIN_DARK -> drawSosPin(SOS_COLOR, Color.WHITE)
					else -> drawPointer(segments[0], step) ?: drawAround(segments[0]) ?: drawPin(segments[0]) ?: throw FileNotFoundException(uri.toString())
				}
				val draft = File(file.path + ".tmp")
				draft.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
				draft.renameTo(file)
			}
		}
		return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
	}

	/** Returns null if [kind] does not come from [pin]. */
	private fun drawPin(kind: String): Bitmap? {
		val parts = kind.split('-')
		val look = parts.getOrNull(1)?.toIntOrNull()?.let { Look.of(it) }
		val letter = parts.getOrNull(2)?.toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }
		if (parts.size != 3 || parts[0] != PIN || look == null || letter == null) {
			return null
		}
		return PinPainter.draw(look, letter, SIZE)
	}

	/** Returns null if [kind] does not come from [pointer]. The edge keeps dark colors visible at night. */
	private fun drawPointer(kind: String, step: Int): Bitmap? {
		val parts = kind.split('-')
		val look = parts.getOrNull(1)?.toIntOrNull()?.let { PinColor.entries.getOrNull(it) }
		if (parts.size != 2 || parts[0] != POINTER || look == null) {
			return null
		}
		val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		canvas.translate(SIZE / 2f, SIZE / 2f)
		val shape = if (step == NO_DIRECTION) Path().apply { addCircle(0f, 0f, SIZE * 0.25f, Path.Direction.CW) }
		else PinPainter.arrow(SIZE * 0.92f).also { canvas.rotate(degrees(step)) }
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = look.background }
		canvas.drawPath(shape, paint)
		canvas.drawPath(shape, paint.apply {
			color = look.foreground
			style = Paint.Style.STROKE
			strokeWidth = SIZE * 0.04f
			strokeJoin = Paint.Join.ROUND
		})
		return bitmap
	}

	/** Returns null if [kind] does not come from [around]. Riders in the same direction stand side by side. */
	private fun drawAround(kind: String): Bitmap? {
		val parts = kind.split('-')
		if (parts[0] != AROUND) {
			return null
		}
		val marks = parts.drop(1).map { part ->
			val color = part.dropLast(1).toIntOrNull()?.let { PinColor.entries.getOrNull(it) }
			val sector = part.takeLast(1).toIntOrNull()
			if (color == null || sector == null) return null else color to sector
		}
		val size = AROUND_SIZE.toFloat()
		val bitmap = Bitmap.createBitmap(AROUND_SIZE, AROUND_SIZE, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		val paint = Paint(Paint.ANTI_ALIAS_FLAG)
		paint.color = GREY
		canvas.drawCircle(size / 2, size / 2, size * 0.1f, paint)
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = size * 0.05f
		canvas.drawCircle(size / 2, size / 2, size * 0.34f, paint)
		paint.style = Paint.Style.FILL
		for ((sector, together) in marks.groupBy { it.second }) {
			together.forEachIndexed { index, (color, _) ->
				canvas.save()
				canvas.rotate(sector * 45f + (index - (together.size - 1) / 2f) * 38f, size / 2, size / 2)
				paint.color = color.foreground
				canvas.drawCircle(size / 2, size * 0.16f, size * 0.155f, paint)
				paint.color = color.background
				canvas.drawCircle(size / 2, size * 0.16f, size * 0.12f, paint)
				canvas.restore()
			}
		}
		return bitmap
	}

	private fun drawSpeed(): Bitmap = drawSymbol { canvas, line ->
		val inset = SIZE * 0.12f
		canvas.drawArc(inset, inset * 1.6f, SIZE - inset, SIZE - inset + inset * 0.6f, 150f, 240f, false, line)
		canvas.drawLine(SIZE * 0.5f, SIZE * 0.55f, SIZE * 0.68f, SIZE * 0.36f, line)
	}

	private fun drawClock(): Bitmap = drawSymbol { canvas, line ->
		canvas.drawCircle(SIZE / 2f, SIZE / 2f, SIZE * 0.38f, line)
		canvas.drawLine(SIZE * 0.5f, SIZE * 0.5f, SIZE * 0.5f, SIZE * 0.28f, line)
		canvas.drawLine(SIZE * 0.5f, SIZE * 0.5f, SIZE * 0.65f, SIZE * 0.6f, line)
	}

	/** Warning sign that stands out among the other symbols. */
	private fun drawLost(): Bitmap = drawSymbol { canvas, line ->
		val sign = Path().apply {
			moveTo(SIZE * 0.5f, SIZE * 0.14f)
			lineTo(SIZE * 0.92f, SIZE * 0.86f)
			lineTo(SIZE * 0.08f, SIZE * 0.86f)
			close()
		}
		canvas.drawPath(sign, Paint(line).apply {
			color = SOS_COLOR
			style = Paint.Style.FILL_AND_STROKE
		})
		line.color = Color.WHITE
		canvas.drawLine(SIZE * 0.5f, SIZE * 0.38f, SIZE * 0.5f, SIZE * 0.6f, line)
		canvas.drawPoint(SIZE * 0.5f, SIZE * 0.78f, line)
	}

	private fun drawMessage(): Bitmap = drawSymbol { canvas, line ->
		val bubble = Path().apply {
			moveTo(SIZE * 0.14f, SIZE * 0.2f)
			lineTo(SIZE * 0.86f, SIZE * 0.2f)
			lineTo(SIZE * 0.86f, SIZE * 0.66f)
			lineTo(SIZE * 0.44f, SIZE * 0.66f)
			lineTo(SIZE * 0.24f, SIZE * 0.86f)
			lineTo(SIZE * 0.24f, SIZE * 0.66f)
			lineTo(SIZE * 0.14f, SIZE * 0.66f)
			close()
		}
		canvas.drawPath(bubble, line)
	}

	private fun drawBattery(): Bitmap = drawSymbol { canvas, line ->
		canvas.drawRect(SIZE * 0.28f, SIZE * 0.24f, SIZE * 0.72f, SIZE * 0.88f, line)
		canvas.drawLine(SIZE * 0.43f, SIZE * 0.12f, SIZE * 0.57f, SIZE * 0.12f, line)
		canvas.drawLine(SIZE * 0.42f, SIZE * 0.68f, SIZE * 0.58f, SIZE * 0.68f, line)
	}

	private fun drawThere(): Bitmap = drawSymbol { canvas, line ->
		canvas.drawCircle(SIZE / 2f, SIZE / 2f, SIZE * 0.38f, line)
		val tick = Path().apply {
			moveTo(SIZE * 0.33f, SIZE * 0.52f)
			lineTo(SIZE * 0.45f, SIZE * 0.64f)
			lineTo(SIZE * 0.68f, SIZE * 0.39f)
		}
		canvas.drawPath(tick, line)
	}

	/** Three arrows on the way together. */
	private fun drawRiders(): Bitmap = drawSymbol { canvas, line ->
		line.style = Paint.Style.FILL
		for ((x, y) in listOf(0.5f to 0.28f, 0.24f to 0.68f, 0.76f to 0.68f)) {
			canvas.save()
			canvas.translate(SIZE * x, SIZE * y)
			canvas.drawPath(PinPainter.arrow(SIZE * 0.48f), line)
			canvas.restore()
		}
	}

	/** Three persons, the ones at the sides behind the one in the middle. */
	private fun drawPeople(): Bitmap = drawSymbol { canvas, line ->
		fun drawPerson(x: Float, top: Float, size: Float, paint: Paint) {
			canvas.drawCircle(SIZE * x, SIZE * (top + size * 0.25f), SIZE * size * 0.25f, paint)
			canvas.drawArc(
				SIZE * (x - size * 0.46f), SIZE * (top + size * 0.6f), SIZE * (x + size * 0.46f), SIZE * (top + size * 1.4f),
				180f, 180f, true, paint
			)
		}
		line.style = Paint.Style.FILL
		drawPerson(0.2f, 0.3f, 0.42f, line)
		drawPerson(0.8f, 0.3f, 0.42f, line)
		val gap = Paint(line).apply {
			style = Paint.Style.FILL_AND_STROKE
			strokeWidth = SIZE * 0.1f
			xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
		}
		drawPerson(0.5f, 0.2f, 0.6f, gap)
		drawPerson(0.5f, 0.2f, 0.6f, line)
	}

	/** Badge for the widget, only an outline without [background]. */
	private fun drawSos(foreground: Int, background: Int?): Bitmap = drawSymbol { canvas, line ->
		val inset = SIZE * 0.06f
		line.strokeWidth = SIZE * 0.06f
		line.color = background ?: foreground
		if (background != null) {
			line.style = Paint.Style.FILL_AND_STROKE
		}
		canvas.drawRoundRect(inset, SIZE * 0.2f, SIZE - inset, SIZE * 0.8f, SIZE * 0.12f, SIZE * 0.12f, line)
		drawSosText(canvas, foreground, 0.4f)
	}

	private fun drawSosPin(foreground: Int, background: Int): Bitmap {
		val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(bitmap)
		canvas.drawColor(background)
		drawSosText(canvas, foreground, 0.42f)
		return bitmap
	}

	private fun drawSosText(canvas: Canvas, color: Int, scale: Float) {
		val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			this.color = color
			textSize = SIZE * scale
			textAlign = Paint.Align.CENTER
			typeface = Typeface.DEFAULT_BOLD
		}
		canvas.drawText("SOS", SIZE / 2f, SIZE / 2f - (paint.ascent() + paint.descent()) / 2, paint)
	}

	private fun drawSymbol(draw: (Canvas, Paint) -> Unit): Bitmap {
		val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
		val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
			color = COLOR
			style = Paint.Style.STROKE
			strokeWidth = SIZE * 0.1f
			strokeCap = Paint.Cap.ROUND
			strokeJoin = Paint.Join.ROUND
		}
		draw(Canvas(bitmap), line)
		return bitmap
	}

	private fun degrees(step: Int): Float = step * 360f / STEPS

	override fun query(
		uri: Uri, projection: Array<out String>?, selection: String?,
		selectionArgs: Array<out String>?, sortOrder: String?
	): Cursor? = null

	override fun insert(uri: Uri, values: ContentValues?): Uri? = null

	override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

	override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

	companion object {
		/** Of the app itself, for the widgets and notifications. */
		const val COLOR = 0xFFC2185B.toInt()
		const val SOS_COLOR = 0xFFE00000.toInt()
		private const val GREY = 0xFF8A8A8A.toInt()

		/** Recognizable as SOS, but see-through as long as nobody calls or the alarm is off. */
		private const val SOS_CALM_COLOR = 0x80E00000.toInt()

		// a new number whenever the drawing changes, because the images are cached by name
		private const val PIN = "pin5"
		private const val POINTER = "pointer3"
		private const val AROUND = "around1"
		private const val SPEED = "speed1"
		private const val CLOCK = "clock1"
		private const val LOST = "lost1"
		private const val MESSAGE = "message1"
		private const val BATTERY = "battery1"
		private const val THERE = "there1"
		private const val RIDERS = "riders1"
		private const val PEOPLE = "people1"
		private const val SOS_READY = "sos_ready2"
		private const val SOS_BRIGHT = "sos_bright1"
		private const val SOS_DARK = "sos_dark1"
		private const val SOS_PIN_BRIGHT = "sos_pin_bright1"
		private const val SOS_PIN_DARK = "sos_pin_dark1"
		private const val SIZE = 192

		/** Small, because OsmAnd keeps every image until it ends and there are many combinations. */
		private const val AROUND_SIZE = 80

		private const val STEPS = 16
		private const val NO_DIRECTION = -1

		/** Pin on the map for the rider [name]. */
		fun pin(context: Context, look: Look, name: String): String =
			address(context, "$PIN-${look.code}-${look.letter(name)}", null)

		/** Arrow for the widget in the color the companion has on the map, [direction] in degrees clockwise from the top. */
		fun pointer(context: Context, look: Look, direction: Float?): String =
			address(context, "$POINTER-${look.color.ordinal}", direction)

		/** Colored dots around the own place for the riders, see [GroupDirections.marks]. */
		fun around(context: Context, marks: List<Pair<PinColor, Int>>): String =
			address(context, (listOf(AROUND) + marks.map { (color, sector) -> "${color.ordinal}$sector" }).joinToString("-"), null)

		fun speed(context: Context): String = address(context, SPEED, null)

		fun clock(context: Context): String = address(context, CLOCK, null)

		fun lost(context: Context): String = address(context, LOST, null)

		fun message(context: Context): String = address(context, MESSAGE, null)

		fun battery(context: Context): String = address(context, BATTERY, null)

		fun there(context: Context): String = address(context, THERE, null)

		fun riders(context: Context): String = address(context, RIDERS, null)

		fun people(context: Context): String = address(context, PEOPLE, null)

		/** Steady for the own call for help, blinking for the one of the companion. */
		fun sos(context: Context, sos: Sos, isBright: Boolean): String {
			val kind = when {
				sos.isAlarm -> if (isBright) SOS_BRIGHT else SOS_DARK
				sos.own -> SOS_BRIGHT
				else -> SOS_READY
			}
			return address(context, kind, null)
		}

		fun sosPin(context: Context, isBright: Boolean): String =
			address(context, if (isBright) SOS_PIN_BRIGHT else SOS_PIN_DARK, null)

		/** Icon of a field on the map. [directionTo] tells where a rider is, seen from the own place. */
		fun field(
			context: Context, widget: CompanionWidget, convoy: Convoy, directions: GroupDirections?, directionTo: (Scene) -> Float?
		): String {
			fun pointer(scene: Scene?) = pointer(context, scene?.look ?: Look(), scene?.let(directionTo))
			return when (widget) {
				CompanionWidget.DISTANCE -> if (directions == null) pointer(convoy.shown) else around(context, directions.marks)
				CompanionWidget.SPEED -> speed(context)
				CompanionWidget.AGE -> if (convoy.shown?.lostMinutes == null) clock(context) else lost(context)
				CompanionWidget.MESSAGE -> message(context)
				CompanionWidget.BATTERY -> battery(context)
				CompanionWidget.SOS -> sos(context, convoy.sos, convoy.isBright)
				CompanionWidget.OVERVIEW -> when (convoy.topic) {
					Topic.SOS, Topic.SOS_RUNNING -> sos(context, convoy.sos, convoy.isBright)
					Topic.LOST -> lost(context)
					Topic.RECEIVED, Topic.SENT -> message(context)
					Topic.NONE -> when {
						convoy.isGroup && convoy.featured == null -> riders(context)
						!convoy.isGroup && convoy.shown?.place != null ->
							if (convoy.shown.quietMinutes == null) there(context) else clock(context)
						else -> pointer(convoy.featured ?: convoy.shown)
					}
				}
			}
		}

		private fun address(context: Context, kind: String, direction: Float?): String {
			val step = if (direction == null) NO_DIRECTION
			else (normalizeDegrees(direction) * STEPS / 360f).roundToInt() % STEPS
			return "content://${context.packageName}.images/$kind/$step"
		}
	}
}
