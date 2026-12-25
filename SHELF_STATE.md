# Diana shelf: state

Written 2026-12-25 14:41 CET (Claude agent). Branch `diana-shelf` (off `pre-artemisd` 3b7c5535), v59 / 20.2.8.
Decisions behind it: `/home/comrade/builds/android/ShaderEditor/DECISIONS.md` item 10 and the OWNER DECISIONS section of
`/home/comrade/homelab/docs-consolidated/drafts/shelf-per-app-survey-20261225.md`. Look and window behaviour copied from
ShaderEditor's shelf (`ShaderEditor/app/src/main/java/com/termux/shadereditor/service/WallpaperShelf.java`), no shared code.

## What it is

A pull-out panel on the RIGHT edge of the phone, a real overlay window (`TYPE_APPLICATION_OVERLAY`) owned by Diana,
normal buttons. Same window as ShaderEditor's: 288 dp wide, gravity END|CENTER_VERTICAL, 180 ms slide, flags
NOT_FOCUSABLE | NOT_TOUCH_MODAL | WATCH_OUTSIDE_TOUCH | LAYOUT_IN_SCREEN, dark glass panel with two cut corners and a thin
red border, teal rows, red section titles, red bar on the left of a row that is ON. Title "diana" + x.

The stream notification is NOT changed (layout, buttons and posting untouched). The shelf is extra.

## Files

- NEW `app/src/main/java/com/limelight/DianaShelf.java`: the window + content.
- NEW `app/src/main/java/com/limelight/ShelfReceiver.java`: the broadcast receiver (toggle / open / close).
- `app/src/main/java/com/limelight/Game.java`: small doors only, no new behaviour: `shelfOwner()` (= `streamCtrlOwner`),
  `shelfStreamControl(cmd)` (= `onStreamControl(cmd)`), `shelfToggleOn(cmd)` (the same fields the notification tints),
  `shelfGatherHere()`, `shelfSpecialKeysMenu()`; `postStreamControls()` / `cancelStreamControls()` call
  `DianaShelf.ownerChanged()` so an open shelf follows the stream.
