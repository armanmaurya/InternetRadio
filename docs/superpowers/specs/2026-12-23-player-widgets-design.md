# New player widgets: Queue, Station Recordings, Clocks, Vinyl

Status: approved 2026-12-23

## Intent
Let people switch stations, reach a station's recordings, and give the player more
personality without leaving the customizable player grid.

## Goals
Seven widgets, built in this order:

| Widget | Player | Category | Default size (cols x rows) | Settings |
|---|---|---|---|---|
| Queue | Station | Panels | builder's call | none |
| Station Recordings | Station | Panels | builder's call | none |
| Digital Clock | Both | Media | 3 x 1 | seconds, date, text size, alignment, background |
| Stacked Clock | Both | Media | 3 x 4 | date, background |
| Analog Clock | Both | Media | 3 x 3 | second hand, date, background |
| Minimal Clock | Both | Media | 2 x 2 | second hand, background |
| Vinyl | Both | Media | builder's call | tonearm, track cover on label |

- **Queue:** the current playlist. Current station highlighted; opens scrolled to it; tap plays a
  station. At one row tall it is a horizontal logo strip, otherwise a vertical list.
- **Station Recordings:** every recording of the current station, updating on add/delete. Tap plays
  it in the recording player. Reuses the list in the currently unused `RecordingsTab`, including
  notes and multi-select delete. Handles loading, empty, and missing folder access.
- **Clocks:** 12/24-hour format follows the phone. Shared timekeeping that ticks per minute, or per
  second only when seconds are shown, and stops when not visible. Correct after a time or time zone change.
- **Vinyl:** record with artwork as its label. Spins while playing, eases to a stop when paused.
  Tap toggles play/pause. No animation frames while stopped.

## Material 3 Expressive
- Analog face: `MaterialShapes` cookie shape. Minimal face: hands only.
- Motion from `MotionScheme.expressive()` (the app theme uses the standard scheme; changing it app-wide is out of scope); colors, type and shapes from theme tokens.
- Clock numerals use emphasized/display type. No hard-coded colors.
- Lists use Expressive list items and `LoadingIndicator`, consistent with existing panels.
- Pickers stay filled, never pill-shaped.

## Non-goals
Queue reordering/removal; flip, word or binary clocks; Listening Stats (deferred).

## Constraints
- Not added to existing, default or preset layouts; saved layouts must keep loading.
- Enum names are persisted in layout JSON: append, never rename.
- New strings in the default English `strings.xml` only.
- No emulator testing: the user tests on a device. Unit tests cover pure logic.

## Approaches considered
- **One Clock widget with a Style setting:** smaller picker, but one size rule and one settings list
  must fit every look.
- **Separate widget per clock (chosen by the user):** right size, settings and preview for each.
  The picker is a flat list with no section headers, so the clocks sit next to each other in it.

## Left to the builder
Default sizes marked above, file layout, exact spin speed and hand geometry.
