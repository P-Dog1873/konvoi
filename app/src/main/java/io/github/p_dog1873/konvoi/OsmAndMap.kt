// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import net.osmand.aidlapi.IOsmAndAidlInterface
import net.osmand.aidlapi.customization.PreferenceParams
import net.osmand.aidlapi.map.ALatLon
import net.osmand.aidlapi.maplayer.AMapLayer
import net.osmand.aidlapi.maplayer.AddMapLayerParams
import net.osmand.aidlapi.maplayer.RemoveMapLayerParams
import net.osmand.aidlapi.maplayer.UpdateMapLayerParams
import net.osmand.aidlapi.maplayer.point.AMapPoint
import net.osmand.aidlapi.maplayer.point.RemoveMapPointParams
import net.osmand.aidlapi.mapwidget.AMapWidget
import net.osmand.aidlapi.mapwidget.AWidgetGroup
import net.osmand.aidlapi.mapwidget.AddMapWidgetParams
import net.osmand.aidlapi.mapwidget.AddWidgetGroupParams
import net.osmand.aidlapi.mapwidget.RemoveMapWidgetParams
import net.osmand.aidlapi.mapwidget.RemoveWidgetGroupParams
import net.osmand.aidlapi.mapwidget.UpdateMapWidgetParams
import kotlin.math.abs

/** What OsmAnd tells about itself. Values are null if OsmAnd does not share them. */
data class Surroundings(
	val mapVisible: Boolean? = null,
	val arrival: Arrival? = null,
	val rotation: Int? = null,
	/** See [MapDirections]. */
	val turned: Float? = null,
	val profile: String? = null,
	val units: Units? = null
)

/**
 * Draws the other riders in an installed OsmAnd through its interface for other apps. It works with
 * the calls of OsmAnd 5.4, so older and newer versions understand them as well.
 *
 * All methods except [connect] and [close] block and must be called on one background thread.
 */
class OsmAndMap(context: Context, val packageName: String) : ServiceConnection {

	/** Outlives the service, whose connections Android cuts before the map is cleared in the background. */
	private val context: Context = context.applicationContext

	private val texts = Texts(this.context)

	enum class State { CONNECTING, LOCKED, READY }

	@Volatile
	private var osmand: IOsmAndAidlInterface? = null

	/** Set when OsmAnd started anew and forgot everything drawn before. */
	@Volatile
	private var isForgotten = true

	/** Set when Android gave up the connection, because OsmAnd was updated or forced to stop. */
	@Volatile
	private var isCut = false

	private var surroundings = Surroundings()
	private val drawnRiders = HashMap<Int, Drawn>()
	private val drawnWidgets = HashMap<CompanionWidget, String>()

	/** What OsmAnd shows of one rider. Every rider has layers of their own. */
	private class Drawn(number: Int) {
		val pinLayer = pinLayer(number)
		val trailLayer = trailLayer(number)
		val trail = HashMap<Int, Position>()
		var trailColor: PinColor? = null
		var pin: AMapPoint? = null
		var pinText = ""
		var skipped = 0
	}

	fun connect(): Boolean =
		context.bindService(Intent(SERVICE).setPackage(packageName), this, Context.BIND_AUTO_CREATE)

	fun close() {
		try {
			context.unbindService(this)
		} catch (e: IllegalArgumentException) {
			// a failed new connection leaves nothing to end
		}
	}

	/** Android does not do this by itself after [onBindingDied]. */
	private fun reconnect() {
		close()
		isCut = false
		val isConnecting = try {
			connect()
		} catch (e: RuntimeException) {
			false
		}
		if (!isConnecting) {
			isCut = true // OsmAnd is still being installed, so the next drawing tries again
		}
	}

	override fun onServiceConnected(name: ComponentName, service: IBinder) {
		isForgotten = true
		osmand = IOsmAndAidlInterface.Stub.asInterface(service)
	}

	override fun onServiceDisconnected(name: ComponentName) {
		osmand = null
	}

	override fun onBindingDied(name: ComponentName) {
		osmand = null
		isCut = true
	}

