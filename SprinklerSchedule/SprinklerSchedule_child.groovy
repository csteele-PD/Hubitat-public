/* 
=============================================================================
Hubitat Elevation Application
Sprinkler Schedule (child application) Sprinkler Valve Timetable

    Inspiration: Lighting Schedules https://github.com/matt-hammond-001/hubitat-code
    Inspiration: github example from Hubitat of lightsUsage.groovy
    This fork: Sprinkler Schedules https://github.com/csteele-PD/Hubitat-public/tree/master/SprinklerSchedule

-----------------------------------------------------------------------------
This code is licensed as follows:

	Portions:
	 	Copyright (c) 2022 Hubitat, Inc.  All Rights Reserved Bruce Ravenel 

	BSD 3-Clause License

	Copyright (c) 2023, C Steele
	Copyright (c) 2020, Matt Hammond
	All rights reserved.

	Redistribution and use in source and binary forms, with or without
	modification, are permitted provided that the following conditions are met:

	1. Redistributions of source code must retain the above copyright notice, this
	   list of conditions and the following disclaimer.

	2. Redistributions in binary form must reproduce the above copyright notice,
	   this list of conditions and the following disclaimer in the documentation
	   and/or other materials provided with the distribution.

	3. Neither the name of the copyright holder nor the names of its
	   contributors may be used to endorse or promote products derived from
	   this software without specific prior written permission.

	THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
	AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
	IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
	DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
	FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
	DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
	SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
	CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
	OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
	OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
	-----------------------------------------------------------------------------
 *
 *
 *
 * csteele: v1.0.19	Keep the daily check and schedule complete, assigned groups. Return to the parent on Done.
 *                        Import configurations from legacy switch timetables.
 *                        Preselect the valve’s assigned day groups when editing.
 *                        Display each day group by name or number.
 *                        Add optional display names for day groups.
 *                        Add a device type setting for valve drivers and switch relays.
 *                        Refactor timetable tables, state setup, and schedule validation. Fix rain event tracking.
 *                        Improve code for size and readability
 * csteele: v1.0.18	Add Overlap Check
 * csteele: v1.0.17	Accept Soil Type from Parent
 * csteele: v1.0.16	Merge dayGroup tables ( displayTable() merged into displayDayGroups() )
 * csteele: v1.0.15	fix removal of Master day group during masterGroupMerge(masterDayGroupIn)
 *                       remove "[]" from around dayGroup selection in displayGrpSched
 * csteele: v1.0.14	fix NPE in setOutdoorRain()
 * csteele: v1.0.13	remove entries from state.valves that aren't in valves.
 * csteele: v1.0.12	hide page when the Timetable is disabled/inactive.
 *                       clean up unused methods: initialized(), installed(), uninstalled()
 *				 refactored logging into using closures.
 * csteele: v1.0.11	corrected updateMyLabel().
 * csteele: v1.0.10	initialize state.rainDeviceOutdoor in setOutdoorRain.
 * csteele: v1.0.9	Skip when no valves in a schedule.
 * csteele: v1.0.8	Adjustments to recvOutdoorRainHandler().
 * csteele: v1.0.7	After carefully fixing schEnable display, it wasn't used in scheduleNext logic. 
 * csteele: v1.0.6	Allow multiple Rain Sensors to be integrated.
 * csteele: v1.0.5	corrected schEnable, so that enaDis is correct initially.
 *                       null safe currentValve?.label/name.
 *                       refactor rainHold to be by timetable,
 *                       don't offer rain hold if no rain sensor device is selected.
 *                       remove rainHold reset at midnight.
 * csteele: v1.0.4	adjusted valve open/close messages to use device label or name.
 *				 minimized Temp and Rain device attributes.
 * csteele: v1.0.3	Initial Release (end Beta).
 * csteele: v1.0.2	Add Over Temp and Rain Detection to be used as a Conditional
 * csteele: v1.0.1	Added month2month and dayGroupMaster from Parent
 * csteele: v1.0.0	Inspired by Matt Hammond's Lighting Schedule (child)
 *                	 Converted to capability.valve from switch 
 *
 */
 
	public static String version()      {  return "v1.0.19"  }

definition(
	name: "Sprinkler Valve Timetable",
	namespace: "csteele",
	parent: "csteele:Sprinkler Schedule Manager",
	author: "C Steele",
	description: "Controls valves or switch relays to a timing schedule",
	importUrl: "https://raw.githubusercontent.com/csteele-PD/Hubitat-public/refs/heads/master/SprinklerSchedule/SprinklerSchedule_child.groovy",
	documentationLink: "https://www.hubitatcommunity.com/QuikRef/sprinklerScheduleManagerInfo/index.html",
	iconUrl: "",
	iconX2Url: "",
)

preferences {
	page(name: "main")
}

