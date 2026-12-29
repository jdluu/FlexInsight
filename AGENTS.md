# AGENTS.md

Runtime instructions for coding agents in this repository. Run every command from the
repository root. Keep this file under 150 lines: it loads into every session, so add
instructions, not prose.

## The loop every change follows

1. Branch from `main`: `feat/`, `fix/`, `perf/`, `refactor/`, `docs/`, `chore/`, `test/`.
2. Commit atomically on that branch.
3. Open the PR. Its title is the line that appears in the release notes, so it states what
   someone using the app gains. `.github/PULL_REQUEST_TEMPLATE.md` asks the same question.
4. Let every check pass, squash-merge, delete the branch.

`main` is protected: `Lint`, `Unit tests` and `Build APK` are required, force-push and deletion
are refused. Those job names live in `.github/workflows/ci.yml`; renaming one means updating
branch protection in the same change.
`dependency-submission.yml` reports the release runtime classpath on each push to `main`;
Dependabot alerts cover Gradle libraries only through it.

## Commands

Toolchain: JDK 21, Gradle wrapper 9.9.4, AGP 9.5.3 (built-in Kotlin), Kotlin 2.5.0, KSP 2.3.16,
compile SDK 37.1 (Compose 1.13 and Navigation 2.10 require it), target SDK 36, min SDK 26. The SDK resolves from `ANDROID_HOME` or the gitignored
`local.properties`.

```bash
scripts/verify.sh --all        # the gate: unit tests, lint, debug APK, whitespace guard
scripts/verify.sh --tests      # testDebugUnitTest in every module
scripts/verify.sh --lint       # lintDebug in every module
scripts/verify.sh --assemble   # :app:assembleDebug

./gradlew :core:domain:testDebugUnitTest --tests "*VolumeCalculatorTest"   # one class
./gradlew :core:domain:testDebugUnitTest --tests "*VolumeCalculatorTest.divides*"
./gradlew connectedDebugAndroidTest   # instrumented; needs a device (pin with ANDROID_SERIAL)
./gradlew :app:assembleRelease        # R8-minified; signed only when the properties below exist
./gradlew installDebug
```

Release signing reads `FLEXINSIGHT_STORE_FILE`, `FLEXINSIGHT_STORE_PASSWORD`,
`FLEXINSIGHT_KEY_ALIAS` and `FLEXINSIGHT_KEY_PASSWORD` from `~/.gradle/gradle.properties`, never
the repository. FlexInsight has its own key; never sign it with another app's keystore.

## Boundaries

Always do:

- Run `scripts/verify.sh --all` before calling a change done, and paste the real output.
- Add a JVM test for every new or changed piece of logic. There is no coverage threshold.
- Put new stat math in `core/domain/.../domain/calc/` as pure input→output functions.
- Inject dispatchers through `DispatcherProvider`; never hardcode `Dispatchers.IO`/`Default`.
- Cross repository and API boundaries with `core.errors.Result` / `ApiError` and
  `ErrorHandler.handleError(throwable)`.
- Log through `core.logger.AppLogger`, never `android.util.Log`. Never log the API key, a
  request header, or a health record.
- Check a visible change on a device at font scale 1.3, in light and dark.

Ask first:

- Adding or upgrading a dependency. AGP, Gradle, Kotlin, KSP and Compose are a coupled set.
- Any Room change: bump `FlexDatabase.version`, add `Migration(n, n + 1)`, commit the KSP-generated
  schema JSON in `core/data/schemas/`. Renaming a persisted key or column is the same class of change.
- Changing `applicationId`, `versionCode`, signing, `minSdk`/`targetSdk`, or ProGuard rules in
  `app/proguard-rules.pro` / `core/data/consumer-rules.pro`.
- A new Android permission, Health Connect data type, or network host.
- Writing anything new to Hevy. The app is read-only toward Hevy except `POST /v1/routines`.
- Publishing a release or changing repository settings. Pushing a branch and opening its PR is
  the normal workflow, not a request.

Never do:

- Commit to `main` or force-push any branch.
- Commit credentials, keystores, real Hevy API keys, `local.properties`, APKs or build output.
  Test keys belong in fakes only.
- Edit anything under `build/`, `.gradle/`, `.idea/`, or generated Hilt/Room/KSP output.
- Let a test reach the network, Health Connect, or AICore. Tests run offline and deterministically.
- Rename or move `data.model.**` / `data.api.**` without updating `core/data/consumer-rules.pro`;
  R8 then strips the `@Serializable` Hevy DTOs and release builds break at runtime.
- Add a `docs/` tree, a changelog, or planning documents. The four root files are the
  documentation; `.impeccable/` working material stays local.
- Name agent identities, model names, providers or session details in commits, PRs, code or docs.

## Releases

