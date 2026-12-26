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

/** What should be visible on the map. */
class Scene(
	val name: String,
	val companion: Report?,
	val trail: Map<Int, Position>,
	val own: Position?,
	/** Last known own direction of travel, also while standing. */
	val ownBearing: Float?,
	val now: Long,
	val sos: Sos = Sos(),
	val messages: MessageState = MessageState(),
	/** Changes with every drawing to let a call for help blink. */
	val isBright: Boolean = false,
	/** Older positions are shown as outdated. */
	val staleAge: Long = CompanionWidget.STALE_AGE,
	/** Minutes without contact, null as long as everything is fine. */
	val lostMinutes: Int? = null,
	val look: Look = Look()
) {
	val topic: Topic = Topic.of(sos, lostMinutes, messages, now)
}

/** What OsmAnd tells about itself. Values are null if OsmAnd does not share them. */
class Surroundings(
	val mapVisible: Boolean? = null,
	val arrival: Arrival? = null,
	val rotation: Int? = null,
	val profile: String? = null,
	val units: Units? = null
)

/**
 * Draws the companion in an installed OsmAnd through its interface for other apps. It works with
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

	private var surroundings = Surroundings()
	private val drawnTrail = HashMap<Int, Position>()
	private var drawnTrailColor: PinColor? = null
	private var drawnPin: AMapPoint? = null
	private var drawnPinText = ""
	private val drawnWidgets = HashMap<CompanionWidget, String>()
	private var skipped = 0

	fun connect(): Boolean =
		context.bindService(Intent(SERVICE).setPackage(packageName), this, Context.BIND_AUTO_CREATE)

	fun close() = context.unbindService(this)

	override fun onServiceConnected(name: ComponentName, service: IBinder) {
		isForgotten = true
		osmand = IOsmAndAidlInterface.Stub.asInterface(service)
	}

	override fun onServiceDisconnected(name: ComponentName) {
		osmand = null
	}

	fun readSurroundings(): Surroundings {
		val osmand = osmand ?: return surroundings
		surroundings = try {
			val info = osmand.appInfo
			val destination = info?.destinationLocation
			val rotation = PreferenceParams("rotate_map")
			val hasRotation = osmand.getPreference(rotation)
			val profile = PreferenceParams("application_mode")
			val hasProfile = osmand.getPreference(profile)
			val units = PreferenceParams("default_metric_system")
			val hasUnits = osmand.getPreference(units)
			Surroundings(
				mapVisible = info?.isMapVisible,
				arrival = if (info == null || destination == null || info.leftTime <= 0) null
				else Arrival(info.leftTime, DestinationMark.of(destination.latitude, destination.longitude)),
				rotation = if (hasRotation) rotation.value?.toIntOrNull() else null,
				profile = if (hasProfile) profile.value else null,
				units = if (hasUnits) Units.ofOsmand(units.value) else null
			)
		} catch (e: Exception) { // OsmAnd is still starting or just ended
			Surroundings()
		}
		return surroundings
	}

	fun draw(scene: Scene): State {
		val osmand = osmand ?: return State.CONNECTING
		return try {
			if (isForgotten) {
				isForgotten = false
				clear() // the last ride may have ended without cleaning up
			}
			if (drawTrail(osmand, scene) && drawPin(osmand, scene) && drawWidgets(osmand, scene)) {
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
			osmand?.removeMapLayer(RemoveMapLayerParams(PIN_LAYER))
			osmand?.removeMapLayer(RemoveMapLayerParams(TRAIL_LAYER))
			CompanionWidget.entries.forEach { osmand?.removeMapWidget(RemoveMapWidgetParams(it.id)) }
			osmand?.removeWidgetGroup(RemoveWidgetGroupParams(WIDGET_GROUP))
		} catch (e: Exception) {
			// OsmAnd ended, so there is nothing left to remove
		}
		forgetDrawn()
	}

	private fun forgetDrawn() {
		drawnTrail.clear()
		drawnPin = null
		drawnPinText = ""
		drawnWidgets.clear()
	}

	private fun drawTrail(osmand: IOsmAndAidlInterface, scene: Scene): Boolean {
		if (scene.look.color != drawnTrailColor) { // OsmAnd keeps the color of points it knows
			if (drawnTrail.isNotEmpty()) {
				osmand.removeMapLayer(RemoveMapLayerParams(TRAIL_LAYER))
				drawnTrail.clear()
			}
			drawnTrailColor = scene.look.color
		}
		for (slot in drawnTrail.keys - scene.trail.keys) {
			osmand.removeMapPoint(RemoveMapPointParams(TRAIL_LAYER, trailId(slot)))
			drawnTrail.remove(slot)
		}
		val changed = scene.trail.filter { drawnTrail[it.key] != it.value }
		if (changed.isEmpty()) {
			return true
		}
		val points = changed.map { (slot, position) ->
			AMapPoint(
				trailId(slot), "", scene.name, texts.get(R.string.trail), TRAIL_LAYER, scene.look.color.background,
				ALatLon(position.latitude, position.longitude), null, null
			)
		}
		val layer = AMapLayer(TRAIL_LAYER, "${scene.name}: ${texts.get(R.string.trail)}", TRAIL_ORDER, points).apply {
			isImagePoints = true
			setCirclePointZoomBounds(9, 22)
			setSmallPointZoomBounds(NEVER, NEVER)
			setBigPointZoomBounds(NEVER, NEVER)
		}
		if (!putLayer(osmand, layer, drawnTrail.isEmpty())) {
			return false
		}
		drawnTrail.putAll(changed)
		return true
	}

	private fun drawPin(osmand: IOsmAndAidlInterface, scene: Scene): Boolean {
		val report = scene.companion ?: return true
		val position = report.position
		val age = scene.now - position.time
		val isStale = age >= scene.staleAge && !scene.sos.isAlarm // a grey pin would hide the call
		val distance = scene.own?.distanceTo(position)

		val direction = MapDirections(surroundings.rotation, scene.ownBearing).ridingDirection(position.bearing)
		val image = if (scene.sos.isAlarm) PinImages.sosPin(context, scene.isBright)
		else PinImages.pin(context, scene.look, scene.name, direction)
		val caption = listOfNotNull(
			if (scene.sos.isAlarm) "SOS" else null, scene.name, messageText(scene), distance?.let { texts.distance(it) },
			if (age >= scene.staleAge) texts.age(age) else null
		).joinToString(" ") { it.replace(' ', NO_BREAK_SPACE) }
		val text = "$caption|$image|$isStale"

		val previous = drawnPin
		if (previous != null && text == drawnPinText && isSamePlace(previous.location, position)) {
			// repeated from time to time to notice when the user switches the extension off
			if (++skipped < REPEAT_AFTER) {
				return true
			}
		}
		skipped = 0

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
			PIN, caption, scene.name, texts.get(R.string.companion), PIN_LAYER, scene.look.color.background,
			pinLocation(previous?.location, position), details,
			mapOf(
				AMapPoint.POINT_IMAGE_URI_PARAM to image,
				AMapPoint.POINT_STALE_LOC_PARAM to isStale.toString()
			)
		)
		val layer = AMapLayer(PIN_LAYER, scene.name, PIN_ORDER, listOf(point)).apply {
			isImagePoints = true
			setCirclePointZoomBounds(0, 5)
			setSmallPointZoomBounds(6, 8)
			setBigPointZoomBounds(9, 22)
		}
		if (!putLayer(osmand, layer, previous == null)) {
			return false
		}
		drawnPin = point
		drawnPinText = text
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

	private fun drawWidgets(osmand: IOsmAndAidlInterface, scene: Scene): Boolean {
		if (drawnWidgets.isEmpty()) {
			val group = AWidgetGroup(WIDGET_GROUP, texts.get(R.string.app_name), texts.get(R.string.widget_group))
			group.setIconNames(WIDGET_GROUP_ICON, WIDGET_GROUP_ICON)
			osmand.addWidgetGroup(AddWidgetGroupParams(group)) // versions without groups list the fields one by one
		}
		return CompanionWidget.entries.all { drawWidget(osmand, scene, it) }
	}

	private fun drawWidget(osmand: IOsmAndAidlInterface, scene: Scene, widget: CompanionWidget): Boolean {
		val content = widget.content(scene, surroundings.arrival, texts)
		val image = when (widget) {
			CompanionWidget.DISTANCE -> PinImages.pointer(context, scene.look, directionToCompanion(scene))
			CompanionWidget.SPEED -> PinImages.speed(context)
			CompanionWidget.LEAD -> PinImages.flag(context)
			CompanionWidget.AGE -> if (scene.lostMinutes == null) PinImages.clock(context) else PinImages.lost(context)
			CompanionWidget.MESSAGE -> PinImages.message(context)
			CompanionWidget.BATTERY -> PinImages.battery(context)
			CompanionWidget.SOS -> PinImages.sos(context, scene.sos, scene.isBright)
			CompanionWidget.OVERVIEW -> when (scene.topic) {
				Topic.SOS, Topic.SOS_RUNNING -> PinImages.sos(context, scene.sos, scene.isBright)
				Topic.LOST -> PinImages.lost(context)
				Topic.RECEIVED, Topic.SENT -> PinImages.message(context)
				Topic.NONE -> PinImages.pointer(context, scene.look, directionToCompanion(scene))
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
			else -> MainActivity::class.java
		}
		val open = Intent(context, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		val field = AMapWidget(
			widget.id, widget.menuIcon, texts.get(widget.title), widget.menuIcon, widget.menuIcon,
			content.value, content.note, WIDGET_ORDER + widget.ordinal, open
		)
		field.groupId = WIDGET_GROUP
		field.setIconUris(image, image, image)
		val isShown = previous != null && osmand.updateMapWidget(UpdateMapWidgetParams(field))
				|| osmand.addMapWidget(AddMapWidgetParams(field))
		if (isShown) {
			drawnWidgets[widget] = drawn
		}
		return isShown
	}

	private fun directionToCompanion(scene: Scene): Float? {
		val position = scene.companion?.position
		return if (position == null || scene.own == null) null
		else MapDirections(surroundings.rotation, scene.ownBearing).directionTo(scene.own, position)
	}

	private fun putLayer(osmand: IOsmAndAidlInterface, layer: AMapLayer, isNew: Boolean): Boolean =
		!isNew && osmand.updateMapLayer(UpdateMapLayerParams(layer)) || osmand.addMapLayer(AddMapLayerParams(layer))

	private fun trailId(slot: Int) = "trail_$slot"

	companion object {
		private const val SERVICE = "net.osmand.aidl.OsmandAidlServiceV2"
		private const val REQUEST_PERMISSIONS = "net.osmand.aidl.REQUEST_PERMISSIONS"

		private const val PIN_LAYER = "konvoi_pin"
		private const val TRAIL_LAYER = "konvoi_trail"
		private const val PIN = "companion"
		private const val WIDGET_GROUP = "konvoi_group"
		private const val WIDGET_GROUP_ICON = "ic_action_motorcycle_dark"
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