def main(){
	init(1) 	// during first time install of child, along with installCheck(), pre-populate any un-initialized elements 
	Long parentId = app.getParentAppId()
	String returnPath = parentId ? "/installedapp/configure/$parentId/mainPage" : "list"
	dynamicPage(name: "main", title: "", uninstall: true, install: true, returnPath: returnPath) {
		updateMyLabel(1)
		displayHeader()
		state.appInstalled = app.getInstallationState() // validate that the Done button has been clicked the first time
		if (state.appInstalled != 'COMPLETE') return installCheck() 

      	section(menuHeader("General")) {
			label title: "<b>Name for this application</b>", required: false, submitOnChange: true
			if (app.label.contains('<span ')) {
				String myLabel = app.label.substring(0, app.label.indexOf('<span '))
				atomicState.appDisplayName = myLabel
				app.updateLabel(myLabel)
			}

			paragraph ""
				input "schEnable", "bool", title: "<b>Schedule Active?</b>", required: false, defaultValue: !state.legacySwitchSource, submitOnChange: true
				state.paused = schEnable ? false : true

			displayDeviceSelection()
      	}

		if (reviewingSwitchMigration()) {
			section(menuHeader("Copied Switch Timetable")) {
				paragraph "Review the copied settings. Turn off the legacy schedule and let any watering cycle finish before enabling this timetable."
				Set selectedIds = (settings.valves ?: []).collect { it.id.toString() }.toSet()
				if (!selectedIds.containsAll(state.legacySwitchIds ?: [])) {
					paragraph "Select any missing switch relays above. Their copied day-group assignments will appear once selected."
				}
			}
		}

		if (schEnable || reviewingSwitchMigration()) {
			section(menuHeader("Timetable Status & Logging")) {
				if (valves) {
					currentMonth = new Date().format("M") 	// Get the current month as a number (1-12)
					currentMonthPercentage = state.month2month ? state.month2month[currentMonth].toDouble() : 1  // Lookup the percent in month2month or 1 
				 // provide some feedback on which valves are On
				 	String str = "<div style='background-color: rgba(73, 163, 125, 0.3);'>"	
					if (state.month2month) {
						str += "<b>Adjust valve timing</b> by Month is active. Current month is: <b>$currentMonthPercentage%</b><br>" +
						"<b>Rain hold</b> is $state.rainHold<br>" +
						"<b>Soil</b> is $state.defaultSoilType<br>"
					}
					if (state.overTempToday) { str += "Sometime today, the outside temperature <b>exceeded</b> the limit you set of $state.maxOutdoorTemp and any Over Temp schedules <b>will run.</b><br>" }
					str += valves?.collect { dev -> "<b>${dev.label ?: dev.name}</b> is ${valveIsActive(dev) ? 'On' : 'Off'}"}?.join(', ') ?: ""
					str += "</div>"
					paragraph str
				}

				input "infoEnable", "bool",
					title: "Enable activity logging",
					required: false,
					defaultValue: true, width: 2
				input "debugEnable", "bool",
					title: "Enable debug logging", 
					required: false,
					defaultValue: false,
					submitOnChange: true, width: 2

				if (debugEnable) {
					input "debugTimeout", "enum", required: false, defaultValue: "0", title: "Automatic debug Log Disable Timeout?", width: 3,  \
					    	options: [ "0":"None", "1800":"30 Minutes", "3600":"60 Minutes", "86400":"1 Day" ]
				}
			}

			if (valves) {
				section(menuHeader("Schedule")) {

					paragraph "<b>Select Days into Groups</b>"
					paragraph displayDayGroups()		// display day-of-week groups - Section I & II
					displayDayGroupName()
					  displayDuration()
					  displayStartTime()

					paragraph "<b>Select Valves into Day Groups</b>"
					paragraph displayGrpSched()		// display mapping of Valve to DayGroup - Section III
					  selectDayGroup()

					if (state.rainDeviceOutdoor != [:]) {
						def rainVars = ["0": "no rainHold"]
						state.rainDeviceOutdoor.each { key, info ->
							rainVars[key] = info.name
						}
						input "rainEnableDevice", "enum", 
							title: "<b>Choose the Rain Sensor for this Timetable</b><p><i>leave unselected for no Rain Hold</i></p>", 
							submitOnChange: true, 
							defaultValue: "0",
							options: rainVars
					}

					paragraph "\n<hr style='background-color:#1A77C9; height: 1px; border: 0;'></hr>"
				}
			}
		}
	}
}


/*
-----------------------------------------------------------------------------
Main Page handlers
-----------------------------------------------------------------------------
*/

private void displayDeviceSelection() {
	if (!settings.valves && !state.inCycle) {
		input "deviceType", "enum", title: "Device type",
			options: [valve: "Valve", switchRelay: "Switch relay"],
			defaultValue: "valve", submitOnChange: true
	}

	if (usesSwitchRelays()) {
		input "valves", "capability.switch", title: "Control which switch relays?",
			multiple: true, required: false, submitOnChange: true
	} else {
		input "valves", "capability.valve", title: "Control which valves?",
			multiple: true, required: false, submitOnChange: true
	}
}


private boolean usesSwitchRelays() {
	return settings.deviceType == "switchRelay"
}


private boolean valveIsActive(device) {
	return usesSwitchRelays() ? device.currentValue("switch", true) == "on" :
		device.currentValue("valve", true) == "open"
}