	fun readSurroundings(): Surroundings {
		val osmand = osmand ?: return surroundings
		surroundings = try {
			val info = osmand.appInfo
			val destination = info?.destinationLocation
			val profile = PreferenceParams("application_mode")
			val hasProfile = osmand.getPreference(profile)
			val units = PreferenceParams("default_metric_system")
			val hasUnits = osmand.getPreference(units)
			Surroundings(
				mapVisible = info?.isMapVisible,
				arrival = if (info == null || destination == null || info.leftTime <= 0) null
				else Arrival(info.leftTime, DestinationMark.of(destination.latitude, destination.longitude)),
				rotation = surroundings.rotation, // read before every drawing
				turned = surroundings.turned,
				profile = if (hasProfile) profile.value else null,
				units = if (hasUnits) Units.ofOsmand(units.value) else null
			)
		} catch (e: Exception) { // OsmAnd is still starting or just ended
			Surroundings()
		}
		return surroundings
	}

	/** Setting of the current profile, see [MapDirections]. */
	private fun readNumber(osmand: IOsmAndAidlInterface, name: String): Float? {
		val preference = PreferenceParams(name)
		return if (osmand.getPreference(preference)) preference.value?.toFloatOrNull() else null
	}

	private fun readRotation(osmand: IOsmAndAidlInterface): Surroundings {
		val rotation = readNumber(osmand, "rotate_map")?.toInt()
		return surroundings.copy(rotation = rotation, turned = MapDirections.angleSetting(rotation)?.let { readNumber(osmand, it) })
	}

	fun draw(convoy: Convoy): State {
		if (isCut) {
			reconnect()
		}
		val osmand = osmand ?: return State.CONNECTING
		return try {
			if (isForgotten) {
				isForgotten = false
				clear() // the last ride may have ended without cleaning up
			}
			// every time, otherwise the arrows are missing or wrong for a while after the user changes it
			surroundings = readRotation(osmand)
			removeLeft(osmand, convoy)
			val hasDrawnRiders = convoy.present.all { scene ->
				val drawn = drawnRiders.getOrPut(scene.number) { Drawn(scene.number) }
				drawTrail(osmand, scene, drawn) && drawPin(osmand, scene, drawn)
			}
			if (hasDrawnRiders && drawWidgets(osmand, convoy)) {
				State.READY
			} else {
				forgetDrawn()
				State.LOCKED
			}
		} catch (e: Exception) { // OsmAnd is still starting or just ended
			isForgotten = true
			State.CONNECTING
		}
	}

	fun clear() {
		try {
			osmand?.let { osmand -> repeat(Room.MAX_SIZE) { removeRider(osmand, it) } }
			CompanionWidget.entries.forEach { osmand?.removeMapWidget(RemoveMapWidgetParams(it.id)) }
			osmand?.removeWidgetGroup(RemoveWidgetGroupParams(WIDGET_GROUP))
		} catch (e: Exception) {
			// OsmAnd ended, so there is nothing left to remove
		}
		forgetDrawn()
	}

	private fun forgetDrawn() {
		drawnRiders.clear()
		drawnWidgets.clear()
	}

	private fun removeLeft(osmand: IOsmAndAidlInterface, convoy: Convoy) {
		for (number in drawnRiders.keys - convoy.present.map { it.number }.toSet()) {
			removeRider(osmand, number)
			drawnRiders.remove(number)
		}
	}

	private fun removeRider(osmand: IOsmAndAidlInterface, number: Int) {
		osmand.removeMapLayer(RemoveMapLayerParams(pinLayer(number)))
		osmand.removeMapLayer(RemoveMapLayerParams(trailLayer(number)))
	}

