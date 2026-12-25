# artemisd / overlay scope

Append-only. If a decision changes, add a new dated entry saying what changed
and why — never edit or delete an earlier entry.

## 2026-08-20 — artemisd (Service-based daemon) abandoned; restart as a real Activity

**Context:** artemisd was a persistent `Service`-based Moonlight overlay daemon
(`com.limelight.overlay` package: `ArtemisDaemonService`, `StreamController`,
`ArtemisOverlayWindow`, `ArtemisConfig`, etc.), built over 2+ weeks with
several full restarts. A full audit against `Game.java` (stock Diana's real
streaming Activity) on 2026-08-20 found 13 concrete divergences across 7 of
10 audited files — not isolated bugs, a systemic pattern: the daemon
reimplemented pieces of Game.java's connection/decoder/pacing/display-mode
logic as new hand-rolled code instead of literally porting it, and in the
worst case (`ArtemisDaemonService`) sourced fps/bitrate from an entirely
separate config store (`ArtemisConfig`, its own JSON-backed settings with its
own defaults) instead of the real Diana settings screen. Flagged items
included: "Warp Drive" frame pacing never applied, "Use Virtual Display" and
"Tight Vsync" (both enabled in the user's real settings) never wired, HDR
completely unwired, bitrate ignoring metered-network state, and the
client-side display-mode-matching logic being a rough stand-in for Game.java's
real algorithm. Full findings are in that session's conversation log, not
duplicated here.

Root cause discussed and agreed: `Game.java` is an `Activity`; the daemon is
a `Service` with no Activity behind it, so nothing in the daemon could
directly reuse Game.java's real Activity-bound code — everything had to be
either extracted into shared classes (done properly once, for input:
`GameInputController`, lifted verbatim out of Game.java, both callers use the
same code) or reimplemented from scratch (done for everything else, which is
what actually went wrong).

**Decision:** ditch the Service/no-Activity architecture entirely. The
overlay becomes `Game.java` itself, cold-launched via intent with the
connection details pre-filled (host, app id, cert — whatever the existing
computer-list/app-list picker already passes to start Game.java normally),
skipping that picker UI so it auto-connects immediately on launch. This is
not "extract shared logic into new helper classes" (rejected as unnecessary
extra surgery) — it's "just launch the real thing directly." No new
connection/decoder/pacing/config code gets written at all; every setting and
every code path is the real one, automatically, because it's literally the
same class Diana already uses.

**Explicit tradeoff accepted, discussed and agreed:** artemisd's core design
goal ("never drop the connection, hide = pause decode, show = instant
resume") is given up. A plain Activity gets torn down on backgrounding, same
as vanilla Diana already does — so hiding/showing the overlay means a real
reconnect each time, not an instant resume. Measured host/network latency
this session (2-14ms host processing, single-digit ms network) suggests this
reconnect will be fast, not the multi-second stall a cold connection from
scratch might imply, but it is a real, felt difference from what artemisd
was built to do. User's explicit call: "I don't want to chase features
anymore" — simple and correct over persistent and drift-prone.

**Rollback base:** commit `b095f2b4` (2026-07-24) on the `moonlight-noir`
branch — the last commit before the `overlay/` package was introduced
(`2bb5b34a`, same day). 19 commits of artemisd work sit on top of it.

**Plan (not yet executed):**
1. Clone fresh from `b095f2b4` (or branch from it in the existing repo).
2. Cherry-pick from the artemisd commits whatever has no Game.java
   equivalent and wasn't flagged by the audit — trigger/launch plumbing
   (widget, shortcut, Quick Tap wiring), repointed at launching Game.java
   directly instead of `ArtemisDaemonService`. Anything Service-lifecycle-
   specific (screen-off hide/show, the persistent notification, the
   overlay Window/Surface management) does not carry over — it doesn't
   apply to a plain Activity launch.
3. Do NOT cherry-pick `StreamController.java`, `ArtemisDaemonService.java`,
   `ArtemisOverlayWindow.java`, or `ArtemisConfig.java` — these are exactly
   the files the audit flagged; none of their logic should survive into the
   new approach.
4. RESOLVED (2026-08-20, verified by reading the actual source): no new
   connection/launch code is needed at all. Stock Diana already ships
   `ShortcutTrampoline` (app/src/main/java/com/limelight/ShortcutTrampoline.java)
   — takes a saved computer UUID/name (+ optional app UUID/ID/name) as intent
   extras, resolves the computer via `ComputerManagerService`, sends
   Wake-on-LAN if needed, polls until online+paired, then launches `Game.class`
   fully configured via the real `ServerHelper.createStartIntent()` — no
   picker UI. This is the exact mechanism stock app/PC home-screen shortcuts
   already use (`ServerHelper.createAppShortcutIntent()` /
   `createPcShortcutIntent()`). "Cold start, auto-connect" = fire this intent
   at `ShortcutTrampoline` with the right extras. Zero new Java code for the
   connection/launch path.
5. Per [[feedback_strip_down_fork_mandatory_diff_audit]] (standing rule as of
   2026-08-20): before this is called done, run the same kind of audit again
   — confirm nothing new got hand-rolled in the trigger/launch wiring.

## 2026-08-21 — late-night session: keyboard spacer, anchor-drag, PiP crop attempt

**Context:** returned to stock Diana (branch `pre-artemisd`) after the artemisd
abandonment. This session covered Apollo (host, `~/apollo-xrandr`) dynamic
resolution registration, AuraOrbit-lite Quick Tap wiring, and several Diana-side
features. Only the Diana-side changes are logged here; Apollo/AuraOrbit have
their own scope.md entries in their own repos.

**Shipped and confirmed working:**
- Anchor-drag gesture (`app/src/main/java/com/limelight/ui/AnchorDragGestureRecognizer.java`,
  new file): hold one finger, drag a second → holds Super + relative mouse move on
  comrade (i3 Mod+drag). Ported from the abandoned artemisd overlay daemon's
  `ArtemisGestureRecognizer` (commit 7f4797ec, `moonlight-noir` branch) — only the
  anchor-drag row, since edge-back/bottom-home already work natively via Android's
  own system gesture nav (stock Diana doesn't suppress system gestures the way the
  overlay had to). Wired as a touch pre-filter in `Game.onTouch()`, Host methods call
  `conn.sendKeyboardInput`/`sendMouseMove` directly — no daemon/overlay indirection.
- `Game.publishCybersynFifo(topic, payload)` (in `Game.java`): a general-purpose
  writer into Cybersyn's ingest FIFO, same mechanism as SpectreBoard's
  `CybersynFifo.kt`/`cybersyn-send`, same file (`/data/data/com.termux/files/usr/tmp/cybersyn-pub.fifo`),
  works because Diana shares UID 1000 with the com.termux family. Currently only
  used by `keyboard_visible` (see below); kept as a reusable primitive for future work.
- IME-visibility → host keyboard-spacer fix: SpectreBoard used to publish
  `cybersyn/hid/keyboard_visible` from its own global IME lifecycle
  (`onStartInputView`/`onFinishInputView`), which fired for *any* app's text field
  (SpectreBoard is the system default IME) — popped the host-side i3 spacer for
  unrelated typing anywhere on the phone. Removed that publish from SpectreBoard
  (`LatinIME.java`); Diana now publishes it itself from a `WindowInsets` IME-visibility
  listener on its own root view (`Game.java`, near the existing frame-rate-setup
  block), debounced 200ms (Android's IME show/hide reports multiple true/false flips
  mid-animation). Host side (`~/homelab/cybersyn-hid-relay.py`): the spacer is now a
  persistent Tk-window-turned-back-to-urxvt (see below) that gets resized instead of
  spawned/killed per toggle, follows your currently-focused workspace on every show
  (`_move_spacer_to_focused_workspace`), height computed live as
  `primary_output_height * 0.30` (was a fixed 885px tuned for one resolution,
  broke once tonight's dynamic multi-resolution Apollo work landed), fully
  transparent (`_NET_WM_WINDOW_OPACITY=0`, window id read straight from
  `i3-msg get_tree`'s JSON — no `xdotool` involved, since `xdotool search`
  mysteriously hangs when invoked from inside this specific running service,
  reproduced repeatedly, root cause never found), `no_focus` registered in
  `~/.config/i3/config` so it never steals keystrokes, `-sb` (not `-scrollBar false`,
  which is malformed urxvt syntax) to drop the scrollbar. All confirmed working live.

**Tried and reverted (2026-08-21, same session) — do not re-attempt without new info:**
- PiP top-third crop via `setSourceRectHint`/`setAspectRatio` cropped to 1/3 height:
  didn't achieve a real crop, just resized/squeezed content — Android's PiP source
  rect hint is (at most) an enter/exit animation shape hint, not an ongoing content
  crop, at least not observably on this device/Android version.
- PiP top-third crop via directly scaling the stream SurfaceView (anisotropic Y-only
  scale + restore on exit): visibly disturbed the layout, user rejected on sight.
- Auto-rotate-to-landscape on PiP entry via `rotateScreen()` (client-side
  `setRequestedOrientation`, no reconnect): tried from `onConfigurationChanged`
  first (raced against `rotateScreen()`'s own secondary config-change event, wrong
  enter/exit sequencing), then from the dedicated `onPictureInPictureModeChanged`
  callback (same symptom persisted — Android's PiP window appears to ignore the
  Activity's requested orientation while actually PiP-windowed, so the rotate only
  visibly took effect on exit, colliding with something re-asserting normal
  orientation right after — root cause not confirmed).
- Host-side rotate-instead-of-client-side: Diana publishes `cybersyn/hid/pip_mode`
  (on PiP enter/exit) and `cybersyn/hid/device_orientation` (on physical device
  rotation, via `OrientationEventListener`, ±20° hysteresis buckets) over the same
  FIFO mechanism as `keyboard_visible`; host (`cybersyn-hid-relay.py`,
  `handle_pip_mode`/`handle_device_orientation`/`_set_vkms_landscape`) rotates the
  primary VKMS output via plain `xrandr --rotate`. Built, deployed, self-tested via
  manual `mosquitto_pub` (looked correct in isolation) — but live on-device it was
  "all over the place," reactions untrustworthy. **Reverted from Diana** (the
  `OrientationEventListener` field/instantiation/onDestroy-cleanup and the
  `onPictureInPictureModeChanged` override are removed entirely — check
  `git diff` against this point if picking this back up). **NOT reverted from
  `cybersyn-hid-relay.py`**: `handle_pip_mode`/`handle_device_orientation`/
  `_set_vkms_landscape`/`_get_primary_output_name` and the two topic
  subscriptions are still there, just dormant (nothing publishes to those topics
  with Diana's rotate code removed) — harmless to leave, but worth cleaning up if
  this approach is abandoned for good rather than resumed.

**Next time picking this up:** start by finding out *why* it was "all over the
place" — is it the sensor bucketing genuinely flapping despite the hysteresis
zones, multiple Diana sessions/stale FIFO writes, or something in how
`_set_vkms_landscape` interacts with an active Apollo capture session
(`x11grab` mid-capture during a live `xrandr --rotate`)? Wasn't diagnosed with
real evidence (logcat/journalctl) before the revert decision — this session
just ran out of steam late at night, not out of hypotheses.

## 2026-08-25 — Mobile streaming profile (session 1): top-align, metered
bitrate, IME spacer toggle, custom OSC keys

**Context:** user needs artemis usable over German mobile data (unreliable,
variable-bandwidth cellular, e.g. DB trains). Worked through what's actually
tunable in stock Diana (this branch, `pre-artemisd` — the daemon approach
above is dead, ignore it for anything below).

**Shipped and confirmed working, live-tested:**
- Fps: recommended ~15-20 over ~10 as the floor — at a fixed bitrate ceiling,
  fps and bandwidth aren't independent (rate control divides one bit budget
  across however many frames/sec), so lower fps gives more bits-per-frame
  headroom exactly when motion (dragging/scrolling) needs it, at the cost of
  input-echo cadence, not bandwidth. User confirmed 15fps "surprisingly fine."
- Resolution: kept near-native width, portrait-shaped (1200x1920, user's own
  direct entry, not auto-inverted) rather than downscaling both dimensions —
  AV1 handles flat/text desktop content efficiently even at low bitrate, so
  legibility was prioritized over raw pixel-count savings.
- `meteredBitrate` (`PreferenceConfiguration`/`Game.java:549,798`) is real,
  live, automatic — `Game.java` already switches to it whenever
  `ConnectivityManager.isActiveNetworkMetered()` is true, which is universal
  for cellular regardless of the user's data plan (metered is a transport-type
  classification, not a billing concept — confirmed live via `dumpsys
  connectivity`, Vodafone DE LTE + the Tailscale VPN network both correctly
  lack `NOT_METERED`). No manual profile-switch needed for bitrate specifically,
  only for resolution/fps.
- **Top-align bug, root-caused and fixed:** the "streaming picture pins to top
  instead of center" toggle (`checkbox_enable_view_top_center` /
  `alignDisplayTopCenter`, wired into `Game.java`'s `streamContainer` gravity +
  `StreamContainer.onMeasure()`'s aspect-fit sizing) was flaky for
  ~multiple prior sessions ("never really got it to stick"). Root cause:
  `autoInvertVideoResolution` (default **true**) is designed for
  landscape-typed-then-auto-inverted profiles; this profile's resolution was
  entered directly as portrait-shaped, so whenever portrait was correctly
  detected, the invert logic "helpfully" swapped it back to landscape shape —
  wrong for this setup, producing a mismatched aspect-fit that looked like
  gravity wasn't sticking. Fix: `autoOrientation` **on** (so the window
  correctly locks portrait via `setPreferredOrientationForActivity()` instead
  of the hardcoded-landscape fallback) + `autoInvertVideoResolution` **off**
  (so the directly-entered 1200x1920 never gets swapped regardless of detected
  orientation). Confirmed live: top-align sticks correctly now, window opens
  in portrait immediately, no manual rotate needed.
- **`suppressImeSpacer` toggle** (new `PreferenceConfiguration` field +
  `Game.java`/`GameMenu.java`): profiles with a shortened stream height
  (top-aligned, black padding below reserved for the keyboard) don't need the
  host's i3 keyboard-spacer (`cybersyn-hid-relay.py`) to ALSO carve out space —
  redundant double-reservation. Gated at
  `Game.publishKeyboardVisibleToCybersyn()` — when set, the IME-visibility
  publish to Cybersyn is skipped entirely, host spacer never triggers.
  Deliberately placed as an in-stream quick-menu toggle
  (`GameMenu.showAdvancedMenu`, next to Toggle HUD — "Disable/Enable Host
  Keyboard Spacer"), NOT a Settings-screen checkbox — user explicitly rejected
  Settings as "a bad place," wanted it reachable while actively streaming.
  Session-only flip like `toggleHUD()`/`toggleZoomMode()`, no persistence.
  Built as `root` release variant (`assembleRootRelease` — **not** debug,
  debug gets `applicationIdSuffix` and installs as a separate package,
  doesn't update the real app) via `blazer-sysapp-update install`.
- **Custom on-screen-keyboard button layout, pixel-exact via direct
  SharedPreferences write** (not manual dragging): confirmed on real device
  measurements (screen 1280x2856, stream 1200x1920 top-pinned+h-centered →
  black band x:[0,1280] y:[1920,2856]). Format: `keyBoardVirtualControllerElement
  .getConfiguration()/loadConfiguration()` — flat JSON per elementId
  (`{"LEFT","TOP","WIDTH","HEIGHT","ENABLED","HIDDEN"}`, raw pixels, no
  scaling), stored in SharedPreferences file named by the `keyboard_axi_list`
  pref (default `"OSC_Keyboard"`, on-device
  `/data/data/com.termux.diana.root.noir/shared_prefs/OSC_Keyboard.xml`).
  ElementIds are fully deterministic from `assets/config/keyboard.json` (e.g.
  `key_113`=Ctrl, `key_61`=Tab) plus the always-added
  `BUILTIN_I3_SHORTCUTS` (`builtin_i3_0..11`) and the F1/F2/F3→i3 remap
  (`remap_key_131/132/133`, NOT the same as the 12 builtins — user only uses
  the 3 F-key remaps, confirmed). 14-button curated set (Esc/Tab/Ctrl/Alt/
  Win/C/V + ←/↑/↓/→/i3-Q/i3-D/i3-F) written directly, ~74 other default
  elements left as-is (already `HIDDEN:true` from the user's own earlier
  manual-drag attempts).
  **Real incident, fixed same session:** first attempt used 14 sequential
  `adb shell su -c sed -i` calls against the LIVE file while Diana was still
  running — raced with the app's own concurrent writes to the same file,
  corrupted it (15KB→43KB, duplicated/garbled entries). Fixed by
  force-stopping Diana first, rebuilding the full file in one local pass from
  a clean pre-edit backup, pushing as a single atomic write, restoring
  original `system:system` ownership + `660` perms + SELinux context
  (`u:object_r:system_app_data_file:s0`). **Lesson: never edit a live app's
  SharedPreferences file in place while that app's process is running —
  always force-stop first, always do the edit as one atomic write, always
  keep a pre-edit backup.**

**Not built this session, correctly de-scoped as future work (see next
entry):** the current IME-spacer replacement (`suppressImeSpacer`) still
requires a *separate, pre-shrunk mobile profile* — it doesn't make the live
stream itself resize dynamically when the on-screen keyboard toggles during
normal (non-mobile-profile) use. That's the next entry below.

## 2026-08-25 — Weekend-project idea: live in-place resolution switching
(replace the i3 spacer hack with an actually-resizing stream)

**Context:** the current host-side IME spacer (`cybersyn-hid-relay.py`, a
persistent Tk-window-turned-urxvt that i3 reflows around when the on-screen
keyboard shows) works but is, in the user's words, "hillbilly" — it doesn't
resize the actual video, just carves out dead space around it. Discussed
whether the stream's negotiated resolution could change live, in place, with
zero visible reconnect/blip, triggered by the same keyboard show/hide signal
already wired (`Game.java`'s WindowInsets IME-visibility listener → Cybersyn
FIFO → today drives the spacer; would instead/also drive this).

**Why a reconnect-based switch doesn't work for this specific use case:**
unlike the mobile-profile switch above (a rare, deliberate, once-per-trip
action where a brief reconnect is fine — and was already measured cheap: 2-14ms
host processing, single-digit ms network, per the 2026-08-16 session), a
keyboard-triggered resize needs to happen every single time the on-screen
keyboard toggles during normal use — potentially dozens of times a session.
A visible black-frame/reconnect blip on every keyboard toggle would be worse
UX than the current spacer, not better.

**Core technical approach (discussed, not yet spiked):**
1. **Host (`~/apollo-xrandr`, has its own `scope.md` entry — see there for
   the host-side plan):** VAAPI can't resize an existing encode context's
   coded dimensions in place, so two pre-warmed `VAContext`/surface sets are
   needed (one per resolution: full height, keyboard-shrunk height) —
   created once at Apollo startup, not per-switch. New splice mechanism
   needed in Apollo's `stream.cpp` encode/RTP-send loop: hot-swap which
   context is feeding the *same ongoing* video session, forcing an IDR/
   keyframe at the switch boundary. **This is the one genuinely unverified
   piece — Apollo's current architecture wasn't checked for whether it can
   support this kind of live source-swap without deeper restructuring. Spike
   this first**, before investing in client-side work, since if it doesn't
   fit cleanly the whole approach needs rethinking.
2. **Client (this repo):** relies on Android `MediaCodec`'s adaptive-playback
   capability — an in-band resolution change via a new SPS mid-stream,
   surfaced as `INFO_OUTPUT_FORMAT_CHANGED`, no decoder teardown, no Surface
   rebind. Long-established for H.264/HEVC. Whether the Tensor G5's AV1
   decoder path (`c2.google.av1.decoder`, the codec currently in daily use)
   supports it specifically is unconfirmed — **but this is a codec-choice
   knob, not a feasibility gate**: H.264/HEVC/AV1 are all already fully
   supported end-to-end on both sides today, so worst case this feature uses
   HEVC instead of AV1, full stop, no architecture change needed.
3. **Client UI hook already exists, no new code needed for this part:**
   `StreamContainer.setDesiredAspectRatio()` (built for the top-align work
   above) already handles a `requestLayout()`-driven resize of the video
   rect within its container. `MediaCodecDecoderRenderer` just needs to
   detect the format-changed event and call it with the new dimensions.

**Open/unconfirmed (be honest, don't treat any of this as decided):**
- Apollo `stream.cpp`'s actual amenability to a live context-swap — not
  checked, this is the real spike.
- Whether the client needs an explicit pre-signal for an incoming resolution
  change, or can rely purely on detecting the new SPS.
- Continuous resource cost of holding two live VAAPI encode + VKMS capture
  pipelines simultaneously for the *entire* normal desktop session (not just
  a bounded "trip mode" window) — bigger commitment than the mobile-profile
  case above.

**Not started.** This is a scoping discussion only, captured before any
implementation begins, per the standing append-only-scope-doc rule.

## 2026-08-26 — Full touch/gesture support for Artemis (client side): fix
`AnchorDragGestureRecognizer` stealing multi-finger touch in Multi touch mode

**Context:** companion entry to `~/apollo-xrandr/scope.md`'s matching
2026-08-26 entry (host-side half + the full narrative: started from a single
ask, "pinch to resize," but scoped up into general extensible touch/gesture
support after discussion, not one hardcoded gesture). Read that entry for
the host-side architecture (stock libinput tap-to-click for 2-finger-tap
right-click, plus an in-process libinput-linked gesture engine for
pinch/swipe/rotate/hold, dispatched to i3 actions).

**Bug found this session:** `AnchorDragGestureRecognizer`'s "anchor anywhere
outside the top-left corner zone" branch (→ `LEFT_CLICK_DRAG`/
`RIGHT_CLICK_DRAG`) fires for *any* two-finger touch that matches "finger 1
held ~200ms+, finger 2 lands nearby" — which is indistinguishable from the
start of a real pinch or two-finger scroll. Confirmed live consequence: in
**Multi touch** mode (`enableMultiTouchScreen && !touchscreenTrackpad`,
where `trySendTouchEvent()` should relay real per-finger touch straight to
the host), every two-finger gesture gets hijacked into a click-drag before
it ever reaches `trySendTouchEvent()` — the host never sees real multi-touch
data at all. The corner-anchored `WINDOW_MOVE` case is unaffected (a
deliberate 120dp-corner grab isn't something a normal pinch/scroll would
land on).

**Decision (2026-08-26):** in native touchscreen mode specifically, the
anchor-drag recognizer should only claim the corner-anchored `WINDOW_MOVE`
case — never the anywhere-else click-drag, since two-finger touches
everywhere else need to reach `trySendTouchEvent()` untouched for the host
gesture engine (or any host app's own multi-touch handling) to see them.
Trackpad/normal-mouse-mode behavior is unchanged (click-drag anywhere still
makes sense there — there's no competing raw-touch consumer in those modes).
A doc-comment describing this exception was added to
`AnchorDragGestureRecognizer.java` already; the actual gating logic (a
`Host.isNativeTouchscreenModeActive()` check, backed by
`prefConfig.enableMultiTouchScreen && !prefConfig.touchscreenTrackpad`, same
predicate `Game.java`'s own `trySendTouchEvent` gate already uses) is **not
yet implemented**.

**Also noted, no client change needed:** Diana's "Trackpad" mouse mode
(`touchscreenTrackpad`, mouse-emulation, `TrackpadContext.java`) and
apollo-xrandr's `inputtino::Trackpad` device (host-side, libinput-gesture-
capable) share a name but are unrelated — the former never calls
`sendTouchEvent()` at all, so none of this host-side work receives anything
unless the user has Diana's mouse mode set to **Multi touch** specifically.

**Not started** (beyond the doc comment). Scoping discussion only, captured
before implementation begins, per the standing append-only-scope-doc rule.

## 2026-08-29 — Client-side gating fix implemented

The `Host.isNativeTouchscreenModeActive()` gating described above is now
implemented: `AnchorDragGestureRecognizer.Host` gained the method, the
recognizer's `ACTION_POINTER_DOWN` case returns `false` (declines the
gesture) when `!anchorInCorner && host.isNativeTouchscreenModeActive()`,
and `Game.java` implements it as
`prefConfig.enableMultiTouchScreen && !prefConfig.touchscreenTrackpad` --
same predicate `trySendTouchEvent`'s own gate already uses. Corner-anchored
`WINDOW_MOVE` is untouched in every mode. Compiles clean
(`compileRootDebugJavaWithJavac`). Not yet installed/live-tested on device.

This was the explicit dependency named in `~/apollo-xrandr/scope.md`'s
matching 2026-08-26 entry, item 4 of Stage 1 ("until
`AnchorDragGestureRecognizer` stops hijacking two-finger touches, no real
multi-finger data reaches this pipeline") -- unblocks that host-side work.

## 2026-08-30 — Pixel bar removal + gesture-driven kiosk/PiP menu, scoping

Started as "the Pixel i3 bar setup is awkward, redo it" and evolved twice
during discussion into a different, larger shape. Recording the final
decision plus the two rejected intermediate ones, since both were real
alternatives actually discussed, not just discarded first drafts.

**Rejected shape 1:** collapse the two-row i3bar (10 touch buttons split
across two `bar {}` blocks on `Virtual-2-3`, workspace_buttons duplicated
on both as a workaround for non-deterministic edge-stacking -- see
[[project_pixel_i3_mobile_bar]]) into one row by hiding 6 of the buttons
behind a single rofi "MENU" launcher. Superseded before any code was
written -- see shape 2.

**Rejected shape 2:** keep the bar removed, but open the merged menu via a
host-side libinput gesture (pinch/hold) through apollo-xrandr's Stage 2
in-process dispatch table (`~/apollo-xrandr/scope.md`, "Stage 2 -- real
gesture engine, extensible", not yet built). Superseded once the user
pointed out OwnDroid/Dhizuku kiosk mode already existed as a half-finished
prior project and was the better fit -- see decision below. Stage 2 itself
is NOT abandoned; it stays a separate, real future TODO for its original
purpose (e.g. pinch-to-resize), untouched by this work.

**Decision (final):** remove i3bar from `Virtual-2-3` entirely -- full
Pixel screen, no docked bar, no bar-edge-clipping problem to solve at all.
Menu access + Home-button lockdown instead go through kiosk mode, which
the user had partially built before getting ROM control and stopped using
because exiting it cleanly wasn't wireable at the time. That's no longer
true (own platform-signed crDroid, root, arbitrary key remap), so the plan
is to finish it:

- **Kiosk engage/disengage:** `com.rosan.dhizuku` is already live Device
  Owner (org-owned flag true, confirmed via `adb dumpsys device_policy`
  2026-06-13 snapshot in `pixel-ui-stack-publish-2026-06-13/docs/
  DEVICE_OWNER_POLICY.md`), OwnDroid (`com.bintianqi.owndroid`) is the
  policy UI on top. `~/.config/cybersyn/rules/kiosk-artemis.yaml` already
  does real Home suppression (`cmd statusbar send-disable-flag home
  recents statusbar-expansion notification-peek quick-settings`, not just
  immersive window flags) plus a governor tweak, gated on `app_foreground`
  for Diana. **Confirmed dead code, not just stale**: `app_foreground` is
  not a trigger type Cybersyn's engine implements anywhere (`grep` across
  `~/builds/crossplatform/Cybersyn/app/src/main` for `app_foreground`/
  `APP_FOREGROUND` returns nothing) -- this file predates `cybersynctl`
  entirely and was never actually appliable, not merely pointed at the
  stale pre-rename package id (`com.limelight.root.noirdebug` vs. the real
  `com.termux.diana.root.noir`). Needs a real rewrite in the schema
  `cybersynctl apply` actually consumes (tasks + profiles + `EVENT`
  context, `event: external_trigger`) -- same proven shape as
  `examples/quicktap-sidebar.yaml`.
- **Power button -> exit kiosk:** goes through Cybersyn's existing evdev
  key-hijack layer (`KeyTriggerConfig.kt`, the same proven path as
  `vol_down_double`/`vol_up_long`), as a new named trigger. This is a
  deliberate, scoped exception to the standing rule in
  [[project_cybersyn_key_hijack]] ("Power is never consumed", there to
  preserve long-press-power and the power+vol-down screenshot chord) --
  the exception must be gated on kiosk-profile-active state so Power stays
  untouched everywhere else.
- **Home-gesture attempt -> minimize Diana to PiP:** does NOT go through
  Cybersyn/evdev at all -- gesture-nav's Home swipe is a compositor-level
  touch reveal, not a hardware keycode, so evdev never sees it. Catches
  client-side in `Game.java`'s `onSystemUiVisibilityChange`, specifically
  the `else if ((visibility & HIDE_NAVIGATION) == 0)` branch (~line 4221)
  -- this already fires today on exactly a bottom-edge nav-reveal attempt
  (distinct from the sibling `if` branch, which fires on status-bar/
  notification-shade reveals instead) and currently just re-hides the bar
  after 2s with no other effect. Add a direct
  `enterPictureInPictureMode()` call there. No new IPC needed for this
  half since it's fully in-process.
- Menu content itself (the old two-bar button set + workspace controls)
  still needs a real host, most likely a floating/scratchpad rofi window
  toggled from wherever the user ends up wanting it -- not decided where
  that trigger lives yet, deprioritized behind the kiosk/PiP mechanics.

**Known real unknown, not yet live-tested:** whether `cmd statusbar
send-disable-flag home` (SystemUI-level) and Diana's own
`onSystemUiVisibilityChange` client-side hook coexist as expected --
i.e., whether the nav-bar-reveal event Diana listens for still fires once
Home is disabled at the SystemUI level, or whether the flag suppresses the
reveal animation/callback entirely. Needs a live check before relying on
it, not a guessable fact.

**Not started.** Scoping discussion only, captured before implementation
begins, per the standing append-only-scope-doc rule.

**2026-08-30 follow-up — split off:** the Home/Back real-gesture-recognition
question grew into a full SystemUI/quickstep source patch (same category as
[[project_dockedpip_inset_docked_pip]], user explicitly invoked its proven
reliability as the reason to go this deep rather than settle for an
indirect workaround). Moved to its own project:
`~/builds/android/kiosk-gestures/scope.md` — read that file for the
Back-vs-Home mechanism findings and current decision; this file keeps only
the kiosk-engage/power-exit/PiP/menu-hosting pieces above.

## 2026-10-15 — Remove the phone→desktop volume mirror (publishOppoVolume)

**Decided with the user:** the phone must never set the PC volume. Diana
registered a `VOLUME_CHANGED_ACTION` receiver while streaming and, on every
phone STREAM_MUSIC change, published `cybersyn/hid/oppo_volume` (via the
Cybersyn FIFO) which `cybersyn-hid-relay.py` applied with `pactl
set-sink-volume ee_processed_sink`. User found it annoying that adjusting
the phone moved the PC volume. Removed from `Game.java`: the receiver
registration, `musicVolumeReceiver`, `publishOppoVolume()`,
`lastPublishedOppoVolumePercent` and the unregister call. The comrade-side
handler in `cybersyn-hid-relay.py` is left in place (inert without a sender).
This supersedes the volume-mirror part of Cybersyn's 2026-08-24 "Oppo/EasyEffects
volume mirror" entry; that entry stays as history. Companion change in
Cybersyn: in Artemis the volume keys are now hijacked (vol-down gyro, vol-up ALL).

## 2026-10-15 — Gyro mouse + "ALL" live in Diana (volume keys while streaming)

**Decided with the user:** while a stream is connected, Diana consumes the
volume keys itself (`Game.onKeyDown/onKeyUp` → `handleStreamVolumeKey`), so
they never change the phone volume and no Cybersyn hijack/accessibility
service is involved:

- **vol-down held → gyro mouse CURSOR** (user chose the cursor, not the shader
  camera, as the target). New `GyroMouse.java`: `TYPE_GAME_ROTATION_VECTOR` at
  SENSOR_DELAY_GAME on its own thread, same angle maths and feel as
  `cybersyn-hid-relay.py`'s pointer path (yaw + roll, 2500 px/rad each, X and Y
  inverted as the relay runs with `--invert-y --vertical-axis roll`), re-baselined
  on every press, sub-pixel remainder carried, 300 px/step clamp. Output goes
  through the stream's own mouse path (`conn.sendMouseMove`, or
  `sendAbsoluteMouseMoveAsPosition` in absolute mode) — no MQTT. Stops on key-up,
  `onPause`, `onDestroy` so it can never stay latched.
- **vol-up → ALL**: `publishCybersynFifo("cybersyn/comrade/action",
  "script:i3-gather-here")` (relay script wraps `i3-gather-workspaces-current-output.sh`).
- Keys are only taken when `connected && conn != null`; before the stream is up
  they stay Android's.
- **Not live-tested by feel** (the sensor/axis signs are copied from the relay, not
  re-derived): sign or gain may need a tweak after first real use.
- Companion: Cybersyn's gyro mode, `GyroStreamer` and Artemis detection were removed
  (Cybersyn scope.md, same date). The shader-camera gyro path in the relay still
  exists but nothing on the phone feeds it now.

## 2026-10-28 -- stream control notification (custom layout, crDroid island pill) + shade on second pull

**User asks:**
- In kiosk the notification shade may come down on a SECOND pull (first swipe = the immersive bars
  peek); Home swipes stay blocked. Done in `engageKiosk()`: `statusbar-expansion` dropped from the
  `send-disable-flag` list; home, recents, notification-peek, quick-settings stay disabled.
  (The live kiosk is Diana's own `engageKiosk()`; Dhizuku is device owner but no lock-task apps are set.)
- A Diana notification with a CUSTOM layout, also shown in the crDroid island pill (the user will
  turn off the battery/other ongoing items so the pill holds just the control panels). Buttons:
  on-screen controller toggle, special keys toggle, performance overlay toggle, disconnect, host
  keyboard spacer toggle, upload clipboard, fetch clipboard, rotate screen ("upload/fetch keyboard"
  in the user's words = the menu's Upload/Fetch Clipboard).
- User: "wait before building" (until the notification is in) -> build + install once, together.

**Plan (Claude):** island recipe as ShaderEditor's v119 control notification
(reference_crdroid_island_custom_panels): ONGOING + a progress value -> promoted into the pill; the
expanded pill renders the notification's custom RemoteViews. 8 buttons, toggles show their state.
Posted while a stream runs, removed when it ends. Buttons = PendingIntent broadcasts into Game's
existing kiosk receiver (one new action + a command extra), calling the same methods the in-stream
menu calls. "Disconnect" = the real `disconnect()` (ends the stream), NOT the menu's
`minimizeKioskToPip()` -- to confirm with the user.
- 2026-10-28 (user): "Disconnect did put me in PiP, and Quit Session ends the stream" -> the panel's
  Disconnect = `minimizeKioskToPip()`, exactly like the menu's Disconnect (NOT `disconnect()`).

## 2026-11-14 — "Video to phone" button (user: "a shortcut that does the whole dance")
- Stream-control notification row 3: one wide toggle. On: server_cmd "Pixel: Video Landscape" (comrade
  ~/bin/stream-video-landscape on: landscape head + playing video window moved onto it fullscreen), force landscape,
  relaunch with EXTRA_PIP_ON_CONNECT + EXTRA_VIDEO_MODE -> connectionStarted enters the docked PiP (800 ms). Already
  landscape = no reconnect, just the host command + PiP. Off: "Pixel: Video Back", portrait, no PiP.
- rotateScreen() now goes through rotateTo(toLandscape, cmd, pipAfter, video). Installed temporarily via
  blazer-sysapp-update (not promoted to the ROM ledger).

## 2026-11-14 (cont.) — redesigned to ATTACH to the Dell Landscape Apollo stream, comrade drives the fullscreen

User redirected the whole-dance idea: don't tear down / restart the Pixel stream. Instead the phone JOINS the
existing "Apollo Dell Landscape" instance (uuid a59864fb-…, supports multiple concurrent viewers) and only the
desktop-side fullscreen + the phone-side PiP are automated.

- **Entry points (phone):** (1) long-press the Diana icon → "Video to phone" shortcut (VideoToPhoneActivity,
  NoDisplay); (2) a client-side tile **"▶ Video to phone"** injected into the Dell Landscape app list
  (AppView.VIDEO_TILE_ID, shown only for DELL_LANDSCAPE_UUID) → Game.startVideoMode; (3) the in-stream
  row-3 notification button. All call `Game.startVideoMode()` → rotate to landscape (USER_ROTATION 90),
  relaunch into the Dell Landscape "Desktop" app with EXTRA_VIDEO_START.
- **comrade does the work on join (user: "make the amd do the work when the pixel joins"):**
  `~/bin/dell-pixel-watch` (systemd user unit `dell-pixel-watch.service`) polls the instance web API
  `/api/clients/list` every 2 s; when the client named **"Pixel Diana"** flips connected it runs
  `~/bin/stream-video-landscape dell-on` (move the PLAYING video window onto the Dell landscape head
  Virtual-4-1 + YouTube/i3 fullscreen), and `dell-off` when it leaves. No phone→comrade command needed.
  Apollo web UI is a **cookie login** (`/api/login`, comrade/1312), NOT basic auth — see homelab memory
  reference_apollo_instance_pairing. The phone-side relay `script:video-to-dell on/off` still fires too
  (harmless/idempotent).
- **Auto-PiP on ANY Dell join (user: "drop me into pip after like 5 sec so the decoder has set"):**
  connectionStarted schedules `minimizeKioskToPip()` 5 s (DELL_PIP_SETTLE_MS) after connect when the host
  UUID is DELL_LANDSCAPE_UUID or DELL_PORTRAIT_UUID — ONE-SHOT on connect only, never on a
  fullscreen/stash/unfullscreen transition. The EXTRA_VIDEO_START path also releases the orientation lock
  after the PiP so the phone returns to portrait while the PiP keeps the landscape picture.
- Game is singleTask → a plain startActivity hits the OLD instance; startVideoMode uses `pendingRelaunch`
  (started from onDestroy, NEW_TASK, +300 ms) + a 250 ms disconnect so the relaunch lands on a fresh task.
- The old v1 Pixel-output path (`stream-video-landscape on/off` + server_cmds "Pixel: Video Landscape/Back")
  is kept but superseded by the dell-on/dell-off path.
- Installed via blazer-sysapp-update (temporary, not promoted to the ROM ledger).

## 2026-11-14 (cont.) — force the phone to landscape when joining the Dell Landscape host
User: "we need to force landscape for the dell on the pixel side". The home launcher is portrait-locked, so system
auto-rotate never flipped Diana into the landscape Dell stream. onCreate now, when the connecting host is
DELL_LANDSCAPE_UUID, sets currentOrientation = LANDSCAPE and `setRequestedOrientation(USER_LANDSCAPE)` — an
activity-level request that overrides the user rotation lock. Independent of the EXTRA_VIDEO_START path (which also
sets USER_ROTATION 90 system-wide); the 5 s auto-PiP and the return-to-portrait after PiP are unaffected.

## 2026-11-14 (cont.) — black-screen fix: match res + orientation + codec to the shared Dell output
Joining the Dell Landscape instance black-screened the Pixel (and flickered the Dell monitor, which is itself a
Moonlight client — comintern, i5-9500 Coffee Lake / UHD 630). Three mismatches, all keyed on DELL_LANDSCAPE_UUID in
Game.onCreate:
- **Resolution:** the phone requested its native portrait 1280x2856, resizing the shared 1920x1080 output (Dell
  flicker) and leaving the host override and the phone's decoder disagreeing. Fix: `prefConfig.width/height = 1920/1080`.
- **Orientation/invert:** the phone starts portrait, so autoInvertVideoResolution inverted the decoder to 1080x1920
  while the host sent 1920x1080 landscape -> black. Fix: force `currentOrientation = LANDSCAPE` before the portrait
  check so there's no invert (plus the setRequestedOrientation(USER_LANDSCAPE) force added earlier).
- **Codec:** `video_format=forceav1` + HDR made the host encode AV1 10-bit; the Pixel black-screened on it and the
  Coffee Lake Dell has NO AV1 hw decode (vainfo: HEVC Main/Main10, H264, VP9 only — AV1 absent). Fix: drop the AV1 +
  H265_MAIN10 bits from supportedVideoFormats for this host so the host picks HEVC 8-bit (hw-decodable on both;
  confirmed `hevc_vaapi` 8-bit in the instance log). Per-client, so the comrade portrait stream keeps AV1.
Host side: Pixel Diana client pinned `display_mode = 1920x1080x60` and granted perm 118693632 on the dell-landscape
instance only (reference_apollo_instance_pairing). Verified working by the user ("Bingo").

## 2026-11-27 — kiosk loosened: only Home + Recents blocked (QS and heads-up back)

User: "It should basically only block the home gesture and the back gestures... so the overlay works and I also
can use my quick settings." Back was already fine (never suppressed by kiosk: `onBackPressed()` ->
`switchWorkspace()` via `enableBackMenu`), so the only change is the disable-flag list in `engageKiosk()`:

```
cmd statusbar send-disable-flag home recents
```

`quick-settings` and `notification-peek` were dropped (they had been there since the 2026-08-30 kiosk work).
`statusbar-expansion` was already removed 2026-10-28. Verified live over a comrade Desktop stream: the shade opens
and the full QS tile grid renders + works; the Diana stream-control notification still posts in the shade. Home and
Recents stay blocked by these two flags, by `policy_control immersive.full=com.termux.diana.root.noir` plus the
crDroid quickstep kiosk patch, and by `PowerHomeRelayTrigger`.

Note: the kiosk command list cannot hide another app's overlay window (`TYPE_APPLICATION_OVERLAY` always draws above
activities), so this change did not address the edge-dock flicker; that turned out to be a Lawnchair-side bug
(trigger bursts from Columbus quick-tap + stacked EdgeDock windows) and is recorded in
`~/homelab/docs-consolidated/60-pixel-blazer.md` (2026-11-27 block).

Installed as a temporary `/data` overlay with `blazer-sysapp-update install com.termux.diana.root.noir
app/build/outputs/apk/root/release/app-root-arm64-v8a-release.apk` on 2026-11-27 09:21:15. **Not promoted** — the
APPS_MANIFEST row still points at the 2026-11-04 build (229e0f96), so a future OTA would ship the old kiosk flags
unless this is promoted first.

## 2026-12-24 — stream size follows comrade's wallpaper shader (PixelStreamSize, v58 / 20.2.7)
Owner: "can't we just adjust the stream to fit the shader that runs it" -> "patch diana then pls". Apollo encodes at
the size the CLIENT announces (rtsp.cpp clientViewportWd/Ht); the per-client `display_mode` override only sets the
host head, so Diana itself must ask for the size. `PixelStreamSize` (new, `com.limelight`): in `Game.onCreate`, only for
the comrade Pixel instance (`PIXEL_HOST_UUID` = Apollo uniqueid EDEDD80A-...), GET
`http://<host>:8791/pixel-stream-size` -> "WxHxFPS" (comrade `pixel-stream-size.service`, written by
`~/bin/pixel-stream-fit`), on a worker thread waited <= 800 ms; valid answer -> prefConfig.width/height (landscape
order, the auto-invert makes it portrait; fps stays Diana's own); any failure -> the saved setting, logged
`PixelStreamSize: no answer in N ms, keeping saved ...`. Dell hosts untouched. Unit test `PixelStreamSizeTest` (7: both
sizes, bad / 404 / refused / silent server cut at the limit). Gradle: versionCode 58, `dex { useLegacyPackaging = false }`
(classes.dex stored); .so stay compressed on purpose (root manifest extractNativeLibs=true for libevdev_reader).
No in-session auto-reconnect: after a size change the owner reconnects (his call: "a quick tap").

## 2026-12-25 22:19 v60: input buffer for big key frames (the April fix was lost)

Diana crashed four times (22:11-22:14) with `Decode unit length 2322688 too large for input buffer 2097152` while
the desktop showed a fine-grain wallpaper (spoken_needles.mp) at 60 Mbps. The same crash was fixed on 2026-04-07
(old overview: `KEY_MAX_INPUT_SIZE` forced to at least 3000000), but that patch was only ever local: it is in no
commit and not in the stash, and the current source did not set the key at all. v60 sets
`MediaFormat.KEY_MAX_INPUT_SIZE` to 8 MiB (`MAX_INPUT_BYTES` in `MediaCodecDecoderRenderer.java`), committed this
time. Installed with `blazer-sysapp-update install`. Open: owner's confirmation over a running stream with that
wallpaper (look for `max-input-size=8388608` in Diana's "Configured format" log line); not yet staged for the OTA.

## 2026-12-25 22:31 v61: the real cause of the input buffer crash, and the fix that holds

v60's `KEY_MAX_INPUT_SIZE` did NOT hold: the owner's next crash log showed Configured `max-input-size=8388608` but
Input `max-input-size=2097152`. The phone's AV1 decoder (c2.google.av1.decoder) ignores the key and sizes its input
buffer from the MAX picture size: width * height * 3 / 4, at least 2 MiB (2764800 at 2560x1440 in April; 2097152 at
2410x1080). The buffer shrank on 2026-12-24, when the phone stream began to follow the shader canvas
(`pixel-stream-fit`, 1080x2410 for small canvases); at the old full size it was about 2.74 MB and a 2.3 MB key
frame fitted. v61 declares `KEY_MAX_WIDTH` / `KEY_MAX_HEIGHT` of at least 3840 x 2160 (`MAX_PICTURE_W/H`).
Measured on the phone at 22:31 over a running stream, 2410x1080 AV1: Input format `max-input-size=6266880`.
Stream quality, size and bitrate untouched. Not yet staged for the OTA.