String displayDayGroups() { // display day-of-week groups - Section I
	int masterCount = state.dayGroupMaster?.size() ?: 0
	if (state.dayGroupBtn) {
		String button = state.dayGroupBtn
		state.remove("dayGroupBtn")
		String day = button.substring(button.length() - 1)
		int row = button.substring(0, button.length() - 1).toInteger()
		Map group = row > masterCount ? dayGroupAtRow(row) : null
		if (group != null) group[day] = !group[day]
	}
	if (state.overTempBtn) {
		int row = state.overTempBtn.toInteger()
		state.remove("overTempBtn")
		Map group = row > masterCount ? dayGroupAtRow(row) : null
		if (group != null) group.ot = !group.ot
	}
	if (state.eraseTime) {
		Map group = dayGroupAtRow(state.eraseTime.toInteger())
		state.remove("eraseTime")
		if (group != null) {
			group.startTime = 0
			group.duraTime = 0
		}
		app.removeSetting("eraseTime")
		paragraph "<script>{changeSubmit(this)}</script>"
	}

	masterGroupMerge()
	List rows = state.dayGroupMerge.collect { key, group ->
		int row = key.toInteger()
		dayGroupRow(row, group, row <= masterCount)
	}
	String addButton = buttonLink("addDGBtn", "<i class='ic--sharp-plus'>+</i>", "#1A77C9", "")
	rows << "<tr><th>$addButton</th><th colspan=4> <- Add new Day Group</th><th colspan=8>&nbsp;</th></tr>"

	List headers = ["<th style='border-right:2px solid black'>Day Group</th>"]
	headers.addAll(["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].collect { "<th>$it</th>" })
	headers << "<th colspan=2 style='color:#db7321;'>OverTemp</th><th>Start Time</th><th>Duration</th><th>Reset</th>"
	return "<script src='https://code.iconify.design/iconify-icon/1.0.0/iconify-icon.min.js'></script>" +
		scheduleTable(headers.join(""), rows)
}


private String dayGroupRow(int row, Map group, boolean master) {
	String label = dayGroupLabel(row.toString(), group)
	String nameButton = buttonLink("g$row", escapeHtml(label))
	List cells = ["<th>$nameButton</th>"]
	(1..7).each { day ->
		String name = "w${row}${day}"
		String icon = checkmark(group[day.toString()])
		String box = master ? noButtonLink(name, icon, "#49a37d", "") : buttonLink(name, icon, "#1A77C9", "")
		cells << "<th>$box</th>"
	}
	if (master) {
		cells << "<th colspan=2>&nbsp;</th>"
	} else {
		String remove = buttonLink("rem$row", '<i style="font-size:1.125rem" class="material-icons he-bin"></i>', "#1A77C9", "")
		String overTemp = buttonLink("o$row", checkmark(group.ot), "#db7321", "")
		cells << "<th>$remove</th><th>$overTemp</th>"
	}

	String start = group.startTime ? buttonLink("t$row", group.startTime.toString(), "black") : buttonLink("t$row", "Set Time", "green")
	String duration = group.duraTime ? buttonLink("n$row", group.duraTime.toString(), "purple") : buttonLink("n$row", "Select", "green")
	String reset = buttonLink("x$row", "<iconify-icon icon='bx:reset'></iconify-icon>", "black", "20px")
	cells << "<th>$start</th><th>$duration</th><th title='Reset $row' style='padding:0px 0px'>$reset</th>"
	return "<tr>${cells.join('')}</tr>"
}


private String checkmark(selected) {
	return selected ? "<i class='he-checkbox-checked'></i>" : "<i class='he-checkbox-unchecked'></i>"
}


private String scheduleTable(String headers, List rows) {
	return "<style>.mdl-data-table tbody tr:hover{background-color:inherit} .tstat-col td,.tstat-col th { padding:8px 8px;text-align:center;font-size:12px} .tstat-col td {font-size:15px }</style>" +
		"<div style='overflow-x:auto'><table class='mdl-data-table tstat-col' style='border:2px solid black'>" +
		"<thead><tr style='border-bottom:2px solid black'>$headers</tr></thead><tbody>${rows.join('')}</tbody></table></div>"
}


String displayGrpSched() { // display mapping of Valve to DayGroup - Section III
	def selectedValves = valves ?: []
	def selectedIds = selectedValves.collect { it.id.toString() }.toSet()
	if (!reviewingSwitchMigration()) {
		state.valves.keySet().findAll { !selectedIds.contains(it.toString()) }.each { state.valves.remove(it) }
	}

	List rows = selectedValves.sort(false) { it.displayName.toLowerCase() }.collect { dev ->
		String id = dev.id.toString()
		String deviceLink = "<a href='/device/edit/$id' target='_blank' title='Open Device Page for $dev'>$dev</a>"
		String groups = state.valves[id]?.dayGroup?.collect { groupId ->
			String key = groupId.toString()
			dayGroupLabel(key, state.dayGroupMerge?.get(key))
		}?.join(', ') ?: ""
		String groupButton = groups ? buttonLink("r$id", escapeHtml(groups), "purple") : buttonLink("r$id", "Select", "green")
		String title = groups ? escapeHtml("Change day groups: $groups") : "Select day groups"
		"<tr style='color:black'><td style='border-right:2px solid black'>$deviceLink</td><td title='$title'>$groupButton</td></tr>"
	}
	return scheduleTable("<th style='border-right:2px solid black'>Valve</th><th>Day Group</th>", rows)
}


private String dayGroupLabel(String id, Map group) {
	return group?.name?.toString()?.trim() ?: id
}


private String escapeHtml(String value) {
	return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
		.replace('"', "&quot;").replace("'", "&#39;")
}


private Map dayGroupAtRow(int row) {
	int masterCount = state.dayGroupMaster?.size() ?: 0
	return row <= masterCount ? state.dayGroupMaster[row.toString()] : state.dayGroup?.get((row - masterCount).toString())
}


/*
-----------------------------------------------------------------------------
Display level handlers
-----------------------------------------------------------------------------
*/

private void displayDayGroupName() {
	if (!state.dayGroupNameBtn) return

	int row = state.dayGroupNameBtn.toInteger()
	Map group = dayGroupAtRow(row)
	if (group == null) return

	input "DayGroupName", "text", title: "Name for Day Group $row",
		defaultValue: group.name ?: "", required: false, submitOnChange: true
	input "saveDayGroupName", "button", title: "Save Name", width: 2
	input "clearDayGroupName", "button", title: "Clear Name", width: 2
}


def displayStartTime() {
 	if(state.startTimeBtn) {
		input "StartTime", "time",   title: "At This Time", submitOnChange: true, width: 4, defaultValue: state.startTime, newLineAfter: false
		input "DoneTime$state.startTimeBtn",  "button", title: "  Done with time  ", width: 2, newLineAfter: true
		if(StartTime) {
			Map group = dayGroupAtRow(state.startTimeBtn.toInteger())
			if (group != null) group.startTime = Date.parse("yyyy-MM-dd'T'HH:mm:ss.SSSX", StartTime).format('HH:mm')
			state.remove("startTimeBtn")
			app.removeSetting("StartTime")
			paragraph "<script>{changeSubmit(this)}</script>"
		}
	}
}


def displayDuration() {
 	if(state.duraTimeBtn) {
		input "DuraTime", "decimal", title: "Sprinkler Duration", submitOnChange: true, width: 4, range: "0..60", defaultValue: state.duraTimeBtn, newLineAfter: true
		if(DuraTime) {
			Map group = dayGroupAtRow(state.duraTimeBtn.toInteger())
			if (group != null) group.duraTime = DuraTime
			state.remove("duraTimeBtn")
			app.removeSetting("DuraTime")
			paragraph "<script>{changeSubmit(this)}</script>"
		}
	}
}


def selectDayGroup() { // map valve to dayGroup
	if (!state.dayGrpBtn) return
	Map valve = state.valves[state.dayGrpBtn]
	if (valve == null) return

	List assigned = valve.dayGroup?.collect { it.toString() } ?: []
	List options = state.dayGroupMerge.collect { key, group ->
		String id = key.toString()
		[(id): dayGroupLabel(id, group)]
	}

	input "DayGroup", "enum", title: "Sprinkler Group", submitOnChange: true, width: 4,
		options: options, defaultValue: assigned, newLineAfter: true, multiple: true

	// Hubitat can submit the default selection on refresh without an edit.
	List selected = settings.DayGroup?.collect { it.toString() }
	if (selected != null && selected.toSet() != assigned.toSet()) {
		valve.dayGroup = selected
		state.remove("dayGrpBtn")
		app.removeSetting("DayGroup")
		paragraph "<script>{changeSubmit(this)}</script>"
	}
}


def addDayGroup(evt = null) {
	int nextGroup = state.dayGroup.size() + 1
	logDebug {"Adding another dayGroup map: $nextGroup"}
	state.dayGroup[nextGroup.toString()] = newDayGroup(false)
}


private Map newDayGroup(boolean allDays) {
	Map group = (1..7).collectEntries { day -> [day.toString(), allDays] }
	group.putAll([s: "P", name: "", ot: false, ra: false, duraTime: null, startTime: null])
	return group
}


def remDayGroup(evt = null) {
	int masterCount = state.dayGroupMaster?.size() ?: 0
	if (masterCount + state.dayGroup.size() <= 1) return

	String key = (evt.toInteger() - masterCount).toString()
	if (state.dayGroup.remove(key) == null) return

	logDebug {"Removed dayGroup map: $key"}
	int row = 0
	state.dayGroup = state.dayGroup.sort { it.key.toInteger() }.collectEntries { _, group ->
		[(++row).toString(), group]
	}
}


def masterGroupMerge(Map incomingMaster = null) {
	Map savedMaster = state.dayGroupMaster ?: [:]
	if (incomingMaster != null) {
		savedMaster = incomingMaster.collectEntries { key, group ->
			String id = key.toString()
			Map previous = savedMaster[id]
			Map updatedGroup = new LinkedHashMap(group)
			if (previous != null) {
				updatedGroup.putAll([
					startTime: previous.startTime ?: null,
					duraTime : previous.duraTime ?: null,
					name     : previous.name ?: "",
					ot       : previous.ot ?: false,
					ra       : previous.ra ?: false
				])
			}
			[id, updatedGroup]
		}
		state.dayGroupMaster = savedMaster
	}

	// Keep the merged rows independent of the editable master and local rows.
	Map merged = savedMaster.sort { it.key.toInteger() }.collectEntries { key, group ->
		[key.toString(), new LinkedHashMap(group)]
	}
	int masterCount = savedMaster.size()
	(state.dayGroup ?: [:]).sort { it.key.toInteger() }.each { key, group ->
		merged[(masterCount + key.toInteger()).toString()] = new LinkedHashMap(group)
	}
	state.dayGroupMerge = merged
}


String buttonLink(String btnName, String linkText, color = "#1A77C9", font = "15px") {
	"<div class='form-group'><input type='hidden' name='${btnName}.type' value='button'></div><div><div class='submitOnChange' onclick='buttonClick(this)' style='color:$color;cursor:pointer;font-size:$font'>$linkText</div></div><input type='hidden' name='settings[$btnName]' value=''>"
}
String noButtonLink(String btnName, String linkText, color = "#1A77C9", font = "15px") {
	"<div class='form-group'></div><div><div style='color:$color;font-size:$font'>$linkText</div></div>"
}

void appButtonHandler(btn) {
	if (btn in ["saveDayGroupName", "clearDayGroupName"] && state.dayGroupNameBtn) {
		Map group = dayGroupAtRow(state.dayGroupNameBtn.toInteger())
		if (group != null && (btn == "clearDayGroupName" || settings.DayGroupName != null)) {
			group.name = btn == "clearDayGroupName" ? "" : settings.DayGroupName.trim()
		}
	}

	// Only the clicked button's pending editor state is retained.
	Map editorButtons = [g: "dayGroupNameBtn", n: "duraTimeBtn", r: "dayGrpBtn", t: "startTimeBtn",
		w: "dayGroupBtn", o: "overTempBtn", x: "eraseTime"]
	editorButtons.values().each { state.remove(it) }
	state.remove("doneTime")
	["StartTime", "DuraTime", "DayGroupName", "DayGroup"].each { app.removeSetting(it) }

	if (btn == "btnSchEna") {
		toggleEnaSchBtn()
	} else if (btn == "addDGBtn") {
		addDayGroup()
	} else {
		def match = btn =~ /^(rem|[gnrtwox])(\d+)$/
		if (!match.matches()) return
		String action = match[0][1]
		String target = match[0][2]
		if (action == "rem") {
			remDayGroup(target)
		} else {
			state[editorButtons[action]] = target
		}
	}
}


/*
-------------------------------------------------------------------------------------------

---  UI code above here, Generic App code below.  Background Valve code further below.  ---

-------------------------------------------------------------------------------------------
*/
/*
-----------------------------------------------------------------------------
Logging output
-----------------------------------------------------------------------------
*/

void logDebug(Closure msg) {
    if (settings.debugEnable) { log.debug "${msg()}" }
}

def logWarn(Closure msg) { 
	log.warn "${msg()}"
}

def logInfo(Closure msg) {
    if (settings.infoEnable) { log.info "${msg()}" }
}


/*
-----------------------------------------------------------------------------
Standard handlers, and mode-change handler
-----------------------------------------------------------------------------
*/

def updated() {
	logDebug {"updated()"}
	unschedule (logsOff)
	if (debugEnable && debugTimeout.toInteger() >0) runIn(debugTimeout.toInteger(), logsOff)
	update()
}


def update() {
	updateMyLabel(2)
	scheduleNext()
}


boolean importLegacySwitchTimetable(String sourceId, Map configuration) {
	if (state.legacySwitchSource) return state.legacySwitchSource == sourceId

	app.updateSetting("schEnable", [type: "bool", value: "false"])
	app.updateSetting("deviceType", [type: "enum", value: "switchRelay"])
	app.updateSetting("infoEnable", [type: "bool", value: configuration.infoEnable.toString()])
	app.updateSetting("debugEnable", [type: "bool", value: configuration.debugEnable.toString()])
	app.updateSetting("debugTimeout", [type: "enum", value: configuration.debugTimeout])
	if (configuration.rainSensor != null) {
		app.updateSetting("rainEnableDevice", [type: "enum", value: configuration.rainSensor.toString()])
	}

	List switchIds = configuration.switchIds
	if (switchIds) {
		try {
			app.updateSetting("valves", [type: "capability.switch", value: switchIds])
		} catch (Exception e) {
			logWarn {"Reselect the switch relays in the copied timetable: ${e.message}"}
		}
	}
	// The assignment map's order determines the order of the watering cycle.
	Map assignments = configuration.assignments.collectEntries { id, valve -> [id.toString(), valve] }
	List orderedIds = assignments.keySet().findAll { it in switchIds }.toList()
	state.valves = (orderedIds + switchIds).unique().collectEntries { id ->
		def savedGroups = assignments[id]?.dayGroup
		[(id): [dayGroup: savedGroups == null ? ["1"] : savedGroups.collect { it.toString() }]]
	}
	state.dayGroup = copyDayGroupRows(configuration.localGroups)
	state.dayGroupMaster = copyDayGroupRows(configuration.masterGroups)
	state.month2month = new LinkedHashMap(configuration.month2month)
	state.defaultSoilType = configuration.defaultSoilType ?: "Unknown"
	state.paused = true
	state.legacySwitchIds = new ArrayList(switchIds)
	masterGroupMerge()
	state.legacySwitchSource = sourceId
	return true
}


private Map copyDayGroupRows(Map groups) {
	return groups.collectEntries { id, group -> [id.toString(), new LinkedHashMap(group)] }
}


private boolean reviewingSwitchMigration() {
	return state.legacySwitchSource && settings.schEnable != true
}


//
// Parent sends values and devices to all Child apps.
//
def set2Month(monthIn) { 
	state.month2month = monthIn
	logInfo {"MonthIn update from Parent."}
}


def set2DayGroup(dayGroupIn) { 
	masterGroupMerge(dayGroupIn)
	logInfo {"DayGroup update from Parent."}
}


def setSoilType(val) {
	state.defaultSoilType = val
	logInfo {"Soil Type update from Parent, defaultSoilType: $state.defaultSoilType"}
}


def setOutdoorTemp(aTempDevice, dTemp) {
	unsubscribe(recvOutdoorTempHandler)
	state.outdoorTempDevice = aTempDevice?.currentStates
	state.maxOutdoorTemp = dTemp
	def tempNow = aTempDevice?.currentValue("temperature")
	state.overTempToday = tempNow != null && dTemp != null && tempNow > dTemp.toInteger()
	logInfo {"OutdoorTemp update from Parent, tempNow: $tempNow."}
	if (aTempDevice) subscribe(aTempDevice, "temperature", recvOutdoorTempHandler)
}


def setOutdoorRain(aRainDevice, rainAttr) {
	unsubscribe(recvOutdoorRainHandler)
	state.rainAttribute = rainAttr
	Map readings = [:]
	aRainDevice.each { device ->
		String name = device.label ?: device.name
		def value = device.currentValue(rainAttr)
		readings[device.id.toString()] = [value: value, name: name]
		logInfo {"OutdoorRain update from Parent, $name: $value"}
	}
	state.rainDeviceOutdoor = readings
	state.rainHold = selectedRainSensorIsWet()
	aRainDevice.each { subscribe(it, rainAttr, recvOutdoorRainHandler) }
}


private boolean selectedRainSensorIsWet() {
	return rainEnableDevice && rainEnableDevice != "0" &&
		state.rainDeviceOutdoor?.get(rainEnableDevice)?.value?.toString()?.equalsIgnoreCase("wet")
}


def getScheduleWindows() {
	if (reviewingSwitchMigration()) return []
	masterGroupMerge()
	String baseLabel = baseAppLabel()

	def windows = []
	if (!state.dayGroupMerge) return windows
	def valveOrder = settings.valves ?: []

	state.dayGroupMerge.each { k, v ->
		def startTime = v?.startTime
		def duraTime = v?.duraTime
		Integer startSec = timeToSeconds(startTime?.toString())
		if (startSec == null || !validDuration(duraTime)) return

		def valveIds = []
		valveOrder.each { dev ->
			if (state.valves?.get(dev.id.toString())?.dayGroup?.contains(k.toString())) {
				valveIds << dev.id.toString()
			}
		}
		int valveCount = valveIds.size()
		if (valveCount == 0) return

		int perValveSec = Math.max(((duraTime as BigDecimal) * 60G).toInteger(), 20)
		int totalSec = (valveCount * perValveSec) + ((valveCount - 1) * 20)

		(1..7).each { dayIdx ->
			if (v["$dayIdx"] == true) {
				windows << [
					timeline   : baseLabel,
					dayIndex   : dayIdx,
					dayGroup   : k.toString(),
					startTime  : startTime,
					startSec   : startSec,
					durationMin: duraTime,
					totalSec   : totalSec,
					valveCount : valveCount
				]
			}
		}
	}
	return windows
}


//
// Subscription Handlers
//
def recvOutdoorTempHandler(evt) {
	if (!state.overTempToday) { 	// if the temp goes over the limit, latch 'true' state til midnight reset
		state.overTempToday = new BigDecimal(evt.value) > new BigDecimal(state.maxOutdoorTemp) //  true : false 
		logDebug {"OutdoorTemp update from Device. overTempToday: $state.overTempToday"}
	}
}


def recvOutdoorRainHandler(evt) {
	String deviceId = evt.deviceId.toString()
	Map reading = state.rainDeviceOutdoor?.get(deviceId)
	if (reading == null) return

	reading.value = evt.value
	if (rainEnableDevice == deviceId) {
		state.rainHold = selectedRainSensorIsWet()
		logDebug {"OutdoorRain update from Device. rainHold: $state.rainHold"}
	}
}


def installCheck(){         
	state.appInstalled = app.getInstallationState() 
	if(state.appInstalled != 'COMPLETE'){
		if (settings.schEnable == null && !state.legacySwitchSource) {
			state.paused = false
			app.updateSetting("schEnable", [value: "true", type: "bool"])
		}
		section{paragraph "Please hit 'Done' to Complete the install."}
	}
	else{
		logDebug {"$app.name is Installed Correctly"}
	}
}


def init(why) {
	if (why != 1) return
	if (!app.label) {
		app.updateLabel(app.name)
		atomicState.appDisplayName = app.name
	}

	Map defaults = [
		valves            : [:],
		paused            : false,
		inCycle           : false,
		overTempToday     : false,
		rainHold          : false,
		dayGroup          : ['1': newDayGroup(true)],
		rainDeviceOutdoor : [:],
		defaultSoilType   : "Unknown",
		month2month       : [:],
		dayGroupMaster    : [:]
	]
	defaults.each { key, value ->
		if (state[key] == null) state[key] = value
	}
	valves.each { dev ->
		String id = dev.id.toString()
		if (!state.valves[id]) state.valves[id] = [dayGroup: ['1']]
	}
}


/*
-------------------------------------------------------------------------------------------

---  Generic App code above here, Background Valve on/off code below.  --------------------

-------------------------------------------------------------------------------------------
*/
/*
-----------------------------------------------------------------------------
   Whenever there is a Timetable change/update
-----------------------------------------------------------------------------
*/

def reschedule() {		// midnight run to setup first schedule of the day.
	unschedule(reschedule)
	schedule('7 7 0 ? * *', reschedule) // reschedule the midnight run to schedule that day's work.
	state.overTempToday = false // once a day, midnight, reset the over temp indicator
	runIn(15, scheduleNext)
}


def scheduleNext() {
	unschedule(schedHandler)
	unschedule(reschedule)
	schedule('7 7 0 ? * *', reschedule) // Keep the daily check even if no group is ready to run.
	masterGroupMerge()
	String myLabel = baseAppLabel()
	if (!schEnable) {
		logWarn {"Schedule Paused for $myLabel."}
		return
	}

	logInfo {"Checking $myLabel Schedule."}
	Set assignedGroups = selectedValveAssignments().values().collectMany { it.dayGroup ?: [] }
		.collect { it.toString() }.toSet()
	Set runnableGroups = assignedGroups.findAll { id ->
		Map group = state.dayGroupMerge[id]
		timeToSeconds(group?.startTime?.toString()) != null && validDuration(group?.duraTime)
	}
	if (!runnableGroups) {
		logWarn {"Please set Time and Duration"}
		return
	}

	Calendar calendar = Calendar.getInstance()
	int cronDay = calendar.get(Calendar.DAY_OF_WEEK)
	def timings = buildTimings(cronDay).findAll { runnableGroups.contains(it.key) }
	if (!timings) {
		logWarn {"Nothing scheduled for $myLabel Today."}
		return
	}

	if (selectedRainSensorIsWet()) {
		logWarn {"Rain Hold possible for $myLabel Today."}
	}

	int currentMinute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
	def next = timings.find { timeToSeconds(it.startTime).intdiv(60) >= currentMinute }
	if (!next) {
		logInfo {"Nothing scheduled for $myLabel today."}
		return
	}

	def (hour, minute) = next.startTime.split(':')
	String groupId = next.key.toString()
	String cron = "0 $minute $hour ? * *"
	logDebug {"schedule('$cron', schedHandler, [data: ['dKey': $groupId]])"}
	schedule(cron, schedHandler, [data: [dKey: groupId]])
	logInfo {"$myLabel scheduled today."}
}


/*
-----------------------------------------------------------------------------
   Schedule Helper/Handler functions
-----------------------------------------------------------------------------
*/

def schedHandler(data) {
	unschedule(schedHandler)	// don't repeat this day after day.
	if (!schEnable) return

	String myLabel = baseAppLabel()
	logInfo {"Running $myLabel Schedule."}
	String groupId = data["dKey"] as String
	Map groups = state.dayGroupMerge ?: [:]
	Map group = groups[groupId]
	// Older hub state may still contain numeric keys for local rows.
	if (group == null && groupId?.isInteger()) group = groups[groupId.toInteger()]
	if (group?.ot && !state.overTempToday) {
		logInfo {"No Over Temperature today, skipping."}
		runIn(60, scheduleNext)			// find and then schedule the next startTime for today
		return
	}

	if (!validDuration(group?.duraTime)) {
		logInfo {"Invalid duration, skipping."}
		runIn(60, scheduleNext)			// find and then schedule the next startTime for today
		return
	}

	if (selectedRainSensorIsWet()) {
		logWarn {"Rain Hold - schedule skipped for $myLabel Today."}
		runIn(60, scheduleNext)			// find and then schedule the next startTime for today
		return
	}

	valve2start = selectedValveAssignments().findAll { id, valve ->
		valve.dayGroup?.any { it.toString() == groupId }
	}.keySet()
	if (!valve2start) {
		logInfo {"No Valve in Day Group."}
		runIn(60, scheduleNext)			// find and then schedule the next startTime for today
		return
	}
	logDebug {"schedHandler: $groupId, $state.dayGroupMerge, valve2start: $valve2start"}

	vk = valve2start[0] as String
	if (vk != null) {
		valve2start = valve2start.tail()
	}

	setValveActive(vk, true)
	state.inCycle = true
	atomicState.cycleStart = now()
	updateMyLabel(3)

	BigDecimal duraT = group.duraTime as BigDecimal
	currentMonth = new Date().format("M") 	// Get the current month as a number (1-12)
	currentMonthPercentage = state.month2month ? state.month2month[currentMonth].toDouble() / 100 : 1  // Lookup the percent in month2month or 1 
	dura = 60 * duraT * currentMonthPercentage		// duraTime is in minutes, runIn is in seconds
	duraSeconds = Math.max(dura.toInteger(), 20) // Ensure minimum valve timing of 20 seconds
	logDebug {"runIn($duraSeconds, scheduleDurationHandler, [vKey: $vk, dS: $duraSeconds, dV: $valve2start])"}

 	runIn(duraSeconds, scheduleDurationHandler, [data: [vKey: "$vk", dS: "$duraSeconds", dV: "$valve2start"]]) 
}


def scheduleDurationHandler(data) {
	unschedule(scheduleDurationHandler)	// don't repeat this day after day.
	cd = data.vKey as String
	duraSeconds = data.dS.toInteger()
	valve2start = data.dV as String
	logDebug {"schedDurHandler: valveStop: $data.vKey, in Duration: $duraSeconds, next: $valve2start"}

	setValveActive(cd, false)

	// add an interstitial delay to allow the valves to close and recover before opening next.
	pauseExecution(20000)	// 20 seconds between off and the next on

	//  Abort watering if rainhold is detected 
	if (selectedRainSensorIsWet()) {
		logWarn {"Rain Hold triggered mid-cycle. Aborting remaining zones."}
		state.inCycle = false
		atomicState.cycleEnd = now()
		runIn(30, scheduleNext)
		updateMyLabel(4)
		return
	}

	if (valve2start != '[]') {
		valve2start = valve2start.replaceAll(/\[|\]/, '').split(',').collect { it.trim().toInteger() }
		vk = valve2start[0] as String
		if (vk != null) {
			valve2start = valve2start.tail()
			setValveActive(vk, true)

			runIn(duraSeconds, scheduleDurationHandler, [data: [vKey: "$vk", dS: "$duraSeconds", dV: "$valve2start"]])
		}
	} else {
		state.inCycle = false
		atomicState.cycleEnd = now()
		runIn(30, scheduleNext)			// find and then schedule the next startTime for today
		updateMyLabel(4)
	}
}


private Map selectedValveAssignments() {
	Set selectedIds = (settings.valves ?: []).collect { it.id.toString() }.toSet()
	return (state.valves ?: [:]).findAll { id, valve -> selectedIds.contains(id.toString()) }
}


private void setValveActive(String deviceId, boolean active) {
	def device = settings.valves?.find { it.id.toString() == deviceId }
	if (device == null) return

	String name = device.label ?: device.name
	if (usesSwitchRelays()) {
		if (active) device.on()
		else device.off()
		logInfo {"Switch relay $name ${active ? 'on' : 'off'}."}
	} else {
		if (active) device.open()
		else device.close()
		logInfo {"Valve $name ${active ? 'opened' : 'closed'}."}
	}
}


def buildTimings(int cronDay) {
	// Calendar counts from Sunday. Day-group keys count from Monday.
	String day = (cronDay == Calendar.SUNDAY ? 7 : cronDay - 1).toString()
	return (state.dayGroupMerge ?: [:]).findAll { key, group ->
		group[day] == true && timeToSeconds(group.startTime?.toString()) != null
	}.collect { key, group ->
		[key: key, duraTime: group.duraTime, startTime: group.startTime.toString()]
	}.sort { timeToSeconds(it.startTime) }
}


private String baseAppLabel() {
	String label = app.label ?: ""
	int statusStart = label.indexOf('<span ')
	return statusStart < 0 ? label : label.substring(0, statusStart)
}


void updateMyLabel(num) {
	String baseLabel = baseAppLabel()

	String status = ""
	if (settings.schEnable != true) {
		status = '<span style="color:Crimson"> (inactive)</span>'
	} else if (atomicState.isPaused) {
		status = '<span style="color:Crimson"> (paused)</span>'
	} else if (state.inCycle) {
		def beganAt = atomicState.cycleStart ? "started ${fixDateTimeString(atomicState.cycleStart)}" : "running"
		status = "<span style=\"color:Green\"> (${beganAt})</span>"
	} else if (state.inCycle != null && !state.inCycle) {
		def endedAt = atomicState.cycleEnd ? "finished ${fixDateTimeString(atomicState.cycleEnd)}" : "idle"
		status = "<span style=\"color:Green\"> (${endedAt})</span>"
	}

	String newLabel = baseLabel + status
	if (app.label != newLabel) { app.updateLabel(newLabel) }
}


String fixDateTimeString(eventDate) {
	def target = new Date(eventDate)
	def today = new Date().clearTime()
	def yesterday = new Date(today.time - 1 * 24 * 60 * 60 * 1000) // Subtract 1 day
	def tomorrow = new Date(today.time + 1 * 24 * 60 * 60 * 1000) // Add 1 day

	String myDate = ''
	boolean showTime = true

	if (target.clearTime() == today) {
	    myDate = 'today'
	} else if (target.clearTime() == yesterday) {
	    myDate = 'yesterday'
	} else if (target.clearTime() == tomorrow) {
	    myDate = 'tomorrow'
	} else if (target.format('yyyy-MM-dd') == '2035-01-01') { // "Infinity" case
	    myDate = 'a long time from now'
	    showTime = false
	} else {
	    myDate = "on ${target.format('MM-dd')}"
	}

	target = new Date(eventDate)
	String myTime = showTime ? target.format('h:mma').toLowerCase() : ''
	return myTime ? "${myDate} at ${myTime}" : myDate
}


def logsOff() {
	logWarn {"debug logging Disabled..."}
	app?.updateSetting("debugEnable",[value:"false",type:"bool"])
}


def sectFormat(type, myText=""){ 
	if(type == "line") return "<hr style='background-color:#1A77C9; height: 1px; border: 0;'>"
	if(type == "title") return "<h2 style='color:#1A77C9;font-weight: bold'>${myText}</h2>"
	if(type == "subTitle") return "<p style='color:#1A77C9;font-weight: bold; font-size: 1.4em;'>${myText}</p>"
}


def displayHeader() {
	String timetableTitle = usesSwitchRelays() ? "Sprinkler Switch Timetable" : "Sprinkler Valve Timetable"
	section (sectFormat("title", timetableTitle)) {
		paragraph "<div style='color:#1A77C9;text-align:right;font-weight:small;font-size:9px;'>Developed by: C Steele, Matt Hammond<br/>Current Version: ${version()} -  ${thisCopyright}</div>"
		paragraph "\n<hr style='background-color:#1A77C9; height: 1px; border: 0;'></hr>"
	}
}


private Integer timeToSeconds(String timeStr) {
	if (!(timeStr ==~ /[0-9]{1,2}:[0-9]{2}/)) return null
	def (hour, minute) = timeStr.split(':').collect { it.toInteger() }
	return hour < 24 && minute < 60 ? hour * 3600 + minute * 60 : null
}


private boolean validDuration(duration) {
	String minutes = duration?.toString()
	return minutes?.isBigDecimal() && minutes.toBigDecimal() > 0
}


String menuHeader(titleText){"<div style=\"width:102%;background-color:#696969;color:white;padding:4px;font-weight: bold;box-shadow: 1px 2px 2px #bababa;margin-left: -10px\">${titleText}</div>"}
def getThisCopyright(){"&copy; 2023 C Steele"}
