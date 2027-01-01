// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.p_dog1873.konvoi

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread

class MainActivity : Activity() {

	private val handler = Handler(Looper.getMainLooper())
	private lateinit var preferences: Preferences
	private lateinit var search: HeltecSearch
	private val statusListener = { showStatus() }
	private var searchDialog: AlertDialog? = null

	/** Connected only while the board gets its own radio settings back. */
	private var changedBoard: HeltecBoard? = null
	private var isChangingPassword = false
	private var isAdvancedOpen = false

	/** Chosen, but still without a folder. */
	private var wantedRecording: Recording? = null
	private var wasRunning = false

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setContentView(R.layout.main)
		actionBar?.subtitle = getString(R.string.app_subtitle, RideLog.versionOf(this, packageName))
		preferences = Preferences(this)
		search = HeltecSearch(this, handler)

		createField(R.id.name, preferences.ownName) { preferences.ownName = it }
		createOwnMessages()
		findViewById<LookPicker>(R.id.look).onPicked = { preferences.ownLook = it }
		createField(R.id.server_address, preferences.serverAddress) { preferences.serverAddress = it }
		createField(R.id.server_user, preferences.serverUser) { preferences.serverUser = it }
		createField(R.id.server_password, preferences.serverPassword) { preferences.serverPassword = it }
		findViewById<Button>(R.id.start_stop).setOnClickListener {
			if (CompanionStatus.isRunning) stop() else start()
		}
		findViewById<Button>(R.id.unlock).setOnClickListener { unlock() }
		findViewById<Button>(R.id.heltec_search).setOnClickListener { searchHeltec() }
		findViewById<Button>(R.id.password_save).setOnClickListener {
			if (preferences.key == null || isChangingPassword) {
				savePassword {}
			} else {
				isChangingPassword = true
				showSettings()
			}
		}
		findViewById<Button>(R.id.heltec_restore).setOnClickListener { requestOrRun(bluetoothPermissions(), REQUEST_RESTORE) }
		findViewById<Button>(R.id.room).setOnClickListener { openRoom() }
		findViewById<Button>(R.id.more).setOnClickListener {
			val more = findViewById<View>(R.id.more_settings)
			showIf(more, more.visibility != View.VISIBLE)
		}
		findViewById<Button>(R.id.advanced).setOnClickListener {
			isAdvancedOpen = !isAdvancedOpen
			showServer()
		}

