// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/** Keeps the own GPS, the link to the other riders and the drawing in OsmAnd going during a ride. */
class CompanionService : Service(), CompanionLink.Listener, LocationListener {

	private val handler = Handler(Looper.getMainLooper())
	private val pace = UpdatePace()
	private lateinit var preferences: Preferences
	private lateinit var texts: Texts
	private lateinit var locationManager: LocationManager
	private lateinit var powerManager: PowerManager

	private var worker: HandlerThread? = null
	private var workerHandler: Handler? = null
	private var map: OsmAndMap? = null
	private var link: CompanionLink? = null
	private var wakeLock: PowerManager.WakeLock? = null
	private val filter = StampFilter()
	private var reportedProblem: StampFilter.Problem? = null

	private var groupPackets: GroupPackets? = null
	private var riders = Riders(listOf(Rider("", Look())))

	/** Number of the rider whose values the fields show. */
	private var picked = 0

	/** Right after a tap. */
	private var isPicking = false
	private val farthestRider = FarthestRider()
	private var recorder: Recorder? = null
	private var own: Position? = null
	private var ownBearing: Float? = null

	/** Also while standing, see [MapDirections]. */
	private var gpsBearing: Float? = null
	private var surroundings = Surroundings()
	private var updates = 0
	private var isUpdating = false
	private var isLeaving = false
	private var isFinishing = false
	private var farewellClock = 0L

	/** Waits that long for the others to confirm the farewell, 0 if there is no need to. */
	private var longestFarewell = 0L
	private var newsTime: Long? = null
	private var notificationText = ""
	private var checks = 0
	private var drawDuration = 0L

	private val update = Runnable { update() }
	private val contactCheck = Runnable { checkContact() }
	private val farewellCheck = Runnable { checkFarewell() }
	private val pickEnd = Runnable { endPick() }

