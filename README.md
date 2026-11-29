# FlexInsight

[![CI](https://img.shields.io/github/actions/workflow/status/jdluu/FlexInsight/ci.yml?style=for-the-badge&label=CI&logo=githubactions)](https://github.com/jdluu/FlexInsight/actions/workflows/ci.yml)
![Android](https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)

You log your training in [Hevy](https://www.hevyapp.com/); FlexInsight helps you understand it.
It reads your Hevy history onto your phone and adds deeper analysis and visualization
(progression, personal records, volume by muscle group, recovery, a weekly plan) plus a private
AI coach that runs on the device on supported phones. It is independent and unofficial, and is
**not affiliated with, endorsed by, or sponsored by Hevy**.

<img src="screenshots/dashboard.png" alt="FlexInsight dashboard with readiness, last session and weekly volume" width="250" /> <img src="screenshots/planner.png" alt="Planner with weekly goal progress" width="250" /> <img src="screenshots/profile.png" alt="Settings showing a connected Hevy account and Health Connect" width="250" />

## Features

- **Dashboard:** readiness, the last session's volume and duration, weekly volume against your
  goal, training load and four-week muscle focus.
- **History:** every synced session with filters, per-exercise progress, personal records,
  session-to-session comparison and a 13-week consistency grid.
- **Recovery:** a recovery estimate per muscle group from recent volume, with a soreness and
  mood check-in, plus Health Connect sleep and heart rate when you allow it.
- **Planner:** a weekly goal and day plan, and on supported phones a coach-drafted routine you
  can preview and save to Hevy.
- **Plate rack and rest timer:** kg or lb plate loading for any bar and plate set, a warm-up
  ramp, and a rest timer that stays visible while you move around the app.
- **On-device coach:** chat grounded in your Hevy data through Gemini Nano. Runs only on phones
  that support it (Pixel 9 and later, and some other recent flagships).
- **Home-screen widget** and System, Light and Dark themes.

FlexInsight never writes your workouts. The only thing it can send to Hevy is a routine the
coach drafted, after you preview it and tap **Save to Hevy**.

Setup uses a Hevy developer API key because Hevy has no sign-in for third-party apps, which is
why FlexInsight is distributed through GitHub rather than the Play Store.

## Install

Requires **Android 8.0 (API 26) or newer** and a [Hevy Pro](https://www.hevyapp.com/) account
with a developer API key (Hevy → Settings → Developer).

[![Get it on Obtainium](https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png)](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2Fjdluu%2FFlexInsight)

Install with [Obtainium](https://github.com/ImranR98/Obtainium) for automatic updates, or
download an APK from [Releases](https://github.com/jdluu/FlexInsight/releases). Releases are
pre-1.0 (`0.y.z`), so the database schema is not yet stable and an update may require a reinstall.

## Privacy

There is no FlexInsight account or server. Your API key is stored encrypted on the phone and
sent only to `api.hevyapp.com`. Synced workouts, Health Connect readings and coach chats stay on
the device. The app requests network access for Hevy and, only if you enable it, Health Connect
read access for sleep, heart rate, steps, active calories and exercise sessions, plus optional
write access to add your completed strength sessions.

## Build

Requires JDK 21 and the Android SDK.

```bash
./gradlew assembleDebug        # debug APK
scripts/verify.sh --all        # unit tests, lint, debug APK
```

See [AGENTS.md](AGENTS.md) for repository conventions and CI checks, [PRODUCT.md](PRODUCT.md) for
what the app is for, and [DESIGN.md](DESIGN.md) for the visual system.

## License

[MIT](LICENSE)