	private fun drawTrail(osmand: IOsmAndAidlInterface, scene: Scene, drawn: Drawn): Boolean {
		if (scene.look.color != drawn.trailColor) { // OsmAnd keeps the color of points it knows
			if (drawn.trail.isNotEmpty()) {
				osmand.removeMapLayer(RemoveMapLayerParams(drawn.trailLayer))
				drawn.trail.clear()
			}
			drawn.trailColor = scene.look.color
		}
		for (slot in drawn.trail.keys - scene.trail.keys) {
			osmand.removeMapPoint(RemoveMapPointParams(drawn.trailLayer, trailId(slot)))
			drawn.trail.remove(slot)
		}
		val changed = scene.trail.filter { drawn.trail[it.key] != it.value }
		if (changed.isEmpty()) {
			return true
		}
		val points = changed.map { (slot, position) ->
			AMapPoint(
				trailId(slot), "", scene.name, texts.get(R.string.trail), drawn.trailLayer, scene.look.color.background,
				ALatLon(position.latitude, position.longitude), null, null
			)
		}
		val layer = AMapLayer(drawn.trailLayer, "${scene.name}: ${texts.get(R.string.trail)}", TRAIL_ORDER, points).apply {
			isImagePoints = true
			setCirclePointZoomBounds(9, 22)
			setSmallPointZoomBounds(NEVER, NEVER)
			setBigPointZoomBounds(NEVER, NEVER)
		}
		if (!putLayer(osmand, layer, drawn.trail.isEmpty())) {
			return false
		}
		drawn.trail.putAll(changed)
		return true
	}

	private fun drawPin(osmand: IOsmAndAidlInterface, scene: Scene, drawn: Drawn): Boolean {
		val report = scene.companion ?: return true
		val position = report.position
		val age = scene.now - position.time
		val isStale = age >= scene.staleAge && !scene.sos.isAlarm // a grey pin would hide the call
		val distance = scene.own?.distanceTo(position)

		val image = if (scene.sos.isAlarm) PinImages.sosPin(context, scene.isBright)
		else PinImages.pin(context, scene.look, scene.name)
		val caption = listOfNotNull(
			if (scene.sos.isAlarm) "SOS" else null, scene.name, messageText(scene), distance?.let { texts.distance(it) },
			if (age >= scene.staleAge) texts.age(age) else null
		).joinToString(" ") { it.replace(' ', NO_BREAK_SPACE) }
		val text = "$caption|$image|$isStale"

		val previous = drawn.pin
		if (previous != null && text == drawn.pinText && isSamePlace(previous.location, position)) {
			// repeated from time to time to notice when the user switches the extension off
			if (++drawn.skipped < REPEAT_AFTER) {
				return true
			}
		}
		drawn.skipped = 0

		val details = listOfNotNull(
			if (scene.sos.isAlarm) texts.get(R.string.needs_help, scene.name) else null,
			distance?.let { texts.get(R.string.detail_distance, texts.distance(it)) },
			messageText(scene),
			texts.get(R.string.detail_speed, "${texts.speed(position.speed)} ${texts.speedUnit}"),
			texts.get(R.string.detail_age, texts.age(age)),
			report.battery?.let { texts.get(R.string.detail_battery, texts.get(R.string.percent, it)) },
			texts.arrival(scene.name, surroundings.arrival, report.arrival)
		)
		val point = AMapPoint(
			PIN, caption, scene.name, texts.get(R.string.companion), drawn.pinLayer, scene.look.color.background,
			pinLocation(previous?.location, position), details,
			mapOf(
				AMapPoint.POINT_IMAGE_URI_PARAM to image,
				AMapPoint.POINT_STALE_LOC_PARAM to isStale.toString()
			)
		)
		val layer = AMapLayer(drawn.pinLayer, scene.name, PIN_ORDER, listOf(point)).apply {
			isImagePoints = true
			setCirclePointZoomBounds(0, 5)
			setSmallPointZoomBounds(6, 8)
			setBigPointZoomBounds(9, 22)
		}
		if (!putLayer(osmand, layer, previous == null)) {
			return false
		}
		drawn.pin = point
		drawn.pinText = text
		return true
	}

	private fun messageText(scene: Scene): String? =
		scene.messages.received?.takeIf { scene.now - scene.messages.receivedTime < MESSAGE_SHOWN }?.let { texts.get(R.string.quote, texts.get(it.text)) }

