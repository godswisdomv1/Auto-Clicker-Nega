# Verification matrix

What each feature has actually been tested with, as of the V1 work that followed commit 80258ea. "Green" in CI means the build compiles and
the unit tests pass. It does not mean a feature works. Evidence levels, strongest last:

- **None**: written, never run.
- **Unit**: JVM unit tests on its logic.
- **Emulator**: driven on an Android 14 emulator. "Shown" means a screen appeared. "Read back" means saved contents
  were compared field by field against what was entered.
- **Phone**: proven on the owner's phone.

Nothing below has Phone evidence apart from the Detection lab's one-time matcher and rate numbers.

| Feature | Unit / JVM UI | Emulator | Phone | Still open |
| --- | --- | --- | --- | --- |
| Script logic, bundle, planners | Yes | Import, export, malformed input | None | Studio fixtures (not built) |
| Vision matcher | Synthetic frames | Image runs, priority and cooldown | Speed and rate, one run | Accuracy on real apps (T1 to T3) |
| Engine and both runners | Yes | Run behaviours, Smart priority, cooldown, counter, timer | None | Number and text conditions (B16) |
| Service, gestures, capture | Partly | Taps, swipe, curve, multi-finger, secure screen | Panel and lab, old build | Vendor behaviour; gesture refusals |
| Floating panel, crop | Geometry, message timing | Add image target stores a script; crop | Old build | |
| Home, Onboarding | Yes, four looks | Yes, including delete undo | Old build | |
| Simple and Smart editors | Yes, four looks | Forms, read-back, duplicate, colour and area picked from the screen | None | |
| Quick Scenario wizard | Yes, four looks | All three scenarios | None | |
| Record mode | Classifier, replay | Tap and swipe recorded, saved, read back | None | T6 on a phone (RecordLab built) |
| Import and export | Yes | Paste, picker, bundle round trip | None | |
| Detection lab | Stats | Full run | One run, old build | No screen tests |
| Settings, Help, About, Paywall | None | None | None | Not built (B15) |
| OCR, ads and billing, languages | Text core only | None | None | Not built (B16 to B18) |
| Release build (R8, signing) | None | Compiles | None | Never run |

## Rules from here

1. A batch is not "done" until its row says what was tested and what was not.
2. Saved scripts are verified by reading the stored JSON back and comparing fields, not by checking that text appears.
3. `main` is described by this file. If this file and a report disagree, this file is right.

## Checks that prove the checks

The emulator driver verifies saved scripts by pulling them out of the app and comparing fields. Sixteen control
tests feed those comparisons deliberately wrong data (a wrong wait, a wrong coordinate, a wrong operator, a missing
language) and require each to be caught. All sixteen pass, locally and on the emulator. The driver also dismisses a
system "isn't responding" dialog, because one boot flake made an entire run invalid.

## Open items, kept in one list

Can be closed now:
1. Typing fault, cause not established: editor run 53082940164 stored "SiSimple edited" (363 passes, 45 failures).
   Not reproduced in 20 renames in a row (run 53204212877) or in the next full editor run (53205178481, 452 passes,
   0 failures, no typing mismatch). The driver now logs any mismatch. The app is unchanged.
2. Screen tests for the Detection lab.
3. The search-area picker component (RegionPicker) is unused; areas are drawn with the crop overlay instead.

Waiting for a later batch: number and text conditions on a real screen and the language pack sheet (B16); RTL and
TalkBack (B18).

Phone only: T1 to T6 and T8, real gesture refusals, vendor background kills, the memory-leak fix on a long run, and
secure screens in banking and DRM apps.

## Gaps found by reading the code against the blueprint, and closed (1 January 2027)

- Add image target on the panel dropped the picture. Now stores a script (run 52955121575).
- No way to duplicate a script, and the store would have copied it without its pictures (run 53028209433).
- No colour picking or area drawing from the screen (run 53078182937).
- Home's messages and delete undo could be scrolled out of sight (editor run 53038603600, 452 passes).
- After a screen pick the typed fields kept their old values (JVM screen test, fails without the fix).
- A run before the editor run above reported a Smart script missing after Undo. It did not recur; cause not established.

## RecordLab (1 January 2027)

Service run 53082924905 (79 passes, 0 failures): 20 gestures recorded, 20 reached the page while recording, 20 on
replay, worst position error 0 px, worst timing error 1 ms. Emulator figures only. It compares the replay with the
recording; it does not measure the delay of the pass-through while recording.