	override fun onBind(intent: Intent?): IBinder? = null

	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
		when (intent?.action) {
			ACTION_STOP -> end()
			ACTION_SOS_ON -> if (link == null) stopSelf() else changeSos { it.called() }
			ACTION_SOS_OFF -> if (link == null) stopSelf() else changeSos { it.ended() }
			ACTION_SOS_DISMISS -> if (link == null) stopSelf() else changeSos { it.dismissed() }
			ACTION_MUTE -> if (link == null) stopSelf() else notifications().cancel(ALARM)
			ACTION_READ -> if (link == null) stopSelf() else markRead()
			ACTION_MESSAGE -> if (link == null) stopSelf() else sendMessage(messageOf(intent))
			ACTION_NEXT -> if (link == null) stopSelf() else showNext()
			ACTION_OUT -> if (link == null) stopSelf() else giveUp(intent.getIntExtra(EXTRA_CODE, 0))
			else -> if (link == null) begin()
		}
		return START_NOT_STICKY
	}

	/** Says goodbye first, otherwise the others get a warning or a call for help goes on there. */
	private fun end() {
		if (link == null) {
			stopSelf()
		} else if (own == null) {
			finish()
		} else if (!isLeaving) {
			isLeaving = true
			changeSos { it.ended() }
			offer()
			if (longestFarewell > 0) {
				farewellClock = SystemClock.elapsedRealtime()
				CompanionStatus.isLeaving = true
				CompanionStatus.companion = getString(R.string.leaving)
				CompanionStatus.notifyChanged()
				updateNotification()
				handler.postDelayed(farewellCheck, FAREWELL_CHECK)
			} else {
				handler.postDelayed({ offer() }, FAREWELL_REPEAT) // the first one may come too early for the link
				handler.postDelayed({ finish() }, FAREWELL_DURATION)
			}
		} else if (longestFarewell > 0) {
			finish() // the rider does not want to wait
		}
	}

	/** By radio a single farewell gets lost too easily, so it is repeated until everybody has confirmed it. */
	private fun checkFarewell() {
		offer()
		val hasTime = SystemClock.elapsedRealtime() - farewellClock < longestFarewell
		if (hasTime && !riders.hasEverybodySeenFarewell) {
			handler.postDelayed(farewellCheck, FAREWELL_CHECK)
		} else {
			RideLog.note("farewell confirmed: ${riders.hasEverybodySeenFarewell}")
			finish()
		}
	}

	private fun finish() {
		val link = link ?: return
		if (!isFinishing) {
			isFinishing = true
			handler.removeCallbacks(farewellCheck)
			link.finish { stopSelf() }
		}
	}

	private fun begin() {
		preferences = Preferences(this)
		texts = Texts(this)
		locationManager = getSystemService(LocationManager::class.java)
		powerManager = getSystemService(PowerManager::class.java)
		preferences.forgetFutureStamps(System.currentTimeMillis())
		if (preferences.writesLog) {
			RideLog.open(this, preferences)
		}

		val room = if (preferences.ridesInGroup) preferences.usableRoom else null
		riders = createRiders(room)
		picked = riders.all.first().number
		val link = createLink(room)
		showInForeground(preferences.rideLink?.usesHeltec == true && hasBluetoothPermission(this))
		if (link == null) {
			stopSelf()
			return
		}
		this.link = link
		recorder = Recorder(this, preferences) {
			handler.post {
				if (this.link != null) {
					showHint(RECORDING, getString(R.string.recording_failed), MainActivity::class.java)
				}
			}
		}.also { it.check() }
		showRiders()
		CompanionStatus.isRunning = true
		CompanionStatus.companion = getString(R.string.no_position)
		keepAwake()
		startLocation()
		link.start(this)
		handler.postDelayed(contactCheck, CONTACT_CHECK)

		val worker = HandlerThread("osmand").also { it.start() }
		this.worker = worker
		workerHandler = Handler(worker.looper)
		val target = OsmAndMap.targetPackage(this, preferences.osmandPackage)
		if (target == null) {
			CompanionStatus.osmand = getString(R.string.osmand_missing)
		} else {
			CompanionStatus.osmand = getString(R.string.osmand_connecting)
			map = OsmAndMap(this, target).also { it.connect() }
			requestUpdate()
		}
		CompanionStatus.notifyChanged()
	}

	/** Timers stand still while the phone sleeps, but a call for help has to be repeated in the pocket as well. */
	@SuppressLint("WakelockTimeout") // released with the end of the ride
	private fun keepAwake() {
		wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "konvoi:ride").also { it.acquire() }
	}

	private fun createRiders(room: StoredRoom?): Riders {
		if (room != null) {
			val members = room.room.members.mapIndexed { number, member -> Rider(member.name, member.look, number) }
			return Riders(members.filter { it.number != room.ownNumber }, true)
		}
		if (preferences.linkType != LinkType.SIMULATION) {
			return Riders(listOf(Rider(preferences.companionName ?: getString(R.string.companion), preferences.companionLook)))
		}
		val count = preferences.simulatedRiders
		return if (count == 1) Riders(listOf(Rider(getString(R.string.companion), preferences.ownLook)))
		else Riders(SimulatedLink.group(count, preferences.ownLook), true)
	}

	private fun createLink(room: StoredRoom?): CompanionLink? {
		val type = preferences.linkType
		if (type == LinkType.SIMULATION) {
			return SimulatedLink(this, handler, preferences, riders.all)
		}
		// the main screen asks for everything needed before it starts the service
		val way = preferences.rideLink ?: return null
		val key = (if (preferences.ridesInGroup) room?.key else preferences.key) ?: return null
		val packets = if (room == null) {
			PairPackets(key, preferences.senderId, preferences::nextStamp, filter)
		} else {
			GroupPackets(key, room.room.id, room.ownNumber, preferences::nextStamp).also { groupPackets = it }
		}
		val links = LinkedHashMap<String, CompanionLink>()
		if (way.usesInternet) {
			if (preferences.hasWrongServer) {
				return null
			}
			links["Internet"] = InternetLink(this, handler, preferences, InternetLink.topicOf(key), packets)
		}
		if (way.usesHeltec) {
			val address = preferences.heltecAddress
			if (address == null || !hasBluetoothPermission(this)) {
				return null
			}
			val group = room?.let { HeltecLink.Group(it.room.beat, it.room.members.size, it.ownNumber) }
			links["Heltec"] = HeltecLink(this, handler, preferences, address, packets, group)
			longestFarewell = if (group == null) 0 else group.beat.seconds * 1000L * FAREWELL_ROUNDS + FAREWELL_DURATION
		}
		return links.values.singleOrNull() ?: CombinedLink(links)
	}

	override fun onDestroy() {
		handler.removeCallbacks(update)
		handler.removeCallbacks(contactCheck)
		handler.removeCallbacks(pickEnd)
		handler.removeCallbacks(farewellCheck)
		if (link != null) {
			RideLog.summarize(describeState())
			RideLog.note("ride ended")
			RideLog.close()
		}
		recorder?.close()
		recorder = null
		link?.stop()
		link = null
		wakeLock?.release()
		wakeLock = null
		if (::locationManager.isInitialized) {
			locationManager.removeUpdates(this)
		}
		val map = map
		workerHandler?.post {
			map?.clear()
			map?.close()
		}
		worker?.quitSafely()
		for (id in listOf(ALARM, OWN_DISTANCE, PROBLEM, RECORDING)) {
			notifications().cancel(id)
		}
		for (rider in riders.all) {
			listOf(MESSAGE, DISTANCE, CONTACT).forEach { notifications().cancel(idFor(it, rider)) }
		}
		CompanionStatus.isRunning = false
		CompanionStatus.isLeaving = false
		CompanionStatus.convoy = null
		CompanionStatus.isLocked = false
		CompanionStatus.osmand = ""
		CompanionStatus.link = ""
		CompanionStatus.companion = ""
		CompanionStatus.notifyChanged()
		super.onDestroy()
	}

	@SuppressLint("MissingPermission") // checked before the service starts
	private fun startLocation() {
		val hasFused = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
				&& locationManager.hasProvider(LocationManager.FUSED_PROVIDER)
		val provider = when {
			hasFused -> LocationManager.FUSED_PROVIDER
			LocationManager.GPS_PROVIDER in locationManager.allProviders -> LocationManager.GPS_PROVIDER
			LocationManager.NETWORK_PROVIDER in locationManager.allProviders -> LocationManager.NETWORK_PROVIDER // tablets
			else -> return
		}
		val last = locationManager.getLastKnownLocation(provider)
		if (last != null && System.currentTimeMillis() - timeOf(last) < MAX_FIRST_AGE) {
			onLocationChanged(last)
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			val request = LocationRequest.Builder(LOCATION_INTERVAL)
				.setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
				.build()
			locationManager.requestLocationUpdates(provider, request, mainExecutor, this)
		} else {
			locationManager.requestLocationUpdates(provider, LOCATION_INTERVAL, 0f, this)
		}
	}

	override fun onLocationChanged(location: Location) {
		val isMoving = location.hasBearing() && location.speed > MIN_SPEED
		val position = Position(
			location.latitude, location.longitude, location.speed,
			if (isMoving) location.bearing else null, timeOf(location)
		)
		own = position
		recorder?.onPosition(position, location.hasAccuracy() && location.accuracy < MAX_TRACK_ERROR)
		RideLog.count("GPS")
		position.bearing?.let { ownBearing = it }
		if (location.hasBearing() && location.bearing != 0f) { // OsmAnd ignores zero as well
			gpsBearing = location.bearing
		}
		offer()
	}

	/** In the time of this phone. The one of the satellites differs if the clock is wrong, and fresh positions looked old. */
	private fun timeOf(location: Location): Long =
		System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000

	private fun offer() {
		val position = own ?: return
		val own = Report(
			position, surroundings.arrival, battery = battery(), name = preferences.ownName, isLeaving = isLeaving, look = preferences.ownLook
		)
		link?.offer(riders.complete(own, System.currentTimeMillis()))
	}

	private fun battery(): Int? =
		getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }

	private fun isUrgent(): Boolean =
		isCalling() || newsTime?.let { SystemClock.elapsedRealtime() - it < NEWS_DURATION } ?: false

	/** Something is on its way that not everybody has confirmed yet. */
	private fun isCalling(): Boolean = riders.isCalling || riders.outgoing(System.currentTimeMillis()) != 0

	/** Sends the news at once and keeps repeating them for a while. */
	private fun spreadNews() {
		newsTime = SystemClock.elapsedRealtime()
		offer()
		requestUpdate()
	}

	private fun messageOf(intent: Intent): Message? =
		intent.getStringExtra(EXTRA_TEXT)?.let { OwnMessage.of(it) } ?: QuickMessage.of(intent.getIntExtra(EXTRA_CODE, 0))

	private fun sendMessage(message: Message?) {
		riders.send(message, System.currentTimeMillis())
		if (message == null) {
			riders.all.forEach { notifications().cancel(idFor(MESSAGE, it)) }
		} else {
			RideLog.note("message sent")
			recorder?.onMessage(message.words(texts), own, System.currentTimeMillis())
		}
		showRiders()
		spreadNews()
	}

	private fun markRead() {
		riders.markRead()
		riders.all.forEach { notifications().cancel(idFor(MESSAGE, it)) }
		showRiders()
		requestUpdate()
	}

	/** Lets the fields show the next rider, the one for the direction only for a moment. */
	private fun showNext() {
		picked = riders.after(picked)?.number ?: return
		isPicking = true
		handler.removeCallbacks(pickEnd)
		handler.postDelayed(pickEnd, PICK_DURATION)
		showRiders()
		requestUpdate()
	}

	private fun endPick() {
		isPicking = false
		showRiders()
		requestUpdate()
	}

	private fun distances(): Map<Int, Double> {
		val own = own ?: return emptyMap()
		return riders.all.filter { !it.hasLeft }.mapNotNull { rider -> rider.report?.let { rider.number to own.distanceTo(it.position) } }.toMap()
	}

	/** This rider does not expect somebody any more who disappeared without a farewell. */
	private fun giveUp(number: Int) {
		val rider = riders[number] ?: return
		rider.leave()
		rider.contactText = null
		notifications().cancel(idFor(CONTACT, rider))
		changeSos(listOf(rider)) { it.copy(companion = false, isDismissed = false) }
		RideLog.change(logName(rider), "given up")
		showRiders()
		requestUpdate()
	}

	/** @param change what happens to the calls for help between this rider and the [affected] ones */
	private fun changeSos(affected: List<Rider> = riders.all, change: (Sos) -> Sos) {
		var hasNews = false
		var isNewAlarm = false
		var hasChanged = false
		val hadAlarm = riders.hasAlarm
		for (rider in affected) {
			val old = rider.sos
			val new = change(old)
			rider.sos = new
			hasChanged = hasChanged || new != old
			hasNews = hasNews || new.own != old.own || new.companion != old.companion
			if (new.isAlarm && (!old.isAlarm || new.companionNumber != old.companionNumber)) {
				isNewAlarm = true
				picked = rider.number
			}
		}
		if (!hasChanged) {
			return
		}
		filter.isHeld = riders.hasAlarm
		showRiders()
		val all = riders.all
		RideLog.change(
			"SOS", "own ${riders.isCalling}, confirmed ${all.count { it.sos.isReceived }}, " +
					"companions ${all.count { it.sos.companion }}, alarms ${all.count { it.sos.isAlarm }}"
		)
		if (hasNews) {
			spreadNews()
		}
		if (isNewAlarm) {
			showAlarm()
		} else if (!riders.hasAlarm) {
			notifications().cancel(ALARM)
		} else if (hadAlarm && hasNews && notifications().activeNotifications.any { it.id == ALARM }) {
			showAlarm() // one of several calls is over, muted ones stay silent
		}
		requestUpdate()
		CompanionStatus.notifyChanged()
	}

	// called by Android up to version 10, where they have no default implementation
	@Deprecated("Deprecated in Java")
	override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
	override fun onProviderEnabled(provider: String) = Unit
	override fun onProviderDisabled(provider: String) = Unit

	override fun onReport(report: Report, number: Int) {
		val rider = riders[number] ?: return
		val hasJustLeft = rider.onReport(report, SystemClock.elapsedRealtime())
		if (preferences.linkType != LinkType.SIMULATION && !preferences.ridesInGroup) {
			report.name?.let { preferences.companionName = it }
			report.look?.let { preferences.companionLook = it }
		}
		showWhetherThere(rider, report, hasJustLeft)
		val now = System.currentTimeMillis()
		rider.messages.onReport(report, now)?.let {
			RideLog.note("message received")
			showHint(idFor(MESSAGE, rider), "${rider.name}: ${it.words(Texts(this))}", MessageActivity::class.java)
			spreadNews()
		}
		if (rider.messages.state.received == null) {
			notifications().cancel(idFor(MESSAGE, rider))
		}
		checkDistance(now)
		changeSos(listOf(rider)) { it.after(report) }
		if (report.hasSeenSos && !rider.sos.own) {
			newsTime = SystemClock.elapsedRealtime() // the rider missed the end of the own call
		}
		showRiders()
	}

	private fun showWhetherThere(rider: Rider, report: Report, hasJustLeft: Boolean) {
		if (!report.isLeaving) {
			RideLog.change(logName(rider), "there")
			if (rider.contactText != null) {
				rider.contactText = null
				notifications().cancel(idFor(CONTACT, rider))
			}
		} else {
			filter.release()
			RideLog.change(logName(rider), "ended the ride")
			if (hasJustLeft) {
				showContact(rider, getString(R.string.contact_ended, rider.name), null, false)
			}
		}
	}

	private fun logName(rider: Rider) = if (riders.all.size == 1) "companion" else "rider ${rider.number}"

	/** Every rider has notifications of their own. */
	private fun idFor(notification: Int, rider: Rider) = notification + rider.number * NOTIFICATIONS_PER_RIDER

	private fun checkContact() {
		val link = link ?: return
		handler.postDelayed(contactCheck, CONTACT_CHECK)
		offer() // without GPS nothing else would tell the others that this phone is still there
		checkProblem()
		if (++checks % CHECKS_PER_MINUTE == 0) {
			RideLog.summarize(describeState())
		}
		for (rider in riders.all) {
			val minutes = rider.lostMinutes(SystemClock.elapsedRealtime(), link.longestPause) ?: continue
			RideLog.change(logName(rider), "lost")
			val text = getString(R.string.contact_lost, rider.name, minutes)
			val wasRemoved = rider.contactText != null && notifications().activeNotifications.none { it.id == idFor(CONTACT, rider) }
			if (text != rider.contactText && !wasRemoved) {
				showContact(rider, text, routeTo(rider), preferences.hasContactSound)
			}
		}
	}

	/** Sounds once for each kind of problem, the main screen shows it all the time. */
	private fun checkProblem() {
		val problem = problem(System.currentTimeMillis()) ?: return
		if (problem != reportedProblem) {
			reportedProblem = problem
			RideLog.note("problem: $problem")
			showHint(PROBLEM, getString(textOf(problem)), MainActivity::class.java)
		}
	}

	private fun problem(now: Long): StampFilter.Problem? = groupPackets?.problem(now) ?: filter.problem(now)

	/** For the log, so without anything that tells where the riders are. */
	private fun describeState(): String {
		val now = System.currentTimeMillis()
		val hasLocation = Build.VERSION.SDK_INT < Build.VERSION_CODES.P || locationManager.isLocationEnabled
		val state = listOf(
			"battery ${battery()} %",
			"screen ${if (powerManager.isInteractive) "on" else "off"}",
			"power save ${powerManager.isPowerSaveMode}",
			"location ${if (!hasLocation) "off" else own?.let { "${(now - it.time) / 1000} s old" } ?: "missing"}",
			"last report ${riders.all.joinToString("/") { rider -> rider.place?.let { "${(now - it.time) / 1000} s old" } ?: "missing" }}",
			"longest gap ${riders.all.joinToString("/") { "${it.takeLongestGap() / 1000}" }} s",
			"map visible ${surroundings.mapVisible}",
			"drawing $drawDuration ms"
		)
		return state.joinToString(", ")
	}

	private fun textOf(problem: StampFilter.Problem): Int = when (problem) {
		StampFilter.Problem.CLOCK -> if (preferences.ridesInGroup) R.string.room_clock else R.string.problem_clock
		StampFilter.Problem.OTHER_ROOM -> R.string.problem_other_room
		StampFilter.Problem.THIRD_PHONE -> R.string.problem_third_phone
	}

	/** Why the others do not see this rider, null if everything is fine. */
	private fun locationProblem(now: Long): String? {
		val own = own
		val isGroup = riders.all.size > 1
		return when {
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !locationManager.isLocationEnabled ->
				getString(if (isGroup) R.string.location_off_group else R.string.location_off)
			own == null -> getString(R.string.location_missing)
			now - own.time > CompanionWidget.STALE_AGE ->
				if (isGroup) getString(R.string.location_old_group) else getString(R.string.location_old, riders.all.first().name)
			else -> null
		}
	}

	/** Slow radio settings bring a report only every few minutes, that is no reason to doubt it. */
	private fun staleAge(): Long = maxOf(CompanionWidget.STALE_AGE, (link?.longestPause ?: 0) * 3 / 2)

	private fun routeTo(rider: Rider): PendingIntent? {
		val place = rider.place ?: return null
		val target = OsmAndMap.targetPackage(this, preferences.osmandPackage) ?: return null
		val route = OsmAndMap.routeTo(target, place, rider.name, surroundings.profile).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		return PendingIntent.getActivity(this, ROUTE_REQUEST + rider.number, route, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
	}

	private fun checkDistance(now: Long) {
		for (loss in riders.losses(own ?: return, now, staleAge(), preferences.warnDistance)) {
			val distance = texts.distance(loss.distance)
			val rider = loss.rider
			val text = when {
				rider == null -> getString(R.string.distance_lost_own, distance)
				riders.present.size > 1 -> getString(R.string.distance_lost_group, rider.name, distance)
				else -> getString(R.string.distance_lost, rider.name, distance)
			}
			showHint(if (rider == null) OWN_DISTANCE else idFor(DISTANCE, rider), text, MainActivity::class.java)
		}
	}

	override fun onStatus(text: String) {
		if (text != CompanionStatus.link) {
			CompanionStatus.link = text
			CompanionStatus.notifyChanged()
		}
	}

	private fun requestUpdate() {
		if (!isUpdating) { // otherwise the next one follows by itself
			handler.removeCallbacks(update)
			handler.post(update)
		}
	}

	private fun convoy(now: Long, isBright: Boolean): Convoy {
		val clock = SystemClock.elapsedRealtime()
		val staleAge = staleAge()
		val scenes = riders.all.map { rider ->
			Scene(
				rider.name, rider.report, if (preferences.showsTrail) rider.trail(now) else emptyMap(), own, ownBearing, now,
				rider.sos, rider.messages.state, isBright, staleAge,
				link?.let { rider.lostMinutes(clock, it.longestPause) }, rider.look, rider.number, rider.hasLeft, gpsBearing,
				rider.silence(clock)
			)
		}
		return Convoy(scenes, picked, farthestRider.current(distances()), isPicking)
	}

	/** For the windows, whenever something changes. */
	private fun showRiders() {
		CompanionStatus.convoy = convoy(System.currentTimeMillis(), false)
	}

	private fun update() {
		val map = map ?: return
		isUpdating = true
		if (isUrgent()) {
			offer() // without GPS nothing else would repeat the call
		}
		val now = System.currentTimeMillis()
		val convoy = convoy(now, updates % 2 == 0)
		// a hidden map is checked every time, so the normal pace is back soon after it is shown again
		val every = if (preferences.updateSeconds > LONG_PAUSE) 1 else SURROUNDINGS_EVERY
		val readsSurroundings = updates++ % every == 0 || surroundings.mapVisible == false
		workerHandler?.post {
			val start = SystemClock.elapsedRealtime()
			val state = map.draw(convoy)
			val duration = SystemClock.elapsedRealtime() - start
			val newSurroundings = if (readsSurroundings) map.readSurroundings() else null
			handler.post { onUpdated(convoy, state, duration, newSurroundings) }
		}
	}

	private fun onUpdated(convoy: Convoy, state: OsmAndMap.State, duration: Long, newSurroundings: Surroundings?) {
		isUpdating = false
		if (link == null) {
			return // stopped in the meantime
		}
		newSurroundings?.let {
			surroundings = it
			CompanionStatus.profile = it.profile
			if (it.units != null && it.units != preferences.units) {
				preferences.units = it.units
			}
		}
		pace.onUpdated(duration)
		drawDuration = duration
		RideLog.count("drawn")
		RideLog.change("OsmAnd", "$state, rotation ${surroundings.rotation}")
		if (convoy.messages.sent != null) {
			RideLog.change("own message", resources.getResourceEntryName(convoy.messages.progress(convoy.now)))
		}
		val heat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) powerManager.currentThermalStatus else 0
		val isBlinking = riders.hasAlarm && powerManager.isInteractive && surroundings.mapVisible != false
		val normal = pace.interval(
			preferences.updateSeconds * 1000L, powerManager.isInteractive, surroundings.mapVisible,
			powerManager.isPowerSaveMode, heat
		)
		val interval = when {
			isBlinking -> BLINK_INTERVAL
			isCalling() -> normal.coerceAtMost(CALL_INTERVAL)
			else -> normal
		}
		handler.postDelayed(update, interval)

		CompanionStatus.osmand = when (state) {
			OsmAndMap.State.CONNECTING -> getString(R.string.osmand_connecting)
			OsmAndMap.State.LOCKED -> getString(R.string.osmand_locked)
			OsmAndMap.State.READY -> getString(R.string.osmand_ready, interval / 1000, duration)
		}
		CompanionStatus.isLocked = state == OsmAndMap.State.LOCKED
		CompanionStatus.companion = describe(convoy)
		CompanionStatus.convoy = convoy
		CompanionStatus.notifyChanged()
		updateNotification()
	}

	private fun describe(convoy: Convoy): String {
		if (CompanionStatus.isLeaving) {
			return getString(R.string.leaving)
		}
		val problems = listOfNotNull(locationProblem(convoy.now), problem(convoy.now)?.let { getString(textOf(it)) })
		if (convoy.isGroup) {
			val calls = convoy.alarms.map { getString(R.string.needs_help, it.name) }
			val attendance = convoy.attendance(texts).toList().joinToString(Scene.SEPARATOR)
			return (calls + attendance + convoy.present.map { it.line(texts) } + problems).joinToString("\n")
		}
		val scene = convoy.present.first()
		val report = scene.companion ?: return (problems + getString(R.string.no_position)).joinToString("\n")
		val call = if (scene.sos.isAlarm) getString(R.string.needs_help, scene.name) else null
		val arrival = texts.arrival(scene.name, surroundings.arrival, report.arrival)
		return (listOfNotNull(call, scene.line(texts), arrival) + problems).joinToString("\n")
	}

	private fun showInForeground(usesBluetooth: Boolean) {
		val channel = NotificationChannel(CHANNEL, getString(R.string.channel_ride), NotificationManager.IMPORTANCE_LOW)
		notifications().createNotificationChannel(channel)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			val bluetooth = if (usesBluetooth) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
			startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or bluetooth)
		} else {
			startForeground(NOTIFICATION, notification())
		}
	}

	private fun notifications() = getSystemService(NotificationManager::class.java)

	/** Sounds once, for messages and the distance. */
	private fun showHint(id: Int, text: String, target: Class<*>) {
		val channel = NotificationChannel(HINT_CHANNEL, getString(R.string.channel_hints), NotificationManager.IMPORTANCE_HIGH)
		channel.enableVibration(true)
		notifications().createNotificationChannel(channel)
		val open = PendingIntent.getActivity(
			this, HINT_REQUEST + id, Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE
		)
		val hint = Notification.Builder(this, HINT_CHANNEL)
			.setSmallIcon(R.drawable.ic_companion)
			.setColor(PinImages.COLOR)
			.setContentTitle(text)
			.setContentIntent(open)
			.setAutoCancel(true)
			.setTimeoutAfter(HINT_DURATION)
			.build()
		notifications().notify(id, hint)
	}

	/** Appears over the map. Later changes of the text stay silent. */
	private fun showContact(rider: Rider, text: String, route: PendingIntent?, hasSound: Boolean) {
		rider.contactText = text
		// Android does not let an app change the sound of a channel later
		val channel = if (hasSound) {
			NotificationChannel(CONTACT_CHANNEL, getString(R.string.channel_contact), NotificationManager.IMPORTANCE_HIGH)
				.apply { enableVibration(true) }
		} else {
			NotificationChannel(QUIET_CONTACT_CHANNEL, getString(R.string.channel_contact_quiet), NotificationManager.IMPORTANCE_HIGH)
				.apply { setSound(null, null) }
		}
		notifications().createNotificationChannel(channel)
		val open = PendingIntent.getActivity(
			this, HINT_REQUEST + idFor(CONTACT, rider), Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
			PendingIntent.FLAG_IMMUTABLE
		)
		val hint = Notification.Builder(this, channel.id)
			.setSmallIcon(R.drawable.ic_companion)
			.setColor(PinImages.COLOR)
			.setContentTitle(text)
			.setContentIntent(open)
			.setOnlyAlertOnce(true)
		if (route != null) {
			hint.addAction(Notification.Action.Builder(null as Icon?, getString(R.string.sos_route, rider.name), route).build())
		}
		notifications().notify(idFor(CONTACT, rider), hint.build())
	}

	/** Sounds and vibrates until it is muted, because a phone on the handlebar is easily overlooked. */
	private fun showAlarm() {
		val channel = NotificationChannel(ALARM_CHANNEL, getString(R.string.channel_sos), NotificationManager.IMPORTANCE_HIGH).apply {
			setSound(
				RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
				AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
			)
			enableVibration(true)
			vibrationPattern = longArrayOf(0, 800, 400, 800, 400, 800)
		}
		notifications().createNotificationChannel(channel)
		val open = PendingIntent.getActivity(
			this, 2, Intent(this, SosActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE
		)
		val mute = PendingIntent.getService(
			this, 3, Intent(this, CompanionService::class.java).setAction(ACTION_MUTE), PendingIntent.FLAG_IMMUTABLE
		)
		val callers = riders.all.filter { it.sos.isAlarm }.map { it.name }
		val title = getString(if (callers.size > 1) R.string.needs_help_many else R.string.needs_help, callers.joinToString())
		val alarm = Notification.Builder(this, ALARM_CHANNEL)
			.setSmallIcon(R.drawable.ic_companion)
			.setColor(PinImages.SOS_COLOR)
			.setCategory(Notification.CATEGORY_ALARM)
			.setContentTitle(title)
			.setContentText(getString(R.string.alarm_details))
			.setContentIntent(open)
			.addAction(Notification.Action.Builder(null as Icon?, getString(R.string.sos_mute), mute).build())
			.build()
		alarm.flags = alarm.flags or Notification.FLAG_INSISTENT
		notifications().notify(ALARM, alarm)
	}

	private fun updateNotification() {
		if (CompanionStatus.companion != notificationText) {
			notificationText = CompanionStatus.companion
			notifications().notify(NOTIFICATION, notification())
		}
	}

	/**
	 * Asks Android 16 and newer to keep it on top and to show its icon next to the clock. Without a text
	 * and a time the icon stays alone there. Older versions ignore that.
	 */
	private fun notification(): Notification {
		val text = notificationText.ifEmpty { getString(R.string.no_position) }
		val open = PendingIntent.getActivity(
			this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
		)
		val stop = PendingIntent.getService(
			this, 1, Intent(this, CompanionService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
		)
		return Notification.Builder(this, CHANNEL)
			.setSmallIcon(R.drawable.ic_companion)
			.setColor(PinImages.COLOR)
			.setContentTitle(getString(R.string.section_status))
			.setContentText(text)
			.setStyle(Notification.BigTextStyle().bigText(text))
			.setShowWhen(false)
			.addExtras(Bundle().apply { putBoolean(REQUEST_PROMOTED, true) })
			.setContentIntent(open)
			.setOngoing(true)
			.setOnlyAlertOnce(true)
			.addAction(Notification.Action.Builder(null as Icon?, getString(R.string.stop), stop).build())
			.build()
	}

	companion object {
		private const val REQUEST_PROMOTED = "android.requestPromotedOngoing" // has a constant only since API 36.1
		private const val ACTION_STOP = "io.github.p_dog1873.konvoi.STOP"
		private const val ACTION_SOS_ON = "io.github.p_dog1873.konvoi.SOS_ON"
		private const val ACTION_SOS_OFF = "io.github.p_dog1873.konvoi.SOS_OFF"
		private const val ACTION_SOS_DISMISS = "io.github.p_dog1873.konvoi.SOS_DISMISS"
		private const val ACTION_MUTE = "io.github.p_dog1873.konvoi.MUTE"
		private const val ACTION_READ = "io.github.p_dog1873.konvoi.READ"
		private const val ACTION_MESSAGE = "io.github.p_dog1873.konvoi.MESSAGE"
		private const val ACTION_NEXT = "io.github.p_dog1873.konvoi.NEXT"
		private const val ACTION_OUT = "io.github.p_dog1873.konvoi.OUT"
		private const val EXTRA_CODE = "code"
		private const val EXTRA_TEXT = "text"
		private const val CHANNEL = "ride"
		private const val HINT_CHANNEL = "hints"
		private const val ALARM_CHANNEL = "sos"
		private const val CONTACT_CHANNEL = "contact"
		private const val QUIET_CONTACT_CHANNEL = "contact_quiet"
		private const val NOTIFICATION = 1
		private const val ALARM = 2
		private const val MESSAGE = 3
		private const val DISTANCE = 4
		private const val CONTACT = 5
		private const val PROBLEM = 6
		private const val OWN_DISTANCE = 7
		private const val RECORDING = 8
		private const val NOTIFICATIONS_PER_RIDER = 10
		private const val HINT_REQUEST = 10
		private const val ROUTE_REQUEST = 100
		private const val HINT_DURATION = 10 * 60_000L
		private const val BLINK_INTERVAL = 1_000L
		private const val CALL_INTERVAL = 3_000L
		private const val FAREWELL_REPEAT = 1_100L
		private const val FAREWELL_DURATION = 1_500L
		private const val FAREWELL_CHECK = 1_000L
		private const val FAREWELL_ROUNDS = 3
		private const val CONTACT_CHECK = 15_000L
		private const val CHECKS_PER_MINUTE = 4

		/** How long news is offered to the link, enough for all repeats over LoRa. */
		private const val NEWS_DURATION = 150_000L
		private const val LOCATION_INTERVAL = 3_000L
		private const val MAX_FIRST_AGE = 60_000L
		private const val MAX_TRACK_ERROR = 50f // meters
		private const val MIN_SPEED = 1.5f // m/s, below that the bearing is noise
		private const val SURROUNDINGS_EVERY = 4
		private const val LONG_PAUSE = 5 // seconds
		private const val PICK_DURATION = 8_000L

		fun start(context: Context) {
			context.startForegroundService(Intent(context, CompanionService::class.java))
		}

		fun stop(context: Context) {
			send(context, ACTION_STOP)
		}

		/** Starts or ends the own call for help during a ride. */
		fun setSos(context: Context, isOn: Boolean) = send(context, if (isOn) ACTION_SOS_ON else ACTION_SOS_OFF)

		/** Ends the alarm about the calls of the others on this phone. */
		fun dismissAlarm(context: Context) = send(context, ACTION_SOS_DISMISS)

		fun muteAlarm(context: Context) = send(context, ACTION_MUTE)

		/** Takes the last messages of the others out of the overview on this phone. */
		fun markRead(context: Context) = send(context, ACTION_READ)

		/** Without a [message] the fields for messages are emptied on all phones. */
		fun sendMessage(context: Context, message: Message?) =
			send(context, ACTION_MESSAGE, (message as? QuickMessage)?.code ?: 0, (message as? OwnMessage)?.text)

		/** Lets the fields show the next rider of the group. */
		fun showNext(context: Context) = send(context, ACTION_NEXT)

		/** Forgets somebody who disappeared, until something arrives from them again. */
		fun giveUp(context: Context, rider: Scene) = send(context, ACTION_OUT, rider.number)

		private fun send(context: Context, action: String, code: Int = 0, text: String? = null) {
			context.startService(
				Intent(context, CompanionService::class.java).setAction(action).putExtra(EXTRA_CODE, code).putExtra(EXTRA_TEXT, text)
			)
		}

		fun hasBluetoothPermission(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
				|| context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
	}
}
