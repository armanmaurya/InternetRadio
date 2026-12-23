# Player Widgets Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add Queue, Station Recordings, four clock widgets and Vinyl to the player grid.

**Architecture:** Each widget is a `PlayerWidget` registered in `StationWidgetRegistry` and/or `RecordingWidgetRegistry`. Widgets for both players are generic over `<T : Enum<T>, D>` like `PlayPauseWidget`. Time and spin maths live in pure functions with unit tests.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3 1.5.0 (Expressive), Coil 3, Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-23-player-widgets-design.md`

## Global Constraints
- Do not commit; the user commits. End each task by reporting its suggested commit message, with no AI attribution.
- Do not install or run the app on a device or emulator; the user tests manually.
- New strings only in `app/src/main/res/values/strings.xml`; never edit `values-xx`.
- Append enum entries; never rename or reorder them. Do not touch default or preset layouts.
- Colors, type and shapes from `MaterialTheme`; motion from `MotionScheme.expressive()`. No pill shapes.
- Nothing animates or ticks while the lifecycle is below STARTED.

Paths: `GRID` = `app/src/main/java/com/armanmaurya/internetradio/ui/mobile/screens/player/grid`,
`TEST` = `app/src/test/java/com/armanmaurya/internetradio/ui/mobile/screens/player/grid`.
Test command: `./gradlew :app:testFossDebugUnitTest --tests '<class>'`

## Review Focus
1. Same station twice in the queue: no duplicate-key crash, only the current index highlighted (Task 1).
2. Station thumbnails turned off or a blank favicon: a fallback icon, not an empty box (Task 1).
3. Time or time zone changed while a minute-only clock is showing: updates at once (Task 3).
4. System animations turned off: Vinyl stays still (Task 5).
5. Midnight and noon in 12-hour format: `12:00`, never `0:00` (Task 3).

---

### Task 1: Queue widget

**Files:** Create `GRID/widgets/QueueWidget.kt`, `TEST/QueueWidgetTest.kt`. Modify `GRID/PlayerGridModel.kt` (append `QUEUE` to `StationWidgetType`), `GRID/StationWidgetRegistry.kt` (after `StationSavedTracksWidget`), `GRID/widgets/PlayerWidgetPreviews.kt` (`PanelPreviewKind.QUEUE`, icon `Icons.AutoMirrored.Filled.QueueMusic`), `strings.xml` (`player_widget_queue` = "Queue").

**Interfaces:**
- Consumes: `StationPlayerData.session`, `StationPlayerData.onPlayIndex: (Int) -> Unit`
- Produces: `object StationQueueWidget`; `internal fun QueueContent(stations: List<RadioStation>, currentIndex: Int, isStrip: Boolean, onPlayIndex: (Int) -> Unit)`

- [ ] **Step 1: Write failing Compose tests** for `QueueContent` (test tags `queue_item_<index>`; Robolectric setup as in `PlayerGridLayoutLockTest`):
  - `tapping a station plays its index`: 3 stations, current 0, tap item 2; recorded index is `2`.
  - `tapping the current station does nothing`: no callback.
  - `duplicate stations render and only current index is selected`: the same station at 0 and 1, current 1; `queue_item_1` `assertIsSelected()`, `queue_item_0` `assertIsNotSelected()`.
  - `opens at the current station`: 50 stations, current 40; `queue_item_40` is displayed.
  - `blank favicon shows fallback icon`: node `queue_fallback_0` exists (unmerged tree).
  - `strip mode plays tapped index`: same as the first test with `isStrip = true`.
- [ ] **Step 2: Run** `*QueueWidgetTest`; expect a compile failure.
- [ ] **Step 3: Implement.** Min 2x1, default 6x5, no max. `isStrip = widget.rowSpan == 1`. List: `LazyColumn` of selectable `SegmentedListItem`, 2.dp gaps, selected colors from its defaults. Strip: `LazyRow` of square logos; the current one has a primary border. Keys are `"$index-${stationUuid}"`. Fallback icon `Icons.Default.Radio`, also used when `LocalAppPreferences.current.showStationThumbnails` is false. When the current index changes, animate-scroll only if that item is off screen. An empty playlist shows only the current station. Wrap in `PlayerGridCardFrame`.
- [ ] **Step 4: Run** `*QueueWidgetTest` and `*PlayerLayoutSeparationTest`; expect PASS.
- [ ] **Step 5: Report** `feat: add queue widget to station player`

### Task 2: Station Recordings widget

**Files:** Modify `GRID/PlayerDataFeeds.kt`, `ui/shared/viewmodels/PlayerViewModel.kt` (`createStationData`), `GRID/PlayerGridModel.kt` (append `STATION_RECORDINGS`), `GRID/StationWidgetRegistry.kt`, `GRID/widgets/StationWidgets.kt`, `GRID/widgets/PlayerWidgetPreviews.kt` (`PanelPreviewKind.RECORDINGS`), `strings.xml` (`player_widget_station_recordings` = "Station Recordings"). Test: `TEST/StationRecordingsWidgetTest.kt`.

**Interfaces:**
- Consumes: `RecordingsTab(...)`, `PlayerViewModel.stationRecordings: StateFlow<List<RecordingFile>?>`, `RecordingsViewModel.deleteRecording(RecordingFile)`
- Produces: `StationPlayerData.stationRecordings: StateFlow<List<RecordingFile>?> = MutableStateFlow(null)`; `object StationRecordingsWidget`

- [ ] **Step 1: Write failing tests** (plain assertions):
  - `station recordings widget is registered as a panel`: `StationWidgetRegistry.byType[STATION_RECORDINGS]!!.category == WidgetCategory.PANELS`.
  - `station data defaults to loading recordings`: `StationPlayerData(session = ...).stationRecordings.value` is null.
- [ ] **Step 2: Run** `*StationRecordingsWidgetTest`; expect a compile failure.
- [ ] **Step 3: Implement.** Min 3x3, default 6x6. Pass `stationRecordings` through `createStationData`. Render `RecordingsTab` in `PlayerGridCardFrame` with `rememberNoOpNestedScrollConnection()`; get `RecordingsViewModel` from `hiltViewModel()` and pass it in. Playback needs no extra work: `RecordingPlaybackControllerImpl.play` already pauses radio and switches mode. In `RecordingsTab`, change the selection bar color to `surfaceContainerHigh` to match the card, clear the selection when the station's list no longer contains it, and move its three hard-coded English content descriptions to string resources, reusing existing ones where present.
- [ ] **Step 4: Run** `*StationRecordingsWidgetTest` and `*PlayerLayoutSeparationTest`; expect PASS.
- [ ] **Step 5: Report** `feat: add station recordings widget to station player`

### Task 3: Clock time core, Digital and Stacked clocks

**Files:** Create `GRID/widgets/ClockTime.kt`, `GRID/widgets/DigitalClockWidgets.kt`, `TEST/ClockTimeTest.kt`. Modify both enums (append `DIGITAL_CLOCK`, `STACKED_CLOCK`), both registries, `GRID/WidgetSettings.kt`, `strings.xml`.

**Interfaces:**
- Produces:
  - `internal fun millisUntilNextTick(nowMs: Long, showSeconds: Boolean): Long`
  - `internal data class ClockText(val hour: String, val minute: String, val second: String, val amPm: String?)`
  - `internal fun clockText(time: LocalTime, is24Hour: Boolean, locale: Locale): ClockText`
  - `@Composable internal fun rememberClockTime(showSeconds: Boolean): State<ZonedDateTime>`
  - `@Composable internal fun ClockDate(time: ZonedDateTime, modifier: Modifier = Modifier)`
  - `CommonWidgetSettings.clockSeconds` (key `seconds`, default false), `clockSecondHand` (key `second_hand`, default true), `clockDate` (key `date`, default false)
  - `class DigitalClockWidget<T : Enum<T>, D>(type: T)`, `class StackedClockWidget<T : Enum<T>, D>(type: T)`

- [ ] **Step 1: Write failing tests:**

```kotlin
assertEquals(15_000L, millisUntilNextTick(45_000L, showSeconds = false))
assertEquals(60_000L, millisUntilNextTick(120_000L, showSeconds = false))
assertEquals(750L, millisUntilNextTick(45_250L, showSeconds = true))
assertEquals(ClockText("12", "00", "00", "AM"), clockText(LocalTime.MIDNIGHT, false, Locale.US))
assertEquals(ClockText("12", "00", "00", "PM"), clockText(LocalTime.NOON, false, Locale.US))
assertEquals(ClockText("9", "05", "07", "PM"), clockText(LocalTime.of(21, 5, 7), false, Locale.US))
assertEquals(ClockText("00", "00", "00", null), clockText(LocalTime.MIDNIGHT, true, Locale.US))
```
  Also a Compose test, `clock refreshes on time zone change`: show `rememberClockTime(false)`'s zone id as text, change `TimeZone.setDefault`, send `ACTION_TIMEZONE_CHANGED` through the Robolectric shadow application, and assert the new zone id appears. Restore the zone in `@After`.
- [ ] **Step 2: Run** `*ClockTimeTest`; expect a compile failure.
- [ ] **Step 3: Implement.** `rememberClockTime` loops inside `repeatOnLifecycle(STARTED)`, reads `ZonedDateTime.now(ZoneId.systemDefault())` each tick, and registers a receiver for `ACTION_TIME_CHANGED` and `ACTION_TIMEZONE_CHANGED`. 12/24-hour comes from `DateFormat.is24HourFormat(context)`; the date uses `DateFormat.getBestDateTimePattern(locale, "EEEMMMd")`.
  - Digital: category MEDIA, min 2x1, default 3x1, `allowMultiple = true`; settings seconds, date, `titleTextSize`, `textAlign`, `showBackground`. AM/PM in a smaller label style.
  - Stacked: min 2x2, default 3x4, `allowMultiple = true`; settings date, `showBackground`. Auto-size the text to fill the card; hours in `primary`, minutes in `onSurface`. Pad a 12-hour hour to two digits.
  - Both use emphasized typography and tabular figures (`fontFeatureSettings = "tnum"`), and expose the full time as one content description. `Preview()` renders a fixed 10:42.
  - Strings: "Digital Clock", "Stacked Clock", "Show seconds", "Show second hand", "Show date".
- [ ] **Step 4: Run** `*ClockTimeTest` and `*PlayerLayoutSeparationTest`; expect PASS.
- [ ] **Step 5: Report** `feat: add digital and stacked clock widgets`

### Task 4: Analog and Minimal clocks

**Files:** Create `GRID/widgets/AnalogClockWidgets.kt`, `TEST/ClockHandsTest.kt`. Modify both enums (append `ANALOG_CLOCK`, `MINIMAL_CLOCK`), both registries (right after the Task 3 clocks), `strings.xml` ("Analog Clock", "Minimal Clock").

**Interfaces:**
- Consumes: `rememberClockTime`, `ClockDate`, `clockSecondHand`, `clockDate` from Task 3
- Produces: `internal data class ClockHands(val hour: Float, val minute: Float, val second: Float)`; `internal fun clockHands(time: LocalTime): ClockHands`; `class AnalogClockWidget<T : Enum<T>, D>(type: T)`; `class MinimalClockWidget<T : Enum<T>, D>(type: T)`

- [ ] **Step 1: Write failing tests:**

```kotlin
assertEquals(ClockHands(90f, 0f, 0f), clockHands(LocalTime.of(3, 0, 0)))
assertEquals(ClockHands(195f, 180f, 0f), clockHands(LocalTime.of(18, 30, 0)))
assertEquals(180f, clockHands(LocalTime.of(0, 0, 30)).second)
```
- [ ] **Step 2: Run** `*ClockHandsTest`; expect a compile failure.
- [ ] **Step 3: Implement.** Degrees are clockwise from 12; the minute hand moves only on whole minutes. Always draw in a centered square.
  - Analog: `MaterialShapes.Cookie12Sided.toShape()` face in `primaryContainer`, numerals 12/3/6/9, rounded hour and minute hands in `onPrimaryContainer`, second hand in `tertiary`. Min 2x2, default 3x3; settings second hand, date, `showBackground`.
  - Minimal: hands only, in `primary` and `onSurface`. Min 1x1, default 2x2; settings second hand, `showBackground`.
  - Both: `allowMultiple = true`. The second hand moves with `MotionScheme.expressive().fastSpatialSpec()`, always forwards, including from 59 to 0. Tick per second only when the second hand is on. Same content description rule as Task 3. `Preview()` shows 10:10.
- [ ] **Step 4: Run** `*ClockHandsTest` and `*PlayerLayoutSeparationTest`; expect PASS.
- [ ] **Step 5: Report** `feat: add analog and minimal clock widgets`

### Task 5: Vinyl widget

**Files:** Create `GRID/widgets/VinylWidget.kt`, `TEST/VinylSpinTest.kt`. Modify both enums (append `VINYL`), both registries (after artwork), `GRID/WidgetSettings.kt`, `strings.xml` ("Vinyl", "Show tonearm").

**Interfaces:**
- Consumes: `stationEffectiveIsPlayingFlow`, `CommonWidgetSettings.artworkShowsTrackCover`
- Produces: `internal data class VinylSpin(val angle: Float, val velocity: Float)`; `internal fun VinylSpin.advance(isPlaying: Boolean, deltaMs: Long): VinylSpin`; `CommonWidgetSettings.vinylTonearm` (key `tonearm`, default true); `class VinylWidget<T : Enum<T>, D>(type: T, isPlayingFlow: (D) -> Flow<Boolean>, artwork: @Composable (D, Boolean) -> String?, onTogglePlayPause: (D) -> Unit)`, where the Boolean means "prefer track cover"

- [ ] **Step 1: Write failing tests:** full speed is 90 degrees per second; speeding up or stopping takes 800 ms, linear.

```kotlin
assertEquals(VinylSpin(0f, 0f), VinylSpin(0f, 0f).advance(isPlaying = false, deltaMs = 16))
assertEquals(90f, VinylSpin(0f, 0f).advance(true, 800).velocity, 0.01f)
assertEquals(45f, VinylSpin(0f, 90f).advance(false, 400).velocity, 0.01f)
assertEquals(0f, VinylSpin(0f, 90f).advance(false, 5_000).velocity, 0f)
assertEquals(10f, VinylSpin(350f, 90f).advance(true, 222).angle, 0.1f) // wraps at 360
```
  Also a Compose test, `vinyl does not spin when animations are off`: with a `MotionDurationScale` of 0 in the effect context, the angle stays 0 after the clock advances 1 s. Expose the angle to the test through a semantics property.
- [ ] **Step 2: Run** `*VinylSpinTest`; expect a compile failure.
- [ ] **Step 3: Implement.** `advance` uses the new velocity for the angle step. The frame loop runs in `repeatOnLifecycle(STARTED)`, exits once stopped, clamps each delta to 64 ms, and applies the angle in `graphicsLayer` only. Record in `inverseSurface` with groove rings, circular label image, `Icons.Default.Radio` fallback. The tonearm swings on and off with `MotionScheme.expressive().defaultSpatialSpec()`. The label is the track cover when preferred and available, else the station favicon or recording folder artwork, or the fallback when thumbnails are off. Tap calls `onTogglePlayPause` with a play/pause content description. Min 2x2, default 4x4, settings tonearm and `artworkShowsTrackCover`.
- [ ] **Step 4: Run** the full suite, `./gradlew :app:testFossDebugUnitTest :app:assembleFossDebug`; expect BUILD SUCCESSFUL.
- [ ] **Step 5: Report** `feat: add vinyl widget`, and list what the user should check on a device: each widget at its smallest, default and largest size, light and dark themes, saved layouts still loading.
