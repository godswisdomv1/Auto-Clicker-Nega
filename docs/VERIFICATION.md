# Verification matrix

What each feature has actually been tested with, as of the V1 work that followed commit 80258ea. "Green" in CI means the build compiles and
the unit tests pass. It does not mean a feature works. Evidence levels, strongest last:

- **None**: written, never run.
- **Unit**: JVM unit tests on its logic.
- **Emulator**: driven on an Android 14 emulator. "Shown" means a screen appeared. "Read back" means saved contents
  were compared field by field against what was entered.
- **Phone**: proven on the owner's phone.

Nothing below has Phone evidence apart from the Detection lab's one-time matcher and rate numbers.

| Feature | Unit | Emulator | Phone | Gaps |
| --- | --- | --- | --- | --- |
| Script codec, validator, bundle, planners | Yes | Fixtures only | None | Contract fixtures not yet run against Studio (not built) |
| Vision matcher (NCC, colour, stabiliser) | Yes (synthetic frames) | Lab match, repeat test | Match speed and rate probe, one run | Detection accuracy on real apps (T1 to T3) |
| Condition evaluator, scheduler, counters | Yes (fake frames) | None | None | Never run against a real screen |
| Simple runner, run session, Start in X | Yes (fake clock) | One scripted tap | None | Loops, timer, pause, cancel, screen-off, service loss on the real service |
| Smart runner (event runner) | Yes (fake frames) | None | None | Never matched a real screen and tapped |
| Accessibility service, gestures, capture | None | Tap over Settings, capture, crop | Panel, capture, lab | No unit tests; vendor behaviour |
| Floating panel, markers, HUD | None | Shown, Start/add tap | Opened | No unit tests |
| Crop overlay | None | Drag and confirm | None | |
| Onboarding, Home | Logic only | Shown | Shown | Dark mode, large fonts, rotation |
| Simple editor | Logic | Add steps, save, read back (step types, tap coordinates, wait) | None | Typing into step fields; editing a saved Simple script; delete and undo on a Simple script |
| Smart editor | Logic | Read back: new Smart script (2 timers, AND, Stop). Imported script with all 6 condition kinds and 7 action kinds opened, renamed, event moved up, saved, and read back with every condition, action, counter, template reference and run setting unchanged. Delete and undo read back. | None | Adding each condition and action kind through the editor forms (they were imported, not built in the UI); the AND/OR toggle; the 3-condition limit; image, colour, number, counter forms |
| Quick Scenario wizard | Logic | Text scenario only, read back (typed text, language, tap at match) | None | Image and tap-every scenarios, Run now |
| Record mode | Classifier | One tap and one swipe replayed over Settings | None | Fidelity (T6), Record to editor, no unit tests of the layer |
| Import (file, paste), export | Importer, exporter | Paste import read back (tap at 10, 20); import of the all-kinds fixture read back; share sheet shown | None | File picker, .nega round trip, private-pictures warning dialog |
| Detection lab (debug) | Stats | Full run | One run | Repeat test on a still screen |
| Settings, Help, About, Paywall | None | None | None | Not built (B15) |
| OCR and language packs | Text core only | None | None | Not built (B16) |
| Run gate, ads, consent, billing | None | None | None | Not built (B17) |
| Localization (10 languages) | None | None | None | Not built (B18) |
| Dark mode, 200% font, RTL, TalkBack | Contrast test only | None | None | Not looked at yet |
| Release build (R8, signing) | None | Compiles | None | Never built or run |

## Rules from here

1. A batch is not "done" until its row says what was tested and what was not.
2. Saved scripts are verified by reading the stored JSON back and comparing fields, not by checking that text appears.
3. `main` is described by this file. If this file and a report disagree, this file is right.

## Checks that prove the checks

The emulator driver verifies saved scripts by pulling them out of the app and comparing fields. Sixteen control
tests feed those comparisons deliberately wrong data (a wrong wait, a wrong coordinate, a wrong operator, a missing
language) and require each to be caught. All sixteen pass, locally and on the emulator. The driver also dismisses a
system "isn't responding" dialog, because one boot flake made an entire run invalid.