## After the first phone test (2 January 2027)

Fixed: a floating Capture button replaces the 5-second timer; blank picture targets are refused; the wizard shows
Running and Stop, and a lost service is not a run; touches are no longer swallowed while a replay settles; the T6
tool survives a missing gesture and sits below the status bar; the quick test checks its patch on a second frame.

Evidence: 897 tests; service run 53281527747 (83 passes, 0 failures); full run 53350032713 (464 passes, 2
failures, both "open lab" with Home scrolled down; test step changed afterwards and not rerun).

Open from the phone: one gesture missing on the T6 replay (cause unknown); touches made while a gesture is being
passed on are not recorded; the quick test scored 0 detections twice on the phone (cause unknown).

## Driver facts that affect how the emulator tests can be written

- Reading the screen suspends the accessibility service for a few seconds. While it is suspended, Home shows the
  taller "not running" status card, so every row sits lower than in the settled layout. The service-on tests
  therefore tap Home by position and wait for the service before any step that needs it.
- A drag that starts in the left screen-edge zone is a system Back gesture, so crop drags start clear of the edge.

## Defects the tests found in the app

- **Secure screens were not detected (found by run 48228862816, fixed in 6b22b6f).** The blueprint assumed the system
  returns an error for a protected window. On the emulator it does not: the window comes back as a black block with
  the system bars still drawn, so the frame was not one flat colour and the blank-frame check never fired. A
  condition that was negated ("tap when this is NOT on screen") passed on a secure screen and tapped blind. A frame
  in which at least 85% of the rows are pure black is now unreadable, so no condition is evaluated, the engine
  reports CaptureUnavailable(SecureScreen), and no tap is made. Trade-off: a screen that is almost entirely pure
  black (a true-black game loading screen with no content in 85% of its rows) is also treated as unreadable. This is
  measured on one emulator and a synthetic secure page only; real banking and DRM apps have not been tried.
- **Lesson about the rate test:** an earlier assertion that no gap may be under 200 ms contradicted the engine's
  start-to-start design, where a late tap is followed by an on-time one. The test now checks for no drift and no
  burst instead.

## Editor forms, built through the UI (run 48962516516: 207 passes, 0 failures)

One Smart event built only through the editor forms, saved, and read back from the app's storage: a Timer (2500 ms),
a Colour (300, 500, FF8800) and a Counter (c1 < 5) condition, "Any of these" stored as OR, the event named "Forms
event", and the four actions tap (100, 200), wait 700, counter add 2 and stop, in that order. The operator toggle is
absent with one condition and appears with two. The disabled fourth "Add a condition" opens nothing, and the limit
text "An event holds at most 3 conditions." is shown. Five failures in the earlier run (48928477221) were all driver
faults, confirmed from screenshots: the toggle was tapped before it existed, the limit was checked while the sheet
was still closing and then before scrolling it into view, and adb `input text` dropped everything after a space. No
app defect was found.

## Simple script edit, reorder, delete and undo (run 48967279205: 240 passes, 0 failures)

A three-step Simple script (tap 540,1200; wait 1000; tap 300,400) was imported, opened from Home, renamed to "Simple
edited", its first tap changed to X=111 through the step form, and its third step moved up, then saved. Read back from
storage: one script under the new name and none under the old, step order tap, tap, wait, the edited tap at (111,
1200), the moved tap unchanged at (300, 400), the wait unchanged at 1000, and the run settings unchanged. Delete asked
for confirmation and removed the script from storage; Undo restored it with identical steps. The first attempt (run
48965898267) read back correctly too; its two failures were the driver waiting for the "Add a step" button, which is
below the visible area. Not covered: editing swipe, curve and multi-finger steps through their forms, and a Simple
script with more than one loop.

## Swipe, curve and multi-finger: forms, Repeat, and delivery (runs 49035060876 and 49035067611)

Forms (editor run, 288 passes, 0 failures): a Simple script was built through the editor with a swipe (From X 123, To Y
456), a curve (first point X 222, one point added, so four points) and a multi-finger step (Finger 1 From X 333, one
finger added, so three fingers), with Repeat stepped to 2. Read back from storage: steps swipe, curve, multi in that
order, every edited value stored, loops 2. Stepping Repeat down to "Forever" and saving stored loops 0, with the steps
unchanged.

