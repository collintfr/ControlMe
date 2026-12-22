# AGENTS.md

This is the only guide for AI agents in this repo. **Never create a `CLAUDE.md`** or any other agent guide file. Put new guidance here.

## What ControlMe is
ControlMe is an Android app that helps you use your phone less. It has banned apps, controlled apps with optional rules, daily limits, a "take a breath" wait, break reminders, sleep lockdown, overrides you earn, a step-down plan, widgets, and an updater that checks GitHub Releases.

## Write in plain language
Follow the federal plain language guidelines (https://www.plainlanguage.gov/guidelines/). This applies to **all** text: UI strings, notices, errors, docs, commit messages, and messages to the user.

- Write for the reader. Call them "you."
- Put the most important point first.
- Use active voice. Say who does what: "ControlMe blocks the app," not "The app is blocked."
- Keep sentences short. Aim for under 20 words. Keep paragraphs to one idea.
- Use common, everyday words. Use "use," not "utilize." Use "start," not "initiate."
- Avoid jargon and acronyms. If you need one, explain it the first time.
- Use "must" for requirements. Don't use "shall."
- Use lists and headings to make text easy to scan.
- Use numbers and times people know: "1h 30m," "10:00 PM."
- Don't blame or scold the user. State the fact and the next step: "You've used your 1h on YouTube. It opens again at 12:00 AM."

All user-facing strings live in `core/src/main/kotlin/app/controlme/core/Copy.kt`. Change wording there.

## Architecture: functional core, imperative shell
- `:core` is pure Kotlin. It has **no Android imports, no I/O, no system clock, and no randomness without a seed**. Time comes in through events. Every rule lives here.
- The heart of the core is `step(config, state, event) -> Decision(state, effects)`.
- `:app` is the shell. It turns Android signals into `Event`s, runs `Effect`s, stores state, and draws the UI. Keep logic out of it. If you're writing an `if` about a rule in `:app`, move that logic to `:core`.

## Tests
1. **Property tests first** (Kotest `property`, in `core/src/test/.../property`). Write a rule that must hold for any input, then let the generators find the edge cases.
2. **Scenario tests second** (`core/src/test/.../scenarios`). Each one is a user story told with the `story { }` DSL. Keep `docs/scenarios.md` in sync with them.
3. **Unit tests only when needed**, for fixed sample data like a saved GitHub release JSON.
4. Shell tests (Robolectric, in `app/src/test`) only cover event mapping and storage, plus the screen pictures.

## Commands
- Core tests: `./gradlew :core:test`
- App tests: `./gradlew :app:testDebugUnitTest`
- Debug APK: `./gradlew :app:assembleDebug` (output: `app/build/outputs/apk/debug/app-debug.apk`)
- Mockups: `python3 tools/mockups/gen.py docs/mockups`
- Screen pictures: `./gradlew :app:testDebugUnitTest` also draws each screen to `app/build/screens/`. Compare them with `docs/mockups/` after UI changes.

Run commands inside `nix develop`. The flake (`flake.nix`) gives you JDK 21 and the Android SDK, and writes `local.properties`. Add new build tools to the flake, not to your machine. Without Nix, set `sdk.dir` in `local.properties` (this file isn't committed). The cloud environment's setup script installs the SDK at `/opt/android-sdk`.

## Design
The SVGs in `docs/mockups/` set the look. Use the theme in `app/src/main/kotlin/app/controlme/ui/theme/`. Use dark first, Material 3, and the accent color `#8EA2FF`. Show real app icons in the app.
