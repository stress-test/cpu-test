# PianoTiles AutoPlayer

Android prototype for Piano Tiles 2. Uses Android Accessibility screenshot capture (Android 11+) to detect dark tiles near a configurable hit line, then taps with accessibility gestures.

## Build APK
Open **Actions → Android APK → Run workflow** (or push to main). Download the `PianoTiles-AutoPlayer` artifact.

## Setup
1. Install the APK on Android 11+.
2. Open the app and enable **PianoTiles AutoPlayer** under Accessibility settings.
3. Return to the app, enable Auto Player, then open the game.
4. Start with conservative sensitivity and test in a low-pressure mode.

Android may show a persistent accessibility indicator. The service only captures the screen while enabled and does not upload screenshots.

## Notes
- This is an experimental vision prototype, not a guaranteed perfect player.
- Works best when the four lanes are visible and unobstructed.
- Dark UI elements may cause false detections; adjust hit-line and threshold.
- Accessibility permission is powerful. Review the source before enabling it.