Delivery (run-behaviour run, 62 passes, 0 failures): a swipe, a curve and a two-finger step were run against the debug
touch page, which now records each whole gesture. The swipe arrived from (200, 1800) to (800, 600) as one finger along a
path. The two-finger step had two fingers down at once, the second landing at its own start point. The curve started
and ended at its end points and reached x=896 towards its middle point at x=900.

Defect found and fixed: before the fix the curve reached only x=663. ShapePaths used each middle point as a control
point, so the finger followed a line that bent towards the placed points without passing through them, and the preview
markers drew the same wrong line. The curve is now a smooth path through every placed point (CurveGeometry), with five
unit tests (546 tests in total, 0 failures).

Still not covered: swipe, curve and multi-finger on a real phone (T6 and real-app behaviour), more than three fingers
(the product limit is three), and Repeat values above 2.

## Smart editor: text, number and image conditions, and swipe, curve and multi-finger actions (run 49083966360: 365 passes, 0 failures)

Built through the forms in a new Smart script, saved and read back from storage: an event named "Cond event" with
conditions timer, text and number, and actions swipe, curve and multi-finger. Text: "Collect", kind equals, match case
on. Number: compare >=, value 7, region left 11. Swipe: From X 123, To Y 456. Curve: four points, first X 222.
Multi-finger: three fingers, finger one From X 333.

The image condition was edited on an imported copy of the contract fixture: Match mode changed to Fast and "Not" turned
on through the form. Read back: mode fast, negate true, and the template, confidence and region unchanged, with the
other conditions and the template list identical to before. Two failures in the first attempt (run 49037774755) were
the driver not scrolling to the "Not" switch.

Not covered: the confidence slider and the search-area fields on the image form, picking a different saved image, the
text language sheet, colour and counter forms inside a second event, and every one of these on a real phone.

## The Blocked state (ten gestures in a row not delivered)

Finding, verified against the Android source: AccessibilityService.dispatchGesture returns false only when the service
connection is null. Otherwise it returns true and the outcome arrives later as completed or cancelled. Nega's
dispatcher counted only a false return (or a gesture that could not be described), so an app or the system refusing
injected gestures, which arrives as cancelled, never counted and the run never blocked. The blueprint's error table
says a cancelled gesture is a rejected one. Fixed: a cancelled gesture now counts toward the ten in a row, and a
completed one starts the count again. Two new unit tests cover ten cancelled gestures blocking the run, and nine
cancelled, one completed, then nine refused not blocking (548 tests, 0 failures). The existing test of ten refused
gestures is unchanged.

Not reproducible on the emulator, so there is no real-service test: positions outside the screen are clamped by the
planner, so a bad position cannot make the system refuse (run 49086847535: twelve taps at a negative position ran to
Done with no refusals); and touches injected with adb during 1.5 s swipes did not cancel them (run 49088053754: no
cancellations, run ended Done). Whether a real phone cancels gestures for a blocking app is therefore unknown, and an
app that silently ignores an injected tap still reports it as completed, which Nega cannot detect.

## Smart run on a real screen: priority, cooldown and counter (run 49198060025: 70 passes, 0 failures)

Three events that all pass on the same solid orange page, told apart by where they tap: "cnt" (priority 0, counter
c1 < 3, cooldown 300 ms, adds 1 to c1 after its tap), "hi" (priority 1, cooldown 2000 ms) and "lo" (priority 2, no
cooldown, listed first in the file). Taps received over 11 s, in order: CCC A BBBB A BBBB A BBBB A BBBB A BBBB A BBB.
The counter capped the top event at exactly three fires and it fired first. Priority 1 then beat priority 2 although
it was listed second. Priority 1 never fired twice within 2 s, every cooldown was filled by the lower priority, and the
lower priority never fired before the first priority-1 fire. This is the first time the event scheduler, cooldowns,
counters and colour condition have run together against real captured frames.

Not covered: priority and cooldown with image conditions, AND/OR across mixed kinds on a real screen, and a timer
condition that depends on "time since an event last fired".

## Import and export: bundle, malformed input, document picker (runs 49265767192: 421 passes; 49515703854: 30 passes)

Bundle (editor run): a real .nega bundle with a decodable 96x64 PNG was imported, stored once with its template
reference, and the picture on the device matched byte for byte (sha256sum on the device). Export from the editor showed
the "Share pictures from your screen?" warning, then wrote one .nega file. Pulled off the device, it held manifest.json,
script.json and templates/t1.png, the picture byte for byte the original, the manifest hash matching, and the script
equal to the stored one. Importing that exported file again gave a second copy with identical events and template list
and the picture intact.