	/**
	 * OsmAnd redraws a point only when it moved by more than a meter. So a new caption at the same
	 * place needs a tiny step aside.
	 */
	private fun pinLocation(previous: ALatLon?, position: Position): ALatLon {
		val step = if (previous == null || !isSamePlace(previous, position)) 0.0
		else if (previous.latitude > position.latitude) -REDRAW_STEP / 2 else REDRAW_STEP / 2
		return ALatLon(position.latitude + step, position.longitude)
	}

	private fun isSamePlace(drawn: ALatLon, position: Position): Boolean =
		abs(drawn.latitude - position.latitude) < REDRAW_STEP && abs(drawn.longitude - position.longitude) < REDRAW_STEP / 2

	private fun drawWidgets(osmand: IOsmAndAidlInterface, convoy: Convoy): Boolean {
		if (drawnWidgets.isEmpty()) {
			val group = AWidgetGroup(WIDGET_GROUP, texts.get(R.string.app_name), texts.get(R.string.widget_group))
			group.setIconNames(WIDGET_GROUP_ICON, WIDGET_GROUP_ICON)
			PinImages.people(context).let { group.setIconUris(it, it) } // OsmAnd's own icon would be white on white here
			osmand.addWidgetGroup(AddWidgetGroupParams(group)) // versions without groups list the fields one by one
		}
		return CompanionWidget.entries.all { drawWidget(osmand, convoy, it) }
	}

	private fun drawWidget(osmand: IOsmAndAidlInterface, convoy: Convoy, widget: CompanionWidget): Boolean {
		val directions = if (convoy.showsDirections) GroupDirections.of(convoy, room(), ::directionToCompanion) else null
		val content = widget.content(convoy, surroundings.arrival, texts, directions)
		val image = when (widget) {
			CompanionWidget.DISTANCE -> if (directions == null) pointer(convoy.shown) else PinImages.around(context, directions.marks)
			CompanionWidget.SPEED -> PinImages.speed(context)
			CompanionWidget.LEAD -> PinImages.flag(context)
			CompanionWidget.AGE -> if (convoy.shown?.lostMinutes == null) PinImages.clock(context) else PinImages.lost(context)
			CompanionWidget.MESSAGE -> PinImages.message(context)
			CompanionWidget.BATTERY -> PinImages.battery(context)
			CompanionWidget.SOS -> PinImages.sos(context, convoy.sos, convoy.isBright)
			CompanionWidget.OVERVIEW -> when (convoy.topic) {
				Topic.SOS, Topic.SOS_RUNNING -> PinImages.sos(context, convoy.sos, convoy.isBright)
				Topic.LOST -> PinImages.lost(context)
				Topic.RECEIVED, Topic.SENT -> PinImages.message(context)
				Topic.NONE -> if (convoy.isGroup && convoy.featured == null) PinImages.riders(context) else pointer(convoy.featured ?: convoy.shown)
			}
		}
		val drawn = "$content|$image"
		val previous = drawnWidgets[widget]
		if (drawn == previous) {
			return true
		}
		val target = when (widget) {
			CompanionWidget.SOS -> SosActivity::class.java
			CompanionWidget.MESSAGE -> MessageActivity::class.java
			CompanionWidget.OVERVIEW -> OverviewActivity::class.java
			else -> if (convoy.isGroup) NextRiderActivity::class.java else MainActivity::class.java
		}
		val open = Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		val field = AMapWidget(
			widget.id, widget.menuIcon, texts.get(widget.title), widget.menuIcon, widget.menuIcon,
			content.value, content.note, WIDGET_ORDER + widget.ordinal, open
		)
		field.groupId = WIDGET_GROUP
		field.setIconUris(null, image, image) // the menus use the icon by its name
		val isShown = previous != null && osmand.updateMapWidget(UpdateMapWidgetParams(field))
				|| osmand.addMapWidget(AddMapWidgetParams(field))
		if (isShown) {
			drawnWidgets[widget] = drawn
		}
		return isShown
	}

	private fun pointer(scene: Scene?): String =
		PinImages.pointer(context, scene?.look ?: Look(), scene?.let { directionToCompanion(it) })

	/** The screen may be turned during the ride, the narrow side is always enough. */
	private fun room(): Float =
		context.resources.configuration.run { GroupDirections.room(smallestScreenWidthDp, fontScale) }

