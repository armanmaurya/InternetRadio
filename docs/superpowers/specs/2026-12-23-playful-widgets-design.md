# Playful player widgets: Speakers, Cassette, Dancing Pet

Status: approved 2026-12-23. Both players. Built in this order on `player-widgets`.

| Widget | Size | Behavior | Settings |
|---|---|---|---|
| Speakers | 3x4 | Woofer follows bass, tweeter follows highs; wide sizes show a pair | cabinet (wood, dark, theme), grille |
| Cassette | 5x3 | Tape winds left to right, emptier hub turns faster; tap plays/pauses | shell (clear, smoke, theme) |
| Dancing Pet | 3x3 | Bobs to the beat, sleeps when paused, puzzled while buffering, headphones while recording; tap to pet | fur, background |

- **Cassette position:** recordings use the real position; live radio winds a side in 30 minutes, then flips A/B.
- **Casting:** no samples reach the phone, so Speakers and the pet use a gentle steady beat.
- **Battery:** no frames when paused or off screen. Honors "remove animations".
- **Style:** Material 3 Expressive cards, type and motion; natural colors for wood and tape.
- Drawn in code, no image assets.
- Snake and Window were designed, then dropped at the user's request.

Approaches: one configurable "scene" widget was rejected; separate widgets give each its own size,
settings and preview, as chosen for the clocks.