Refused with nothing stored (each case checked that no script and no picture was added): a picture whose hash does not
match, a template that is not a PNG, a missing picture, an unexpected extra file, a path climbing out of the folder, a
bundle from a newer version, one picture over 2 MB unpacked, a script.json over 256 KB, a bundle unpacking past 16 MB, a
zip header followed by garbage, text that is not JSON, truncated JSON, JSON that is not a script, a blank file, JSON nested
40 levels, 501 steps, a script from a newer version, a number where the name goes, and an unknown step type. A unit test
also requires an empty, blank, one-byte and two-byte file to be refused (549 tests, 0 failures). A zero-length command-line
argument cannot be sent through adb, so the emulator case sends a blank line.

Document picker (picker-only run): three files pushed to Downloads were chosen through Android's own picker. A valid
script was stored once with its tap at (321, 654). A file holding only "this is not a script" showed "That file is not a
script this app can read." and stored nothing. A real .nega bundle imported, was stored once, and its picture matched the
expected hash. The picker offered the .nega file for selection.

Harness mistakes found on the way, all in the driver: the test started inside an editor, the Import row was below the
visible list, my tap landed on the picker's "Preview" button instead of the file, and a helper split an error message
into fake picture paths.

Not covered: the document picker on a real phone (Xiaomi has its own file manager), and a picked file larger than the
size cap.

Observation (item 16): the "Imported Pasted" banner from an earlier test was still on Home many minutes later. It has
an OK button, so it is dismissible, but it does not leave on its own.

## Editor items (run 49744032650: 114 passes, 0 failures)

Existing steps edited, imported Simple script with a swipe, a four-point curve and a three-finger step, Repeat on Forever:
swipe To X changed to 777 with the rest of the swipe unchanged; the curve form stopped at five points after two taps of
"Add a point" (a sixth refused), its first four points unchanged; the multi-finger form stayed at three fingers after a
tap of "Add a point" (a fourth refused); Repeat stepped up four times from Forever stored loops 4.

Image form (script with two saved images t1 and t2): choosing the second saved image stored template t2; dragging the
confidence slider past its right end stored 0.97 to 0.98 and past its left end stored 0.59 to 0.61; search area Left set
to 25 stored region [25, 1600, 1080, 2400] with the other three values unchanged and the image and area kept on a later
pass. A first attempt (run 49519537522) stored 0.63 for the bottom because my drag stopped 4 px inside the edge; dragging
past the edge reached the limit, so no app defect was found.

Colour and counters: a script with a counter added, renamed "Collected", started at 7, a second counter added and
removed stored exactly one counter with that name and start; two colour conditions stored with the edited one's
tolerance higher than the untouched one, Not on for the edited one only, and the hex #00FF00 stored.

Not covered: the colour sampler that picks a colour from the live screen, which needs the service on, the confidence
slider by keyboard or TalkBack, and these forms on a phone.

## Smart runs with image conditions, mixed logic and a timer since an event fired (run 49903598085: 86 passes, 0 failures)

The debug tap page now draws a fixed 96x64 grey pattern and reports where it sits on screen, and a RUN_SAVED debug
command runs a script from the library so the engine loads its stored template files. The template was imported inside
a real .nega bundle, so the whole path (bundle, stored picture, capture, matcher, evaluator, scheduler, dispatcher) ran.

Image priority and cooldown: two events with the same image condition, priority 1 (cooldown 2000, tap at the match,
listed second) and priority 2 (no cooldown, fixed tap). Taps over 10 s: A BBBB A BBBB A BBBB A BBB. Every tap at the
match landed on (448, 1160), the exact centre of the pattern: the page sits 128 px below the top of the screen, so the
pattern is at screen y 1128. Priority 1 fired first, never twice within 2 s, and the lower priority filled every
cooldown.

AND, OR and NOT across kinds, taps per event over 14 s: D 2, E 4, F 0, G 0, H 3, I 0, nothing elsewhere.
D = AND of image, colour present and counter < 2: exactly twice. E = OR of an absent colour and a present image: fires.
F = OR of an absent colour and an absent image: never. G = AND of a present image and an absent colour: never.
H = AND of an image and a negated absent colour: fires. I = AND of an image and a negated present colour: never.

Timer since an event last fired: a base event capped by a counter at three fires, then a second event whose condition is
"3 s or more since the base event last fired" capped at one. Taps: A A A B, the B 3.1 s after the third A.