- `app/src/main/java/com/limelight/GameMenu.java`: `showSpecialKeysMenu()` private -> package-private (one word).
- `app/src/main/AndroidManifest.xml`: `uses-permission SYSTEM_ALERT_WINDOW` + receiver `.ShelfReceiver`
  (exported, `android:permission="android.permission.WRITE_SECURE_SETTINGS"`, as ShaderEditor's).
- `app/build.gradle`: versionCode 58 -> 59, versionName 20.2.7 -> 20.2.8.

## The toggle (dock tile)

    am broadcast -n com.termux.diana.root.noir/com.limelight.ShelfReceiver -a com.termux.diana.action.TOGGLE_SHELF [--ez open true|false]

No extra = toggle; `--ez open true` = open; `--ez open false` = close. Action name in Diana's own style
(`com.termux.diana.*`, like `com.termux.diana.STREAM_CTRL`), fixed across build types. It is a BROADCAST to a manifest
receiver, never an Activity, so it works with and without a stream and does not pause `Game`. The sender needs
`WRITE_SECURE_SETTINGS` (shell and Lawnchair have it).

## Permission step (main session, on the phone, once after install)

    adb shell appops set com.termux.diana.root.noir SYSTEM_ALERT_WINDOW allow

(Without it the shelf does not open and logcat tag `DianaShelf` says "no overlay permission: appops set ...".)
Install as before: `blazer-sysapp-update install com.termux.diana.root.noir <apk>`.

## Which button calls what (all existing code)

Section "stream" (the notification's nine, same order, each `Game.onStreamControl(cmd)` = the switch the notification's
PendingIntents reach):

| Row | cmd | runs | shelf after tap |
|---|---|---|---|
| Controller | 0 | `toggleVirtualController()` | stays, red bar = on |
| Special keys | 1 | `toggleKeyboardController()` | stays, bar = on |
| Perf overlay | 2 | `toggleHUD()` | stays, bar = on |
| Disconnect (PiP) | 3 | `minimizeKioskToPip()` | closes |
| KB spacer | 4 | `toggleImeSpacerSuppression()` | stays, bar = spacer works |
| Upload clip | 5 | `sendClipboard(true)` | stays |
| Fetch clip | 6 | `getClipboard(0)` | stays |
| Rotate | 7 | `rotateScreen()` | closes |
| Video to phone / Video back | 8 | `toggleVideoToPhone()` | closes |

Section "i3":
- Pixel Menu -> `Game.openPixelMenu()` (Super+Ctrl+M; what the menu entry / 4-finger tap does today).
- Next workspace -> `Game.switchWorkspace()` (Super+Ctrl+N).
- ALL: workspaces here -> Cybersyn FIFO `script:i3-gather-here` (what vol-up does while streaming).

Section "menu" (GameMenu points, each its existing method; focus-needing ones wait for Game focus like
`runWithGameFocus`, bounded to 2 s):
- Keyboard -> `toggleKeyboard()`; Full virtual keyboard -> `toggleFullKeyboard()`; Zoom mode -> `toggleZoomMode()`
  (bar = on); Mouse mode... -> `selectMouseMode(game)` (shelf closes, the existing dialog opens; only if
  `allowChangeMouseMode`); Touch sensitivity -> `switchTouchSensitivity()`; Floating button ->
  `toggleFloatingButtonVisibility()`; Task manager -> `sendKeys(Ctrl+Shift+Esc)`; Special-key list... -> GameMenu's own
  `showSpecialKeysMenu()` dialog (shelf closes; holds Esc, F11, Alt+F4, Win, the i3 keys, his imported shortcuts).
- Section "server commands" (only when the host sent any): one row per command -> `sendExecServerCmd(i)`.
- Quit session (red) -> `Game.quit()` (shelf closes).

GameMenu's Upload / Fetch clipboard, HUD, spacer, controller, special-keys overlay, rotate are already in "stream".
Key-chord buttons do nothing (live line says "not connected yet") while `conn == null`.

No stream running: one line "no stream is running", nothing else; no crash path (`Game.shelfOwner()` null).

Closes on: x, a tap outside (it still reaches what is under it, same as ShaderEditor), Back, screen off, and the rows
marked above. When the stream ends while open it switches to "no stream is running"; Rotate's new Game re-posts and an
open shelf would follow it (it closes on Rotate anyway).

## Verified (comrade, 2026-12-25)

- `assembleRootRelease`: BUILD SUCCESSFUL (exit 0), logs in `/tmp/claude-1000/s/796653988875/scratchpad/diana-shelf-build/`.
- APK `app/build/outputs/apk/root/release/app-root-arm64-v8a-release.apk` (43840797 bytes, sha256
  c302303fd3004ff29bce440d8fcd2b779a42fc72c1b26f4c9fd253dc229cc431): package `com.termux.diana.root.noir`, versionCode
  59, SYSTEM_ALERT_WINDOW present, receiver `com.limelight.ShelfReceiver` with the action and the permission in the
  compiled manifest, signed with the usual cert (SHA-256 ce89479e...), the shelf strings in classes.dex (R8 kept it).
- `testRootReleaseUnitTest`: 58 tests, 7 failed, the SAME 7 fail on `pre-artemisd` without these changes (checked by
  stashing the changes and re-running): LayoutInflationTest, SimpleStartupTest, StartupTest, ProfilesActivityUiTest ...
  Pre-existing, not caused by the shelf.

## Needs the phone (nothing tested on the device)

- Install, the appops step, then the broadcast above with and without a stream.
- That the overlay over a running stream does NOT pause Game / drop kiosk / push it to PiP (expected: an overlay window
  does not pause an Activity; never checked here).
- That focus-needing rows (Keyboard, Zoom, Mouse mode, Touch sensitivity) work with the overlay on top.
- The dock tile itself (Lawnchair side, not touched in this round). NOTE: if Quick tap opens the edge dock through
  `EdgeDockTriggerActivity` (an Activity), opening the DOCK over a stream may itself pause Game, before the shelf
  broadcast is even sent (survey, "How it opens and closes"). Check on the phone.

## Not in this round

- Native per-entry i3 buttons (Pixel Menu sections): owner decision, later round.
- Start-a-stream buttons when no stream runs.

## Way back

- Code: `git checkout pre-artemisd` (the shelf lives only on `diana-shelf`).
- Phone: v59 is installed over v58; going back = build `pre-artemisd` with versionCode 60 and install that (no
  downgrade / uninstall-updates: see memory "No rollback of compressed-JNI system apps"). Or just revoke the overlay
  (`appops set com.termux.diana.root.noir SYSTEM_ALERT_WINDOW deny`): the shelf then never opens, all else is as v58.

## 15:56 (2026-12-25) on the phone: owner confirmed
- Diana vc 59 installed 14:42 (blazer-repack-privapp --privileged + blazer-sysapp-update), overlay allowed by appops.
- Opened from the Lawnchair edge dock's shelf tile (swipe up; the dock itself now opens over a stream because Quick tap
  sends a broadcast, Cybersyn 0.2.83). OWNER: "the strip works in diana": the shelf comes out over the running stream.
- Not yet reported by him: each button's effect, kiosk mode after closing, the shelf with no stream running.
