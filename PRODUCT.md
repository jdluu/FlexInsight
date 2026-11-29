# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Two audiences, in an order that resolves design tradeoffs:

1. **The maintainer, training seriously.** FlexInsight is built first for one lifter who logs
   every session in Hevy and wants to understand the training afterwards: what moved, what
   stalled, what is under-trained, and whether recovery supports the next session. When a
   decision serves this person's real workflow, it wins.
2. **Other Hevy Pro lifters who sideload it.** They have a Hevy Pro account and a developer API
   key, and install from GitHub releases. Nothing should require knowing how the app was built,
   but features are not added only to broaden appeal.

Both already log every workout in Hevy. FlexInsight never asks them to log, edit or track a
session anywhere else.

## Product Purpose

FlexInsight is an independent Android companion to Hevy. Hevy is where the lifter logs and
tracks training; FlexInsight reads that history into an on-device database and provides two
things Hevy does not:

1. **Deeper analysis and visualization:** progression and personal records, volume by muscle
   group and week, routine-to-routine comparison, a recovery estimate and a weekly plan.
2. **Private AI coaching on eligible phones:** a Gemini Nano coach that runs on the device and
   is grounded in the lifter's own history.

Supporting extras are Health Connect context, a home-screen widget, and a plate calculator with
rest timer. The gym-floor tools overlap with what Hevy offers during logging, so they stay
secondary and are candidates for removal.

Success means that after a session the lifter opens FlexInsight and understands, in under a
minute, how that session compares to the ones before it and what to adjust next.

## Positioning

Hevy records the training; FlexInsight explains it. The claim a neighbouring app could not
truthfully copy is the combination: analysis and visualization built directly on the lifter's
own Hevy history, computed and stored on the phone with no FlexInsight account or server, and
coaching from a model that runs on the device.

## Operating Context

- Single maintainer, open-source repository (`jdluu/FlexInsight`), MIT licensed.
- Distribution is sideloaded: Obtainium from GitHub releases, or a manual APK. There is no
  Play Store listing on purpose: Hevy offers no OAuth, so setup means pasting a developer API
  key, which suits enthusiasts but not the general public. Revisit only if Hevy adds OAuth.
- Releases are pre-1.0 (`0.y.z`) because the Room schema is not stable.
- Phones only, Android 8.0 (API 26) and newer. Tablets, foldables and Wear OS are out of scope.
- Main use is after a session, at home or in the gym; secondary use is between sets.
- Gym reception is unreliable, so everything already synced must work offline.
- Development and checks happen on a Pixel over ADB. Gemini Nano needs a Pixel 9 or later (or
  another supported phone); other devices only see the AI surfaces through debug stubs.
- No analytics or crash reporting is collected, so decisions are argued from the maintainer's
  use, device inspection and heuristics, never from usage data.

## Capabilities and Constraints

Capabilities in the app today:

- Hevy sync: workouts, workout count and change events, exercise templates, per-exercise
  history, routines and routine folders, in the background through WorkManager.
- Analysis: dashboard, history with filters and session comparison, personal records, history
  analysis, muscle-group volume, training load, recovery score with soreness and mood check-in.
- Planning: weekly goal and day plan; saving an AI-drafted routine to Hevy.
- Plate calculator (kg and lb, configurable bar and plates, warm-up ramp) and a rest timer that
  stays visible across screens.
- On-device AI coach through the ML Kit GenAI Prompt API (Gemini Nano via AICore).
- Optional Health Connect reads (sleep, heart rate, steps, active calories, exercise sessions)
  and an optional write of completed strength sessions.
- Glance home-screen widget; System, Light and Dark themes.

Constraints that bind future work:

- **Read-only toward Hevy.** Lifters enter and edit workouts in Hevy, so FlexInsight never
  writes workouts. The one write is `POST /v1/routines`, for a routine the on-device AI drafted:
  the lifter previews it in full and confirms before it is pushed, and only with view-only mode
  turned off.
- The Hevy API key is stored encrypted on the device and sent only to `api.hevyapp.com`.
- AI runs only on the device. There is no cloud model fallback.
- Material Design 3 governs structure and interaction; the brand expresses through theming.
- New dependencies, Room schema changes and new permissions need agreement first.

Open, not yet decided or not yet working:

- Health Connect permission requests currently fail on Android 14 and later because the app
  declares no permissions-rationale screen.
- ML Kit includes Google's usage-reporting component; whether and what it sends must be
  confirmed before the app claims that nothing leaves the device.

## Brand Commitments

- Name: FlexInsight.
- Independent and unofficial: not affiliated with, endorsed by or sponsored by Hevy. Say so
  wherever Hevy is named prominently.
- Voice: plain, specific, coach-like without hype. No exclamation marks, no guilt, no
  cleverness in errors or empty states.
- `DESIGN.md` is the visual contract and is binding on new work.

## Evidence on Hand

- App screenshots in `screenshots/` (they go stale when the UI changes).
- The maintainer's own Hevy history, used for device checks.
- Absent and never to be fabricated: user counts, install numbers, ratings, testimonials,
  press, performance benchmarks, or claims of medical or scientific validity for the recovery
  and readiness scores.

## Product Principles

1. **Analysis first.** The app exists to explain finished training. Post-workout review leads;
   gym-floor tools support it and never crowd it out.
2. **Say the true state.** Every number comes from real synced data. Missing data reads as
   missing, never as a neutral or perfect score. Loading, stale, offline, empty and unsupported
   states are designed, not implied by a blank or a default.
3. **Inform, never nag.** Training history is shown as fact. No streaks, no broken-chain
   warnings, no pressure to keep a number alive. A weekly goal is plain progress the lifter set.
4. **Nothing leaves the phone that does not have to.** Workout and health data stay on the
   device; the only network peer is Hevy. AI that is labelled AI is a model; rules are not
   called AI.
5. **Never surprise the Hevy account.** The only write is an AI-drafted routine the lifter has
   previewed and confirmed. Workouts are never written.

## Accessibility & Inclusion

- WCAG 2.1 AA contrast in light and dark: 4.5:1 for body text, 3:1 for large text and UI parts.
- Text in sp through `MaterialTheme.typography`; layouts reflow at font scale 1.3 and above
  rather than clipping or wrapping numbers apart from their units.
- 48dp minimum touch targets with 8dp between adjacent targets.
- Meaning never rides on color alone: recovery, readiness and status pair color with a label,
  number or icon. Charts and heatmaps have text equivalents for screen readers.
- Honor reduced motion and the system animation scale.