First attempts and mistakes: the first run (49748133245) showed the right rhythm but 5 failures, all because I expected
the tap at (448, 1032); the page's 128 px offset puts the match at y=1160, which the engine hit exactly. The page now
reports its own offset and the test uses it.

Not covered: image matching at other scales and densities on a real device, a moving target, several images in one
event beyond t1 and t2, and all of this on a phone.

## Dark mode, 200% font, rotation, process death (run 50016752380: 115 passes, 0 failures)

Look: the built screens (Home, Home scrolled, Import sheet, Quick scenario wizard, Simple editor, step sheet, Smart editor,
event sheet, image form, image form scrolled, Detection lab) were captured in dark mode, at 200% font, and in both together.
For each, automatic checks require: no text box sticking out sideways, text keeping a contrast of at least 3 against what
is drawn behind it (measured from the screenshot, system clock excluded), and in dark mode a dark screen. All passed
(88 look checks). I also looked at Home and the wizard in dark mode myself: readable text, hairline borders, a light
status bar. Light mode at normal size was reviewed in earlier runs.

Rotation: a name typed in the Simple editor survived turning to landscape, the landscape layout is usable (Save stays
fixed at the bottom, the name shows in the title), and closing the sheet showed the editor with the name intact.
Defect found and fixed: an open step or event sheet closed when the phone rotated, because the editor kept which sheet is
open in plain remember. It now uses rememberSaveable (with a saver for the Smart sheet type, three unit tests, 552 tests
in total), and the step sheet stayed open through landscape and back.

Process death: the process was killed for real (kill -9, the check confirms the PID changed) while an unsaved name was
typed in the editor. The app restarted cleanly on Home with every saved script still listed, the unsaved name never
reached storage, and the stored script was intact (three steps).
Known limit, decision needed: the unsaved edit is gone and the editor is not reopened, because the editor draft and the
navigation stack live in memory only. The accessibility service keeps the app's process alive while it is on, so this
mostly happens when the service is off. Restoring a session would need the navigation stack and the draft script saved in
the system's saved state.

Harness mistakes on the way: my Home detection mistook the wizard for Home (the wizard title shares the words), the
contrast check misread text inside input fields and the system clock, a pending "Discard your changes?" dialog left the
process-death test in the wrong screen, and `am kill` did not kill a running process. None were app defects.

Not covered: screens not yet built (Settings, Help, About, Paywall: B15), RTL (B18), landscape for every screen, TalkBack,
and font scales other than 100% and 200%.

## Android-side logic pulled out and covered on the JVM (check 50218102535: 584 tests, 0 failures)

Plain Kotlin tests cannot create Android windows, so the real logic inside the Android-side classes was moved into
small classes with no Android imports, the classes now delegate to them, and the service-on emulator job was rerun after
each move (runs 50161968350 and 50218699890: 46 passes, 0 failures, including the crop tool, the image detect-and-tap
run and Record mode on a device).

CropSelection (15 tests): drawing a rectangle in any drag direction, the screen-edge clamp, moving without leaving the
screen or changing size, resizing from each corner with the opposite corner held still, a corner dragged past the
opposite one flipping the rectangle, a touch just outside a corner still counting as that corner, a touch outside
everything starting a new rectangle, the lift position counting, and a too-small rectangle not being reported.

StrokeReplayer (6 tests, virtual time): a recorded stroke is replayed once, touch is off for 150 ms before and after it,
strokes arriving during the replay are neither recorded nor replayed, a new one is recorded once it has ended,
cancelling stops a replay and frees the next stroke, an empty stroke changes nothing, and a full recording (500) stops
recording and replaying.

OverlayGeometry (11 tests): the crop area clamped to the captured picture (never outside it, never empty), where new
markers land and how long a swipe marker is, and the panel drag stopping at every edge.

Not covered by JVM tests: GestureDispatcher and GestureShapes build Android's GestureDescription, and the overlay
windows, panel view and marker view draw and attach to the window manager, so they are covered only by the emulator
runs. The Compose screens have no UI tests yet (item 5).

## Compose UI tests on the JVM (check 50454485174: 611 tests, 0 failures)

Added Robolectric 4.18.1, androidx.test core-ktx 1.7.0 and ext junit 1.3.0, and the Compose test libraries from the BOM,
all read from the official release pages on 18 December 2026. The tests run inside the existing unit-test step with the
simulated Android level pinned to 36, on a phone-sized screen, using the v2 Compose test rule (the v1 rule is deprecated).
Build settings: Android resources are included for unit tests, and one JVM flag is added for JDK 21.