	private fun directionToCompanion(scene: Scene): Float? {
		val position = scene.companion?.position
		return if (position == null || scene.own == null) null
		else MapDirections(surroundings.rotation, scene.ownBearing, scene.gpsBearing, surroundings.turned).directionTo(scene.own, position)
	}

	private fun putLayer(osmand: IOsmAndAidlInterface, layer: AMapLayer, isNew: Boolean): Boolean =
		!isNew && osmand.updateMapLayer(UpdateMapLayerParams(layer)) || osmand.addMapLayer(AddMapLayerParams(layer))

	private fun trailId(slot: Int) = "trail_$slot"

	companion object {
		private const val SERVICE = "net.osmand.aidl.OsmandAidlServiceV2"
		private const val REQUEST_PERMISSIONS = "net.osmand.aidl.REQUEST_PERMISSIONS"

		private const val PIN = "companion"
		private const val WIDGET_GROUP = "konvoi_group"
		private const val WIDGET_GROUP_ICON = "ic_action_group2"
		private const val WIDGET_ORDER = 5
		private const val TRAIL_ORDER = 5.4f
		private const val PIN_ORDER = 5.6f
		private const val NEVER = 99
		private const val BROWSE_PROFILE = "default" // shows the map only, cannot navigate
		private const val CAR_PROFILE = "car"
		private const val REPEAT_AFTER = 5
		private const val MESSAGE_SHOWN = 5 * 60_000L
		private const val REDRAW_STEP = 0.00004

		/** Keeps number and unit in one line when OsmAnd wraps a long caption. */
		private const val NO_BREAK_SPACE = '\u00A0'

		/** OsmAnd apps this extension can draw in, preferred one first. */
		private val PACKAGES = listOf("net.osmand.plus", "net.osmand", "net.osmand.huawei", "net.osmand.dev")

		private fun pinLayer(number: Int) = "konvoi_pin_$number"

		private fun trailLayer(number: Int) = "konvoi_trail_$number"

		fun installedPackages(context: Context): List<String> =
			PACKAGES.filter { context.packageManager.getLaunchIntentForPackage(it) != null }

		/** The selected OsmAnd if it is still installed, otherwise the preferred one. */
		fun targetPackage(context: Context, selected: String?): String? =
			installedPackages(context).let { installed -> selected?.takeIf { it in installed } ?: installed.firstOrNull() }

		/** Lets OsmAnd ride to a place. If a route is active, OsmAnd asks before it replaces it. */
		fun routeTo(packageName: String, place: Position, name: String, profile: String?): Intent {
			val uri = Uri.Builder().scheme("osmand.api").authority("navigate")
				.appendQueryParameter("dest_lat", place.latitude.toString())
				.appendQueryParameter("dest_lon", place.longitude.toString())
				.appendQueryParameter("dest_name", name)
				.appendQueryParameter("profile", profile?.takeIf { it.isNotEmpty() && it != BROWSE_PROFILE } ?: CAR_PROFILE)
				.build()
			return Intent(Intent.ACTION_VIEW, uri).setPackage(packageName)
		}

		/** Moves the map of OsmAnd to a place, where it stays until the rider goes back to the own one. */
		fun showPlace(packageName: String, place: Position): Intent {
			val uri = Uri.Builder().scheme("osmand.api").authority("show_location")
				.appendQueryParameter("lat", place.latitude.toString())
				.appendQueryParameter("lon", place.longitude.toString())
				.build()
			return Intent(Intent.ACTION_VIEW, uri).setPackage(packageName)
		}

		/**
		 * Question of OsmAnd 5.5 and newer whether it may be used by this extension, null for older
		 * ones. The answer covers drawing, the remaining route time and the rotation of the map.
		 */
		fun permissionRequest(context: Context, packageName: String): Intent? = Intent(REQUEST_PERMISSIONS)
			.setPackage(packageName)
			.putExtra("groups", arrayOf("map", "location", "settings"))
			.takeIf { it.resolveActivity(context.packageManager) != null }
	}
}