Tagging `vX.Y.Z` runs `.github/workflows/release.yml`: it checks the tag against `versionName`
and that `versionCode` went up, builds and signs the release APK, verifies the signature, and runs
`gh release create --generate-notes`. The notes are the merged PR titles since the previous tag,
each linked. There is no changelog file. Releases are pre-1.0 (`0.y.z`): the Room schema is not
yet stable. Bump `versionCode` and `versionName` in `app/build.gradle.kts` in a `chore: release`
PR, merge it, then tag that commit.

## Project structure

```text
core/common/   errors/ (Result, ApiError, ErrorHandler), dispatchers/, logger/, network/;
               testFixtures/ holds TestApplication
core/domain/   pure Kotlin, no android.*/androidx.*: calc/, usecase/, model/, repository/ ports,
               preferences/, sync/, cache/ ports, ai/ (FlexAIClient, AiPrompt, AiInstructions,
               PromptBuilder, InsightPrompts), health/; testFixtures/ holds DomainTestFakes,
               FakeAiClient and FakeUserPreferencesRepository
core/data/     Room (local/), Retrofit (api/), DTOs (model/), repository/*Impl, mapper/, sync/,
               ai/ (GeminiNanoClient), health/, preferences/, cache/, di/, schemas/
app/           FlexInsightApplication, MainActivity, Compose ui/ (screens, viewmodel, theme,
               navigation, timer), Glance widget/
scripts/       verify.sh, the gate CI runs
```

Dependencies point `:app → :core:domain ← :core:data`, with `:core:common` shared. `:app` code
never imports `com.jdluu.flexinsight.data.*`; it reaches data only through domain ports that
`core/data/.../di/` binds. Sync runs `BackgroundSyncWorker → SyncCoordinator → HevySyncSource →
SyncManager`. AI runs `FlexAIClient → GeminiNanoClient → ML Kit GenAI Prompt API`, on-device only.
Callers send an `AiPrompt` (task, cacheable training-data `context`, turns); prompt text lives in
pure, tested `PromptBuilder` / `InsightPrompts`, never in view models. Plans use `@Generable`
structured output (R8 keeps those classes). Test on a Pixel 9+; others only reach debug AI stubs.

## Hevy API

Base URL `https://api.hevyapp.com`, `api-key` header, requires Hevy Pro. `data/api/FlexApiService.kt`
binds 10 endpoints, all GET except `POST /v1/routines`: `workouts`, `workouts/count`,
`workouts/{id}`, `workouts/events`, `exercise_templates`, `exercise_history/{exerciseTemplateId}`,
`routines` (GET, POST), `routines/{id}`, `routine_folders`. List endpoints page with `page` and
`pageSize`, and a `pageSize` over the cap returns HTTP 400. Measured caps: 10 for `workouts`,
`workouts/events`, `routines` and `routine_folders`; 100 for `exercise_templates`. List and event
responses already carry full workouts, so sync never needs `workouts/{id}` per item.
Shapes that differ from intuition: templates carry `primary_muscle_group` (mapped in
`HevyMuscleGroups`), folders arrive under `routine_folders`, `exercise_history` is one row per set
newest first, `routines/{id}` wraps its body in `routine`, and sets carry no PR flag (records are
derived after each sync by `PersonalRecordCalculator.recordSetIds`). Check a new DTO against a live GET.

## Code style

Official Kotlin style, 4-space indent; match surrounding code and do not reformat untouched files.
ViewModels are `@HiltViewModel` with `@Inject constructor` and expose one immutable `UiState`
through `MutableStateFlow` + `asStateFlow()`. Use cases are single-responsibility classes with
`suspend operator fun invoke()`. DI bindings live in `di/*Module.kt`; constructor injection
everywhere else. User-facing text lives in `strings.xml`.

## Testing

- JUnit4, Robolectric (`@Config(sdk = [28], application = TestApplication::class)` for anything
  touching DataStore or encrypted prefs), kotlinx-coroutines-test, Turbine.
- ViewModel tests take `@get:Rule val mainDispatcher = MainDispatcherRule()` (`app/src/test/.../testing/`)
  and build view models through `mainDispatcher.track(...)`; never call `Dispatchers.setMain` by hand.
  Other classes get `TestDispatcherProvider` from `:core:common` `testFixtures`.
- Prefer fakes over MockK: domain fakes in `:core:domain` `testFixtures`, ViewModel fakes in
  `app/src/test/.../fakes/VmTestFakes.kt`, sync fakes in `core/data/src/test/.../sync/SyncTestFakes.kt`.
- Instrumented tests use `androidx.test`; `MigrationTestHelper` reads the committed schema JSON.

## Git

Conventional Commits, lowercase, imperative, subject under 72 characters, no emoji:
`fix(sync): request routines within Hevy's page size`.
