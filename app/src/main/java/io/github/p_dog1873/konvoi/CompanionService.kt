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
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/** Keeps the own GPS, the link to the companion and the drawing in OsmAnd going during a ride. */
class CompanionService : Service(), CompanionLink.Listener, LocationListener {

	private val handler = Handler(Looper.getMainLooper())
	private val track = CompanionTrack()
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

	private var companionName = ""
	private var hasCompanionName = false
	private var companionLook = Look()
	private var own: Position? = null
	private var ownBearing: Float? = null
	private var surroundings = Surroundings()
	private var updates = 0
	private var isUpdating = false
	private var sos = Sos()
	private val messages = MessageBox()
	private val distanceGuard = DistanceGuard()
	private val contactGuard = ContactGuard()
	private var contactText: String? = null
	private var isLeaving = false
	private var newsTime: Long? = null
	private var notificationText = ""
	private var checks = 0
	private var reportTime: Long? = null
	private var longestGap = 0L
	private var drawDuration = 0L

	private val update = Runnable { update() }
	private val contactCheck = Runnable { checkContact() }

	override fun onBind(intent: Intent?): IBinder? = null

	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
		when (intent?.action) {
			ACTION_STOP -> end()
			ACTION_SOS_ON -> if (link == null) stopSelf() else changeSos(sos.called())
			ACTION_SOS_OFF -> if (link == null) stopSelf() else changeSos(sos.ended())
			ACTION_SOS_DISMISS -> if (link == null) stopSelf() else changeSos(sos.dismissed())
			ACTION_MUTE -> if (link == null) stopSelf() else notifications().cancel(ALARM)
			ACTION_READ -> if (link == null) stopSelf() else markRead()
			ACTION_MESSAGE -> if (link == null) stopSelf() else sendMessage(intent.getIntExtra(EXTRA_CODE, 0))
			else -> if (link == null) begin()
		}
		return START_NOT_STICKY
	}

	/** Says goodbye first, otherwise the companion gets a warning or a call for help goes on there. */
	private fun end() {
		if (link == null || own == null) {
			stopSelf()
		} else if (!isLeaving) {
			isLeaving = true
			changeSos(sos.ended())
			offer()
			handler.postDelayed({ offer() }, FAREWELL_REPEAT) // the first one may come too early for the link
			handler.postDelayed({ stopSelf() }, FAREWELL_DURATION)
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

		val link = createLink()
		showInForeground(preferences.linkType.usesHeltec && hasBluetoothPermission(this))
		if (link == null) {
			stopSelf()
			return
		}
		this.link = link
		val knownName = if (preferences.linkType == LinkType.SIMULATION) null else preferences.companionName
		companionName = knownName ?: getString(R.string.companion)
		companionLook = if (preferences.linkType == LinkType.SIMULATION) preferences.ownLook else preferences.companionLook
		CompanionStatus.companionName = companionName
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

	private fun createLink(): CompanionLink? {
		val type = preferences.linkType
		if (type == LinkType.SIMULATION) {
			return SimulatedLink(this, handler, preferences)
		}
		// the main screen asks for everything needed before it starts the service
		val key = preferences.key ?: return null
		val links = LinkedHashMap<String, CompanionLink>()
		if (type.usesInternet) {
			if (preferences.hasWrongServer) {
				return null
			}
			links["Internet"] = InternetLink(this, handler, preferences, key, filter)
		}
		if (type.usesHeltec) {
			val address = preferences.heltecAddress
			if (address == null || !hasBluetoothPermission(this)) {
				return null
			}
			links["Heltec"] = HeltecLink(this, handler, preferences, address, key, filter)
		}
		return links.values.singleOrNull() ?: CombinedLink(links)
	}

	override fun onDestroy() {
		handler.removeCallbacks(update)
		handler.removeCallbacks(contactCheck)
		if (link != null) {
			RideLog.summarize(describeState())
			RideLog.note("ride ended")
			RideLog.close()
		}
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
		for (id in listOf(ALARM, MESSAGE, DISTANCE, CONTACT, PROBLEM)) {
			notifications().cancel(id)
		}
		CompanionStatus.isRunning = false
		CompanionStatus.sos = Sos()
		CompanionStatus.place = null
		CompanionStatus.messages = MessageState()
		CompanionStatus.lostMinutes = null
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
		RideLog.count("GPS")
		position.bearing?.let { ownBearing = it }
		offer()
	}

	/** In the time of this phone. The one of the satellites differs if the clock is wrong, and fresh positions looked old. */
	private fun timeOf(location: Location): Long =
		System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000

	private fun offer() {
		val position = own ?: return
		val report = Report(
			position, surroundings.arrival, sos.own, sos.companion,
			messages.outgoing(System.currentTimeMillis()), messages.seen, battery(), sos.number,
			preferences.ownName, hasCompanionName, isLeaving, preferences.ownLook
		)
		link?.offer(report)
	}

	private fun battery(): Int? =
		getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }

	private fun isUrgent(): Boolean =
		isCalling() || newsTime?.let { SystemClock.elapsedRealtime() - it < NEWS_DURATION } ?: false

	/** Something is on its way that the companion has not confirmed yet. */
	private fun isCalling(): Boolean = sos.own || messages.outgoing(System.currentTimeMillis()) != 0

	/** Sends the news at once and keeps repeating them for a while. */
	private fun spreadNews() {
		newsTime = SystemClock.elapsedRealtime()
		offer()
		requestUpdate()
	}

	private fun sendMessage(code: Int) {
		val message = QuickMessage.of(code)
		if (message == null) {
			messages.reset(System.currentTimeMillis())
			notifications().cancel(MESSAGE)
		} else {
			messages.send(message, System.currentTimeMillis())
			RideLog.note("message sent")
		}
		CompanionStatus.messages = messages.state
		spreadNews()
	}

	private fun markRead() {
		messages.markRead()
		notifications().cancel(MESSAGE)
		CompanionStatus.messages = messages.state
		requestUpdate()
	}

	private fun changeSos(new: Sos) {
		if (new == sos) {
			return
		}
		val old = sos
		sos = new
		filter.isHeld = new.isAlarm
		CompanionStatus.sos = new
		RideLog.change("SOS", "own ${new.own}, confirmed ${new.isReceived}, companion ${new.companion}, alarm ${new.isAlarm}")
		if (new.own != old.own || new.companion != old.companion) {
			spreadNews()
		}
		if (new.isAlarm && (!old.isAlarm || new.companionNumber != old.companionNumber)) {
			showAlarm()
		} else if (!new.isAlarm) {
			notifications().cancel(ALARM)
		}
		requestUpdate()
		CompanionStatus.notifyChanged()
	}

	// called by Android up to version 10, where they have no default implementation
	@Deprecated("Deprecated in Java")
	override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
	override fun onProviderEnabled(provider: String) = Unit
	override fun onProviderDisabled(provider: String) = Unit

	override fun onReport(report: Report) {
		track.add(report)
		val arrival = SystemClock.elapsedRealtime()
		reportTime?.let { longestGap = maxOf(longestGap, arrival - it) }
		reportTime = arrival
		CompanionStatus.place = track.latest?.position
		report.name?.let { learnName(it) }
		report.look?.let { learnLook(it) }
		onContact(report)
		val now = System.currentTimeMillis()
		messages.onReport(report, now)?.let {
			RideLog.note("message received")
			showHint(MESSAGE, "${companionName}: ${getString(it.text)}", MessageActivity::class.java)
			spreadNews()
		}
		if (messages.state.received == null) {
			notifications().cancel(MESSAGE)
		}
		CompanionStatus.messages = messages.state
		checkDistance(now)
		changeSos(sos.after(report))
		if (report.hasSeenSos && !sos.own) {
			newsTime = SystemClock.elapsedRealtime() // the companion missed the end of the own call
		}
	}

	private fun learnName(name: String) {
		hasCompanionName = true
		companionName = name
		CompanionStatus.companionName = name
		if (preferences.linkType != LinkType.SIMULATION) {
			preferences.companionName = name
		}
	}

	private fun learnLook(look: Look) {
		companionLook = look
		if (preferences.linkType != LinkType.SIMULATION) {
			preferences.companionLook = look
		}
	}

	private fun onContact(report: Report) {
		if (!report.isLeaving) {
			contactGuard.onContact(SystemClock.elapsedRealtime())
			RideLog.change("companion", "there")
			if (contactText != null) {
				contactText = null
				notifications().cancel(CONTACT)
			}
		} else {
			filter.release()
			RideLog.change("companion", "ended the ride")
			if (contactGuard.onFarewell()) {
				showContact(getString(R.string.contact_ended, companionName), null, false)
			}
		}
	}

	private fun checkContact() {
		val link = link ?: return
		handler.postDelayed(contactCheck, CONTACT_CHECK)
		offer() // without GPS nothing else would tell the companion that this phone is still there
		checkProblem()
		if (++checks % CHECKS_PER_MINUTE == 0) {
			RideLog.summarize(describeState())
		}
		val minutes = contactGuard.lostMinutes(SystemClock.elapsedRealtime(), link.longestPause) ?: return
		RideLog.change("companion", "lost")
		val text = getString(R.string.contact_lost, companionName, minutes)
		val wasRemoved = contactText != null && notifications().activeNotifications.none { it.id == CONTACT }
		if (text != contactText && !wasRemoved) {
			showContact(text, routeToCompanion(), preferences.hasContactSound)
		}
	}

	/** Sounds once for each kind of problem, the main screen shows it all the time. */
	private fun checkProblem() {
		val problem = filter.problem(System.currentTimeMillis()) ?: return
		if (problem != reportedProblem) {
			reportedProblem = problem
			RideLog.note("problem: $problem")
			showHint(PROBLEM, getString(textOf(problem)), MainActivity::class.java)
		}
	}

	/** For the log, so without anything that tells where the riders are. */
	private fun describeState(): String {
		val now = System.currentTimeMillis()
		val hasLocation = Build.VERSION.SDK_INT < Build.VERSION_CODES.P || locationManager.isLocationEnabled
		val state = listOf(
			"battery ${battery()} %",
			"screen ${if (powerManager.isInteractive) "on" else "off"}",
			"power save ${powerManager.isPowerSaveMode}",
			"location ${if (!hasLocation) "off" else own?.let { "${(now - it.time) / 1000} s old" } ?: "missing"}",
			"last report ${track.latest?.let { "${(now - it.position.time) / 1000} s old" } ?: "missing"}",
			"longest gap ${longestGap / 1000} s",
			"map visible ${surroundings.mapVisible}",
			"drawing $drawDuration ms"
		)
		longestGap = 0
		return state.joinToString(", ")
	}

	private fun textOf(problem: StampFilter.Problem): Int = when (problem) {
		StampFilter.Problem.CLOCK -> R.string.problem_clock
		StampFilter.Problem.THIRD_PHONE -> R.string.problem_third_phone
	}

	/** Why the companion does not see this rider, null if everything is fine. */
	private fun locationProblem(now: Long): String? {
		val own = own
		return when {
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !locationManager.isLocationEnabled -> getString(R.string.location_off)
			own == null -> getString(R.string.location_missing)
			now - own.time > CompanionWidget.STALE_AGE -> getString(R.string.location_old, companionName)
			else -> null
		}
	}

	/** Slow radio settings bring a report only every few minutes, that is no reason to doubt it. */
	private fun staleAge(): Long = maxOf(CompanionWidget.STALE_AGE, (link?.longestPause ?: 0) * 3 / 2)

	private fun routeToCompanion(): PendingIntent? {
		val place = track.latest?.position ?: return null
		val target = OsmAndMap.targetPackage(this, preferences.osmandPackage) ?: return null
		val route = OsmAndMap.routeTo(target, place, companionName, surroundings.profile).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		return PendingIntent.getActivity(this, ROUTE_REQUEST, route, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
	}

	private fun checkDistance(now: Long) {
		val own = own ?: return
		val companion = track.latest?.position ?: return
		if (now - minOf(own.time, companion.time) > staleAge()) {
			return // nobody knows where they are by now
		}
		val distance = own.distanceTo(companion)
		if (distanceGuard.isLosing(distance, preferences.warnDistance)) {
			showHint(DISTANCE, getString(R.string.distance_lost, companionName, texts.distance(distance)), MainActivity::class.java)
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

	private fun update() {
		val map = map ?: return
		isUpdating = true
		if (isUrgent()) {
			offer() // without GPS nothing else would repeat the call
		}
		val now = System.currentTimeMillis()
		val scene = Scene(
			companionName, track.latest, if (preferences.showsTrail) track.trail(now) else emptyMap(), own, ownBearing, now,
			sos, messages.state, updates % 2 == 0, staleAge(),
			link?.let { contactGuard.lostMinutes(SystemClock.elapsedRealtime(), it.longestPause) }, companionLook
		)
		// a hidden map is checked every time, so the normal pace is back soon after it is shown again
		val every = if (preferences.updateSeconds > LONG_PAUSE) 1 else SURROUNDINGS_EVERY
		val readsSurroundings = updates++ % every == 0 || surroundings.mapVisible == false
		workerHandler?.post {
			val start = SystemClock.elapsedRealtime()
			val state = map.draw(scene)
			val duration = SystemClock.elapsedRealtime() - start
			val newSurroundings = if (readsSurroundings) map.readSurroundings() else null
			handler.post { onUpdated(scene, state, duration, newSurroundings) }
		}
	}

	private fun onUpdated(scene: Scene, state: OsmAndMap.State, duration: Long, newSurroundings: Surroundings?) {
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
		if (messages.state.sent != null) {
			RideLog.change("own message", resources.getResourceEntryName(messages.state.progress(scene.now)))
		}
		val heat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) powerManager.currentThermalStatus else 0
		val isBlinking = sos.isAlarm && powerManager.isInteractive && surroundings.mapVisible != false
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
		CompanionStatus.companion = describe(scene)
		CompanionStatus.lostMinutes = scene.lostMinutes
		CompanionStatus.notifyChanged()
		updateNotification()
	}

	private fun describe(scene: Scene): String {
		val problem = listOfNotNull(locationProblem(scene.now), filter.problem(scene.now)?.let { getString(textOf(it)) })
		val report = scene.companion ?: return (problem + getString(R.string.no_position)).joinToString("\n")
		val call = if (scene.sos.isAlarm) getString(R.string.needs_help, scene.name) else null
		val distance = scene.own?.distanceTo(report.position)?.let { texts.distance(it) }
		val summary = listOfNotNull(scene.name, distance, texts.age(scene.now - report.position.time)).joinToString(" · ")
		val arrival = texts.arrival(scene.name, surroundings.arrival, report.arrival)
		return (listOfNotNull(call, summary, arrival) + problem).joinToString("\n")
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
	private fun showContact(text: String, route: PendingIntent?, hasSound: Boolean) {
		contactText = text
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
			this, HINT_REQUEST + CONTACT, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
			PendingIntent.FLAG_IMMUTABLE
		)
		val hint = Notification.Builder(this, channel.id)
			.setSmallIcon(R.drawable.ic_companion)
			.setColor(PinImages.COLOR)
			.setContentTitle(text)
			.setContentIntent(open)
			.setOnlyAlertOnce(true)
		if (route != null) {
			hint.addAction(Notification.Action.Builder(null as Icon?, getString(R.string.sos_route, companionName), route).build())
		}
		notifications().notify(CONTACT, hint.build())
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
		val alarm = Notification.Builder(this, ALARM_CHANNEL)
			.setSmallIcon(R.drawable.ic_companion)
			.setColor(PinImages.SOS_COLOR)
			.setCategory(Notification.CATEGORY_ALARM)
			.setContentTitle(getString(R.string.needs_help, companionName))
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

	private fun notification(): Notification {
		val open = PendingIntent.getActivity(
			this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
		)
		val stop = PendingIntent.getService(
			this, 1, Intent(this, CompanionService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
		)
		return Notification.Builder(this, CHANNEL)
			.setSmallIcon(R.drawable.ic_companion)
			.setColor(PinImages.COLOR)
			.setContentTitle(getString(R.string.app_name))
			.setContentText(notificationText.ifEmpty { getString(R.string.no_position) })
			.setContentIntent(open)
			.setOngoing(true)
			.setOnlyAlertOnce(true)
			.addAction(Notification.Action.Builder(null as Icon?, getString(R.string.stop), stop).build())
			.build()
	}

	companion object {
		private const val ACTION_STOP = "io.github.p_dog1873.konvoi.STOP"
		private const val ACTION_SOS_ON = "io.github.p_dog1873.konvoi.SOS_ON"
		private const val ACTION_SOS_OFF = "io.github.p_dog1873.konvoi.SOS_OFF"
		private const val ACTION_SOS_DISMISS = "io.github.p_dog1873.konvoi.SOS_DISMISS"
		private const val ACTION_MUTE = "io.github.p_dog1873.konvoi.MUTE"
		private const val ACTION_READ = "io.github.p_dog1873.konvoi.READ"
		private const val ACTION_MESSAGE = "io.github.p_dog1873.konvoi.MESSAGE"
		private const val EXTRA_CODE = "code"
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
		private const val HINT_REQUEST = 10
		private const val ROUTE_REQUEST = 20
		private const val HINT_DURATION = 10 * 60_000L
		private const val BLINK_INTERVAL = 1_000L
		private const val CALL_INTERVAL = 3_000L
		private const val FAREWELL_REPEAT = 1_100L
		private const val FAREWELL_DURATION = 1_500L
		private const val CONTACT_CHECK = 15_000L
		private const val CHECKS_PER_MINUTE = 4

		/** How long news is offered to the link, enough for all repeats over LoRa. */
		private const val NEWS_DURATION = 150_000L
		private const val LOCATION_INTERVAL = 3_000L
		private const val MAX_FIRST_AGE = 60_000L
		private const val MIN_SPEED = 1.5f // m/s, below that the bearing is noise
		private const val SURROUNDINGS_EVERY = 4
		private const val LONG_PAUSE = 5 // seconds

		fun start(context: Context) {
			context.startForegroundService(Intent(context, CompanionService::class.java))
		}

		fun stop(context: Context) {
			send(context, ACTION_STOP)
		}

		/** Starts or ends the own call for help during a ride. */
		fun setSos(context: Context, isOn: Boolean) = send(context, if (isOn) ACTION_SOS_ON else ACTION_SOS_OFF)

		/** Ends the alarm about the call of the companion on this phone. */
		fun dismissAlarm(context: Context) = send(context, ACTION_SOS_DISMISS)

		fun muteAlarm(context: Context) = send(context, ACTION_MUTE)

		/** Takes the last message of the companion out of the overview on this phone. */
		fun markRead(context: Context) = send(context, ACTION_READ)

		/** Without a [message] the fields for messages are emptied on both phones. */
		fun sendMessage(context: Context, message: QuickMessage?) = send(context, ACTION_MESSAGE, message?.code ?: 0)

		private fun send(context: Context, action: String, code: Int = 0) {
			context.startService(Intent(context, CompanionService::class.java).setAction(action).putExtra(EXTRA_CODE, code))
		}

		fun hasBluetoothPermission(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S
				|| context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
	}
}