DisclosureContentUiTest (6): the Play-required accessibility disclosure shows its title, explanation and both choices;
"Agree and continue" calls only the agree action and "Not now" only the decline action; nothing is called until the
person chooses; the same choices appear in dark mode; and the explanation text still says what the service does (taps and
swipes, captures the screen, never saved or sent, does not read the contents of other apps, can be turned off).

ComponentsUiTest (21): buttons (label, tap count, disabled ignores taps), the switch (state and the new value reported),
the stepper (range, step, format, disabled at its limits), the segmented control (selected option and selection),
the text field (label and typing), the confidence slider (set through screen-reader controls, clamped to 0.60 to 0.98,
reads its value aloud), the undo banner, the error view (with and without its actions), the ad slot (draws nothing until
visible), the dialog (confirm and dismiss are separate) and the sheet (only drawn while visible).

Control: I broke the app on purpose in two places (Agree button wired to the decline action, and the stepper allowed past
its minimum) and pushed it: exactly two tests failed, "agreeing calls only the agree action" and "a stepper cannot go
below its minimum or above its maximum", out of 611. I then reverted it (my first revert command was rejected silently
and I caught that from the unchanged files before pushing the second one).

Not covered: screens that take view models (Home, Onboarding, the editors, the wizard, the lab) are covered only by the
emulator runs; dark mode and large font for the components; and anything that needs a real device (haptics, the system
back gesture, window insets).

## Closing the gaps before moving main (check 51477782220 and later: 818 tests, 0 failures)

Import banner (item 16, decided: confirmations dismiss themselves). A confirmation ("Imported ...") now goes away after
five seconds; a failure, or a notice that asks the person to do something, stays until dismissed, and a newer message is
never cleared by an older timer. Six view-model tests (virtual time) cover it, and the picker run on the emulator
(50674484891, 31 passes) showed the real banner gone after six seconds.

Restoring an editor session after the OS ends the app (decided: yes). Two things are now kept in the system's saved
state: the list of open screens (RouteCodec, plain text, nothing restored until onboarding is done so the disclosure can
never be skipped) and the editor's unsaved script (DraftKeeper, dropped once it equals what is stored, not kept if over
300,000 characters). Tests: 7 for the route codec, 12 for the editor (a typed name is kept; a new editor built from that
saved state comes back with it, as an edit of the same stored script; kept again for a second kill; let go of after save,
discard or undoing the change; an unreadable or oversized value is ignored). On the emulator (run 51183346161: 129
passes, 0 failures): the process was killed for real (kill -9, PID confirmed changed) while an unsaved name was typed; the
editor reopened with the name, nothing was saved by itself, Save stored it as an edit of the same script (steps intact,
old name gone), Back went to Home, and a kill on Home came back to Home. The same came back after Android destroyed the
activity ("don't keep activities"). It took four tries to prove this, and the first three were harness mistakes: Android
only hands back saved state when the app is brought back like a launcher does it, and only if it was started like a
launcher started it.

Dark mode and large font in unit tests. The component tests run in four looks (normal, dark, 200% font, both), each look
class proving it really applies (dark background luminance, the font scale reaching the content), and touch targets of at
least 48 dp are measured in the density Compose really uses (buttons, stepper, switch, segmented control all pass).
Android scales large text on a curve, so 200% is about 1.6 times, not double.

Compose tests for screens that take view models, on in-memory ports (shared fakes): Home (9 tests: entries, empty state,
list, routes opened, run button starts the right script, service off and ready, paste import and its confirmation, a broken
paste stores nothing), Onboarding (5: welcome, disclosure before any settings link, agreeing is saved once, declining saves
nothing, ready state finishes) and the Simple editor (8: empty new script cannot be saved, adding a step, saving, a typed
name, a stored script opens clean, leaving with and without changes, keep editing, discard). Each runs again in dark mode,
at 200% font and both (815 tests then), with scrolling to a control that a larger font pushes off screen; all pass.
Control: I broke the app in two places (agreeing saved nothing; the run button started the wrong script) and exactly the
two matching tests failed out of 741; reverted, and I checked the files had changed back.

Not covered: Compose tests for the Smart editor, the Quick scenario wizard and the Detection lab screens; haptics, the
system back gesture and window insets (need a phone); and layout at font scales other than 100% and 200%.
