# BlindNav AI V2 — Voice Command Reference

BlindNav AI V2 supports hands-free voice control from every screen using the foreground **Hey BlindNav** Vosk wake-word detector or the **Voice Assistant** microphone button (`GlobalVoiceAssistant` -> `VoiceIntentParser` -> `VoiceCommandDispatcher` -> `NavigationSessionManager` / `AudioPriorityManager`).

---

## 1. Conversational Route & GPS Commands
*(Confirmation-gated & dynamic — no hardcoded destinations.)*

| Spoken Command Examples | Action Executed |
| :--- | :--- |
| *"Route me to Pollachi"*, *"Take me to Pollachi"*, *"Navigate to Railway Station"*, *"Get directions to..."* | Dynamically searches saved places + `RouteProvider` (`PlacesResolver`), requests clarification if multiple matches exist, and asks *"Say yes or no"* before computing the real walking route from GPS. |
| *"Yes"*, *"Yeah"*, *"Confirm"*, *"Proceed"* | Confirms the pending destination, emergency dialer/share action, or destructive clear prompt. |
| *"No"*, *"Cancel"*, *"Never mind"* | Cancels the active confirmation prompt or route confirmation. |
| *"Start route assistance"* / *"Resume route"* | Opens Map & Walking Preview, refreshes `FusedLocationProviderClient`, and summarizes active preview or prompts for destination. |
| *"Stop route assistance"* / *"Cancel route"* | Clears active route preview, markers, polyline, and confirmation state (`USER_CONTROL` priority). |
| *"Change destination"* / *"New destination"* | Clears current route and prompts `"Where would you like to go next?"`. |
| *"Repeat directions"* / *"Repeat route"* | Repeats active preview step, total distance/duration, scope notice, and pedestrian warning. |
| *"How far is my destination?"* / *"Distance to destination"* | Speaks planned route distance & walking time (if active) plus current straight-line GPS distance and cardinal bearing. |
| *"Where am I?"* / *"My location"* / *"Compass heading"* | Speaks current FusedLocation latitude, longitude, accuracy quality (`±X m`), and compass heading. |
| *"Save this place"* / *"Save place as Home Gate"* | Saves current GPS coordinates locally in Room database. |

---

## 2. Live Object Awareness & Camera Commands

| Spoken Command Examples | Action Executed |
| :--- | :--- |
| *"Start obstacle detection"* / *"Start navigation"* | Opens Live Object Detection (`Detect`) and enables CameraX + EfficientDet-Lite0 inference. |
| *"Stop obstacle detection"* / *"Stop navigation"* | Stops object detection inference and announces stop (`USER_CONTROL`). |
| *"What can you see?"* / *"Describe scene"* | Queries `ObstacleAwarenessEngine` (starts camera if idle) and reports detected objects/zones or honest camera/stale status without claiming clear crossings. |
| *"Repeat"* / *"Say again"* | Repeats last reading chunk or obstacle/system announcement (`bypassMute = true`). |
| *"Turn on flashlight"* / *"Flashlight off"* / *"Flashlight"* | Toggles rear camera torch during active CameraX session. |

---

## 3. Reading Assistant (OCR) & History Commands

| Spoken Command Examples | Action Executed |
| :--- | :--- |
| *"Open reading assistant"* | Opens Reading Assistant (`Read`). |
| *"Scan text"* / *"Read this"* / *"Scan document"* | Opens Reading Assistant and triggers rear-camera OCR capture. |
| *"Import image"* / *"Open gallery"* | Opens gallery picker in Reading Assistant for OCR extraction. |
| *"Read aloud"* | Starts chunked TTS reading of the scanned text. |
| *"Pause reading"* / *"Resume reading"* | Pauses/resumes `ChunkedReadingController` preserving paragraph position. |
| *"Save reading"* / *"Save to history"* | Saves current OCR text to local Room Reading History. |
| *"Open history"* | Opens Reading History & Obstacle Log. |
| *"Search history for `<word>`"* | Filters saved scans dynamically by keyword. |
| *"Read last scan"* / *"Replay latest history"* | Reads the newest saved reading entry aloud. |
| *"Clear reading history"* | Prompts Yes/No confirmation before clearing Room reading history. |

---

## 4. Audio Priority, Speech & Global Navigation Commands

| Spoken Command Examples | Action Executed |
| :--- | :--- |
| *"Stop speaking"* / *"Stop"* / *"Quiet"* | Immediately halts all active TTS (`USER_CONTROL`, tier 5). |
| *"Mute navigation"* / *"Mute alerts"* | Mutes obstacle & route announcements (`AudioPriorityManager`). |
| *"Resume audio"* / *"Unmute alerts"* | Clears focus loss/mute state and resumes assistive audio. |
| *"Volume up"* / *"Volume down"* / *"Max volume"* | Adjusts `AudioManager.STREAM_MUSIC` volume cleanly. |
| *"Speak faster"* / *"Speak slower"* / *"Normal speed"* | Updates DataStore speech rate and TTS engine live. |
| *"High contrast on"* / *"High contrast off"* | Toggles dedicated high-contrast theme in DataStore. |
| *"Enable wake word"* / *"Disable wake word"* | Toggles foreground Vosk `"Hey BlindNav"` wake-word listening. |
| *"Go home"* / *"Settings"* / *"Offline readiness"* / *"Privacy"* / *"Help"* / *"Go back"* | Navigates to the corresponding accessible screen. |

---

## 5. Emergency Assistance Commands
*(All phone & share actions require explicit Yes/No confirmation and never auto-dial.)*

| Spoken Command Examples | Action Executed |
| :--- | :--- |
| *"Emergency"* / *"SOS"* | Opens Emergency Assistance screen. |
| *"Dial 112"* / *"Call 112"* | Requests Yes/No confirmation, then opens Android Dialer with `112`. |
| *"Call primary contact"* / *"Call emergency contact"* | Requests Yes/No confirmation, then opens Android Dialer for saved primary contact. |
| *"Share my location"* / *"Send emergency location"* | Requests Yes/No confirmation, then opens Android Share Sheet with live GPS message. |
| *"Speak distress alert"* | Requests Yes/No confirmation, then speaks distress message + GPS status aloud. |