		val link = findViewById<RadioGroup>(R.id.link)
		showLinkType()
		link.setOnCheckedChangeListener { _, id ->
			preferences.linkType = when (id) {
				R.id.link_internet -> LinkType.INTERNET
				R.id.link_heltec -> LinkType.HELTEC
				R.id.link_both -> LinkType.BOTH
				else -> LinkType.SIMULATION
			}
			showSettings()
		}
		findViewById<RadioButton>(R.id.party_two).setOnClickListener { setGroup(false) }
		findViewById<RadioButton>(R.id.party_group).setOnClickListener { setGroup(true) }
		createSlider(
			R.id.simulated, R.id.simulated_value, SimulatedLink.COUNTS, preferences.simulatedRiders, { preferences.simulatedRiders = it }
		) { "$it" }
		for ((id, recording) in RECORDINGS) {
			findViewById<RadioButton>(id).setOnClickListener { setRecording(recording) }
		}
		findViewById<Button>(R.id.recording_pick).setOnClickListener { pickFolder() }
		createIntervalChoice()
		createWarningChoice()
		createSwitch(R.id.contact_sound, preferences.hasContactSound) { preferences.hasContactSound = it }
		createSwitch(R.id.trail, preferences.showsTrail) { preferences.showsTrail = it }
		findViewById<Button>(R.id.show_companion).setOnClickListener {
			val convoy = CompanionStatus.convoy
			if (convoy?.isGroup == true) startActivity(Intent(this, OverviewActivity::class.java))
			else convoy?.shown?.let { showOnMap(it) }
		}
		findViewById<Button>(R.id.help).setOnClickListener { startActivity(Intent(this, HelpActivity::class.java)) }
		createSwitch(R.id.log, preferences.writesLog) { setLog(it) }
		findViewById<Button>(R.id.log_send).setOnClickListener { startActivity(RideLog.sendIntent(this)) }
		findViewById<Button>(R.id.log_delete).setOnClickListener {
			RideLog.file(this).delete()
			showLog()
		}
		showSettings()
	}

	override fun onStart() {
		super.onStart()
		createOsmandChoice() // OsmAnd may have been installed in the meantime
		showLinkType() // a room may have been stored in the meantime
		showSettings()
		CompanionStatus.listeners.add(statusListener)
		showStatus()
	}

	/** Also after a window above this one is closed, the folder may be gone by then. */
	override fun onResume() {
		super.onResume()
		showRecording()
	}

	override fun onStop() {
		CompanionStatus.listeners.remove(statusListener)
		searchDialog?.dismiss()
		stopRestoring()
		showSettings()
		super.onStop()
	}

	private fun showLinkType() = findViewById<RadioGroup>(R.id.link).check(
		when (preferences.linkType) {
			LinkType.SIMULATION -> R.id.link_simulation
			LinkType.INTERNET -> R.id.link_internet
			LinkType.HELTEC -> R.id.link_heltec
			LinkType.BOTH -> R.id.link_both
		}
	)

	private fun createOwnMessages() {
		val list = findViewById<LinearLayout>(R.id.own_messages)
		for (place in 0 until OwnMessage.COUNT) {
			val row = layoutInflater.inflate(R.layout.own_message, list, false)
			val field = row.findViewById<EditText>(R.id.own_message)
			val count = row.findViewById<TextView>(R.id.own_message_count)
			fun showCount(text: String) {
				count.text = getString(R.string.own_message_count, text.length, OwnMessage.MAX_LENGTH)
			}
			field.hint = getString(R.string.own_message_hint, place + 1)
			field.filters += InputFilter { new, start, end, old, oldStart, oldEnd ->
				val text = old.replaceRange(oldStart, oldEnd, new.subSequence(start, end)).toString()
				// anything but null replaces the typed text, so what was there before has to stay
				if (OwnMessage.fits(text)) null else old.subSequence(oldStart, oldEnd)
			}
			showCount(preferences.ownMessage(place))
			createField(field, preferences.ownMessage(place)) {
				preferences.setOwnMessage(place, it)
				showCount(it)
			}
			list.addView(row)
		}
	}

	private fun createField(id: Int, value: String, onTyped: (String) -> Unit) = createField(findViewById<EditText>(id), value, onTyped)

	private fun createField(field: EditText, value: String, onTyped: (String) -> Unit) {
		field.isSaveEnabled = false // the preference knows better
		field.setText(value)
		field.addTextChangedListener(object : TextWatcher {
			override fun afterTextChanged(text: Editable) {
				onTyped(text.toString())
				showSettings()
			}

			override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
			override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
		})
	}

	private fun createSwitch(id: Int, isOn: Boolean, onChanged: (Boolean) -> Unit) {
		val switch = findViewById<Switch>(id)
		switch.isSaveEnabled = false // the preference knows better
		switch.isChecked = isOn
		switch.setOnCheckedChangeListener { _, isNowOn -> onChanged(isNowOn) }
	}

	/** Asks for the folder first if there is none. Counts at once, even during a ride. */
	private fun setRecording(recording: Recording) {
		if (recording == Recording.OFF || preferences.recordingFolder != null) {
			preferences.recording = recording
			showRecording()
		} else {
			wantedRecording = recording
			pickFolder()
		}
	}

	private fun pickFolder() {
		try {
			startActivityForResult(Recorder.pickIntent(), REQUEST_FOLDER)
		} catch (e: ActivityNotFoundException) {
			toast(R.string.recording_no_picker)
			showRecording()
		}
	}

	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
		super.onActivityResult(requestCode, resultCode, data)
		if (requestCode != REQUEST_FOLDER) {
			return
		}
		val folder = data?.data
		if (resultCode == RESULT_OK && folder != null) {
			Recorder.use(this, preferences, folder)
			wantedRecording?.let { preferences.recording = it }
		}
		wantedRecording = null
	}

	private fun showRecording() {
		val recording = preferences.recording
		findViewById<RadioGroup>(R.id.recording).check(RECORDINGS.first { it.second == recording }.first)
		val folder = preferences.recordingFolder
		showIf(findViewById(R.id.recording_settings), recording != Recording.OFF && folder != null)
		if (recording != Recording.OFF && folder != null) {
			val isThere = Recorder.isFolderThere(this, folder)
			findViewById<TextView>(R.id.recording_folder).text =
				getString(if (isThere) R.string.recording_folder else R.string.recording_folder_gone, Recorder.nameOf(folder))
			if (!isThere) {
				showIf(findViewById(R.id.more_settings), true) // the hint leads here
			}
		}
	}

	private fun setLog(isOn: Boolean) {
		preferences.writesLog = isOn
		if (!isOn) {
			RideLog.close()
		} else if (CompanionStatus.isRunning) {
			RideLog.open(this, preferences)
		}
		showLog()
	}

	private fun showLog() = showIf(findViewById(R.id.log_buttons), RideLog.file(this).length() > 0)

	private fun createIntervalChoice() = createSlider(
		R.id.interval, R.id.interval_value, UpdatePace.CHOICES, preferences.updateSeconds, { preferences.updateSeconds = it }
	) { getString(if (it == UpdatePace.DEFAULT) R.string.interval_default else R.string.interval_value, it) }

	private fun createWarningChoice() = createSlider(
		R.id.warning, R.id.warning_value, DistanceGuard.CHOICES, preferences.warnDistance, { preferences.warnDistance = it }
	) { if (it == 0) getString(R.string.warning_off) else getString(R.string.warning_value, Texts(this).distance(it.toDouble())) }

	private fun createSlider(
		id: Int, valueId: Int, choices: List<Int>, selected: Int, onSelected: (Int) -> Unit, describe: (Int) -> String
	) {
		val slider = findViewById<SeekBar>(id)
		val value = findViewById<TextView>(valueId)
		slider.isSaveEnabled = false // the preference knows better
		slider.max = choices.lastIndex
		slider.progress = choices.indexOf(selected)
		value.text = describe(selected)
		slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
			override fun onProgressChanged(slider: SeekBar, progress: Int, fromUser: Boolean) {
				onSelected(choices[progress])
				value.text = describe(choices[progress])
			}

			override fun onStartTrackingTouch(slider: SeekBar) = Unit
			override fun onStopTrackingTouch(slider: SeekBar) = Unit
		})
	}

	private fun createOsmandChoice() {
		val group = findViewById<RadioGroup>(R.id.osmand)
		group.removeAllViews()
		val installed = OsmAndMap.installedPackages(this)
		showOsmandChoice()
		if (installed.isEmpty()) {
			group.addView(TextView(this).apply { setText(R.string.osmand_missing) })
			return
		}
		val selected = OsmAndMap.targetPackage(this, preferences.osmandPackage)
		for (name in installed) {
			val label = packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0))
			val button = createChoice(label) { preferences.osmandPackage = name }
			group.addView(button)
			if (name == selected) {
				group.check(button.id)
			}
		}
	}

	/** Known boards need no search, a tap is enough. */
	private fun showBoards() {
		val selected = preferences.heltecAddress
		val boards = LinkedHashMap<String, String>()
		if (selected != null) {
			boards[selected] = preferences.heltecName ?: selected
		}
		if (bluetoothPermissions().all { isGranted(it) }) {
			search.paired().sortedBy { it.name }.forEach { boards.putIfAbsent(it.address, it.name) }
		}
		findViewById<TextView>(R.id.heltec_state).setText(if (boards.isEmpty()) R.string.heltec_none else R.string.heltec_known)
		val group = findViewById<RadioGroup>(R.id.heltec_boards)
		if (group.tag == boards) {
			return
		}
		group.tag = boards
		group.removeAllViews()
		for ((address, name) in boards) {
			val button = createChoice(name) {
				preferences.setHeltec(address, name)
				stopRestoring()
				showMissing()
			}
			group.addView(button)
			if (address == selected) {
				group.check(button.id)
			}
		}
	}

	private fun createChoice(label: CharSequence, onChosen: () -> Unit) = RadioButton(this).apply {
		id = View.generateViewId()
		text = label
		minHeight = (48 * resources.displayMetrics.density).toInt()
		setOnClickListener { onChosen() }
	}

	/** Hidden if there is nothing to choose. A change counts from the next ride on. */
	private fun showOsmandChoice() =
		showIf(findViewById(R.id.osmand_settings), !CompanionStatus.isRunning && OsmAndMap.installedPackages(this).size != 1)

	private fun showStatus() {
		val status = CompanionStatus
		findViewById<Button>(R.id.start_stop).setText(
			if (status.isLeaving) R.string.stop_now else if (status.isRunning) R.string.stop else R.string.start
		)
		showIf(findViewById(R.id.ride), status.isRunning)
		showIf(findViewById(R.id.setup), !status.isRunning)
		showIf(findViewById(R.id.look_settings), !status.isRunning)
		showIf(findViewById(R.id.own_messages_settings), !status.isRunning)
		showServer()
		if (status.isRunning != wasRunning) {
			wasRunning = status.isRunning
			findViewById<ScrollView>(R.id.scroll).scrollTo(0, 0)
		}
		showMissing()
		findViewById<TextView>(R.id.status_companion).text = status.companion
		showText(R.id.status_link, status.link)
		showText(R.id.status_osmand, status.osmand)
		showIf(findViewById(R.id.unlock), status.isLocked)
		val isGroup = status.convoy?.isGroup == true
		showIf(findViewById(R.id.show_companion), isGroup || status.convoy?.shown?.place != null)
		findViewById<Button>(R.id.show_companion).setText(if (isGroup) R.string.open_overview else R.string.show_on_map)
		showOsmandChoice()
		showLog()
	}

	private fun unlock() {
		val target = OsmAndMap.targetPackage(this, preferences.osmandPackage) ?: return
		val request = OsmAndMap.permissionRequest(this, target)
		if (request != null) {
			startActivityForResult(request, REQUEST_UNLOCK) // OsmAnd wants to know who is asking
		} else {
			packageManager.getLaunchIntentForPackage(target)?.let { startActivity(it) }
		}
	}

	/** Tells above the start button what is left to do. */
	private fun showMissing() {
		val type = preferences.linkType
		val isGroup = preferences.ridesInGroup
		val missing = listOfNotNull(
			if (preferences.ownName.isEmpty()) getString(R.string.missing_name) else null,
			if (usesHeltec() && preferences.heltecAddress == null) getString(R.string.missing_heltec) else null,
			if (type != LinkType.SIMULATION && preferences.key == null) getString(R.string.missing_password) else null,
			if (isGroup && preferences.usableRoom == null) getString(R.string.missing_room) else null,
			if (hasWrongLink()) getString(R.string.missing_link) else null,
			if (type.usesInternet && preferences.hasWrongServer) getString(R.string.missing_server) else null,
			if (OsmAndMap.installedPackages(this).isEmpty()) getString(R.string.missing_osmand) else null
		)
		val view = findViewById<TextView>(R.id.missing)
		view.text = getString(R.string.missing, missing.joinToString(", "))
		showIf(view, missing.isNotEmpty() && !CompanionStatus.isRunning)
	}

	private fun showIf(view: View, isShown: Boolean) {
		view.visibility = if (isShown) View.VISIBLE else View.GONE
	}

	private fun showText(id: Int, text: String) {
		val view = findViewById<TextView>(id)
		view.text = text
		view.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
	}

	private fun showSettings() {
		val type = preferences.linkType
		findViewById<LookPicker>(R.id.look).show(preferences.ownLook, preferences.ownName)
		showIf(findViewById(R.id.heltec_settings), type.usesHeltec)
		showChangedBoard()
		showIf(findViewById(R.id.simulation_settings), type == LinkType.SIMULATION)
		showIf(findViewById(R.id.password_settings), type != LinkType.SIMULATION)
		showIf(findViewById(R.id.room_settings), type != LinkType.SIMULATION)
		showParty()
		showBoards()
		val server = if (type.usesInternet) preferences.server else null
		showServer()
		val key = preferences.key
		findViewById<TextView>(R.id.password_state).text =
			if (key == null || isChangingPassword) getString(R.string.password_note)
			else getString(if (server == null) R.string.password_set else R.string.password_set_server, ReportCodec.checkNumber(key, server))
		showIf(findViewById(R.id.password), key == null || isChangingPassword)
		findViewById<Button>(R.id.password_save).setText(
			if (key == null || isChangingPassword) R.string.password_save else R.string.password_change
		)
		showMissing()
	}

	/** Hardly anybody needs a server of their own, so it stays folded away. A change counts from the next ride on. */
	private fun showServer() {
		val isPossible = preferences.linkType.usesInternet && !CompanionStatus.isRunning
		showIf(findViewById(R.id.advanced), isPossible)
		showIf(findViewById(R.id.server_settings), isPossible && isAdvancedOpen)
		showIf(findViewById(R.id.server_login), preferences.serverAddress.isNotEmpty())
		val server = preferences.server
		findViewById<TextView>(R.id.server_state).text = when {
			preferences.hasWrongServer -> getString(R.string.server_wrong)
			server != null -> getString(R.string.server_own, server.address)
			else -> getString(R.string.server_public)
		}
	}

	private fun start() {
		if (preferences.linkType != LinkType.SIMULATION && findViewById<EditText>(R.id.password).text.isNotEmpty()) {
			savePassword { start() } // typed, but not saved yet
			return
		}
		val usesHeltec = usesHeltec()
		preferences.forgetFutureStamps(System.currentTimeMillis())
		if (preferences.ownName.isEmpty()) {
			toast(R.string.need_name)
		} else if (usesHeltec && preferences.heltecAddress == null) {
			toast(R.string.need_heltec)
		} else if (preferences.linkType != LinkType.SIMULATION && preferences.key == null) {
			toast(R.string.need_password)
		} else if (preferences.ridesInGroup && preferences.usableRoom == null) {
			toast(R.string.need_room)
		} else if (hasWrongLink()) {
			toast(R.string.need_link)
		} else if (preferences.linkType.usesInternet && preferences.hasWrongServer) {
			toast(R.string.server_wrong)
		} else if (OsmAndMap.installedPackages(this).isEmpty()) {
			toast(R.string.osmand_missing)
		} else {
			val wanted = buildList {
				add(Manifest.permission.ACCESS_COARSE_LOCATION)
				add(Manifest.permission.ACCESS_FINE_LOCATION)
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
					add(Manifest.permission.POST_NOTIFICATIONS)
				}
				if (usesHeltec) {
					addAll(bluetoothPermissions())
				}
			}
			requestOrRun(wanted, REQUEST_START)
		}
	}

	/** Somebody else may count on this rider. */
	private fun stop() {
		val callers = CompanionStatus.convoy?.takeIf { it.isGroup && !CompanionStatus.isLeaving }?.callers.orEmpty()
		if (callers.isEmpty()) {
			CompanionService.stop(this)
			return
		}
		AlertDialog.Builder(this)
			.setTitle(getString(if (callers.size > 1) R.string.needs_help_many else R.string.needs_help, Convoy.names(callers)))
			.setMessage(R.string.stop_during_sos)
			.setPositiveButton(R.string.stop) { _, _ -> CompanionService.stop(this) }
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}

	private fun usesHeltec() = (preferences.rideLink ?: preferences.linkType).usesHeltec

	/** The group would never hear this rider. */
	private fun hasWrongLink() = preferences.ridesInGroup && preferences.usableRoom != null && preferences.rideLink == null

	/** Usually the end of the ride has done it already, but the board may have been off or out of reach. */
	private fun showChangedBoard() {
		val address = preferences.heltecAddress
		showIf(findViewById(R.id.heltec_changed), address != null && preferences.radioBackup(address) != null)
		findViewById<Button>(R.id.heltec_restore).isEnabled = changedBoard == null
		if (changedBoard == null) {
			findViewById<TextView>(R.id.heltec_changed_state).setText(R.string.heltec_changed)
		}
	}

	private fun restoreBoard() {
		val address = preferences.heltecAddress ?: return
		val listener = object : HeltecBoard.Listener {
			override fun onStatus(text: String) {
				findViewById<TextView>(R.id.heltec_changed_state).text = text
			}

			override fun onReady(info: MeshCoreFrame.SelfInfo) {
				changedBoard?.restore { isDone ->
					stopRestoring()
					toast(if (isDone) R.string.heltec_restored else R.string.heltec_not_restored)
				}
			}

			override fun onLost() = Unit
			override fun onPacket(data: MeshCoreFrame.RawData) = Unit
		}
		changedBoard = HeltecBoard(this, handler, preferences, address, null, listener).also { it.open() }
		showChangedBoard()
	}

	private fun stopRestoring() {
		changedBoard?.close()
		changedBoard = null
		showChangedBoard()
	}

	private fun setGroup(isGroup: Boolean) {
		preferences.ridesInGroup = isGroup
		showSettings()
	}

	private fun showParty() {
		val isGroup = preferences.ridesInGroup
		findViewById<RadioGroup>(R.id.party).check(if (isGroup) R.id.party_group else R.id.party_two)
		showIf(findViewById(R.id.party_settings), isGroup)
		val room = preferences.usableRoom?.room
		findViewById<TextView>(R.id.party_members).text =
			if (room == null) getString(R.string.party_no_room) else getString(R.string.party_members, room.members.joinToString { it.name })
	}

	private fun openRoom() {
		if (findViewById<EditText>(R.id.password).text.isNotEmpty()) {
			savePassword { openRoom() } // typed, but not saved yet
		} else if (preferences.ownName.isEmpty()) {
			toast(R.string.need_name)
		} else if (preferences.key == null) {
			toast(R.string.need_password)
		} else if (preferences.linkType.usesHeltec && preferences.heltecAddress == null) {
			toast(R.string.need_heltec)
		} else if (preferences.hasWrongServer) {
			toast(R.string.server_wrong)
		} else {
			requestOrRun(if (preferences.linkType.usesHeltec) bluetoothPermissions() else emptyList(), REQUEST_ROOM)
		}
	}

	private fun searchHeltec() {
		val wanted = bluetoothPermissions().ifEmpty {
			// up to Android 11 finding Bluetooth devices counts as location access
			listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
		}
		requestOrRun(wanted, REQUEST_SEARCH)
	}

	private fun bluetoothPermissions(): List<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
		listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
	} else {
		emptyList()
	}

	private fun requestOrRun(wanted: List<String>, request: Int) {
		val missing = wanted.filterNot { isGranted(it) }
		if (missing.isEmpty()) {
			onAnswered(request)
		} else {
			requestPermissions(missing.toTypedArray(), request)
		}
	}

	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults)
		if (permissions.isNotEmpty()) { // empty if the question was interrupted
			onAnswered(requestCode)
		}
	}

	private fun onAnswered(request: Int) {
		val hasLocation = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
		val hasBluetooth = bluetoothPermissions().all { isGranted(it) }
		if (request == REQUEST_SEARCH) {
			if (!hasBluetooth) {
				askForSettings(R.string.need_bluetooth)
			} else if (bluetoothPermissions().isEmpty() && !hasLocation) {
				askForSettings(R.string.need_location)
			} else {
				startSearch()
			}
		} else if (request == REQUEST_ROOM || request == REQUEST_RESTORE) {
			if (!hasBluetooth && (request == REQUEST_RESTORE || preferences.linkType.usesHeltec)) {
				askForSettings(R.string.need_bluetooth)
			} else if (request == REQUEST_RESTORE) {
				restoreBoard()
			} else {
				startActivity(Intent(this, RoomActivity::class.java))
			}
		} else if (!hasLocation) {
			askForSettings(R.string.need_location)
		} else if (usesHeltec() && !hasBluetooth) {
			askForSettings(R.string.need_bluetooth)
		} else if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
			askForNotifications()
		} else {
			startRide()
		}
	}

	/** Android does not ask again after a second no, then only its settings help. */
	private fun askForSettings(text: Int) {
		AlertDialog.Builder(this)
			.setMessage(text)
			.setPositiveButton(R.string.open_settings) { _, _ ->
				startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
			}
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}

	private fun askForNotifications() {
		AlertDialog.Builder(this)
			.setMessage(R.string.need_notifications)
			.setPositiveButton(R.string.open_settings) { _, _ ->
				startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
			}
			.setNegativeButton(R.string.start_anyway) { _, _ -> startRide() }
			.show()
	}

	private fun startRide() {
		stopRestoring() // the ride needs the board itself
		CompanionService.start(this)
	}

	private fun isGranted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

	/** Boards show up in the list as soon as they are found. */
	private fun startSearch() {
		val boards = ArrayList<HeltecSearch.Board>()
		val names = ArrayAdapter<String>(this, android.R.layout.simple_list_item_1)
		val dialog = AlertDialog.Builder(this)
			.setTitle(R.string.heltec_searching)
			.setAdapter(names) { _, index ->
				preferences.setHeltec(boards[index].address, boards[index].name)
				showSettings()
			}
			.setNegativeButton(android.R.string.cancel, null)
			.setOnDismissListener {
				search.cancel()
				searchDialog = null
			}
			.create()
		val started = search.start(object : HeltecSearch.Listener {
			override fun onFound(board: HeltecSearch.Board) {
				boards.add(board)
				names.add(if (board.isTaken) getString(R.string.heltec_taken, board.name) else board.name)
			}

			override fun onDone() {
				if (boards.isEmpty()) {
					dialog.dismiss()
					findViewById<TextView>(R.id.heltec_state).setText(R.string.heltec_not_found)
				} else {
					dialog.setTitle(R.string.heltec_pick)
				}
			}
		})
		if (started) {
			searchDialog = dialog
			dialog.show()
		} else {
			toast(R.string.bluetooth_off)
		}
	}

	private fun savePassword(onSaved: () -> Unit) {
		val field = findViewById<EditText>(R.id.password)
		val password = field.text.toString()
		if (password.length < MIN_PASSWORD) {
			toast(R.string.password_short)
			return
		}
		val button = findViewById<Button>(R.id.password_save)
		button.isEnabled = false
		getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
		findViewById<TextView>(R.id.password_state).setText(R.string.password_working)
		thread {
			val key = ReportCodec.keyFromPassword(password)
			handler.post {
				preferences.key = key
				field.text.clear()
				button.isEnabled = true
				isChangingPassword = false
				showSettings()
				onSaved()
			}
		}
	}

	private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

	private companion object {
		const val REQUEST_START = 1
		const val REQUEST_SEARCH = 2
		const val REQUEST_UNLOCK = 3
		const val REQUEST_ROOM = 4
		const val REQUEST_RESTORE = 5
		const val REQUEST_FOLDER = 6
		val RECORDINGS = listOf(
			R.id.recording_off to Recording.OFF, R.id.recording_messages to Recording.MESSAGES, R.id.recording_track to Recording.TRACK
		)
		const val MIN_PASSWORD = 10
	}
}
