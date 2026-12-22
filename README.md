# ControlMe

**WARNING: THIS SOFTWARE IS PROVIDED AS IS WITH NO WARRANTY. IT REQUESTS AND UTILIZES ADMINISTRATIVE PRIVILEGES. THIS APP HAS NOT RECEIVED A SECURITY AUDIT. ALL USAGE AND MODIFICATIONS ARE AT YOUR OWN RISK.** 

ControlMe helps you use your phone less. Unlike Android's Digital Wellbeing, it is hard to get around, but it still lets you override a limit when you really need to.

## What it does
- **Setup walkthrough:** The first time you open ControlMe, it walks you through each step. It sorts your apps into groups, like Social, Video, and Games, and suggests limits from your last 7 days of use.
- **App groups:** Give a whole group one set of rules. Each group's limit can be shared by all its apps, or apply to each app. An app's own rules replace its group's rules.
- **Banned apps:** ControlMe blocks them and asks you to uninstall them.
- **Controlled apps:** For each app, you choose any of these rules: a daily limit, a wait before opening, allowed times, a limit on opens per day, or an override for every open.
- **Daily total:** One limit for all the apps that count. You choose which apps don't count.
- **Take a breath:** Wait a few seconds before a controlled app opens.
- **Break reminders:** A nudge after you've used an app for a set time.
- **Sleep lockdown:** On a schedule, only essential apps open.
- **Overrides:** Earn more time by writing a 150-word reason, stopping a slider on a number, or tapping numbers in order. You get a weekly budget.
- **Step-down plan:** ControlMe lowers your limits a little each week.
- **Rules you loosen wait** to start. You choose the wait, from 15 minutes to 24 hours. Rules you tighten start right away. For 24 hours after setup, every change starts right away, unless you turn that grace period off.
- **Widgets** and an **updater** that checks this repo's GitHub Releases.

## Install it
1. Download the latest `controlme-<version>.apk` from this repo's Releases page.
2. Open it on your phone and allow the install.
3. Open ControlMe and follow the setup steps. You must turn on Accessibility and device admin.

ControlMe checks for updates once a day. It can only see releases when this repo is public. Until then, Settings shows "Can't check for updates right now."

Updates only install over a release build. A debug build from CI has a different signature, so uninstall it before you install a release.

## Build it yourself
The easy way is Nix. The flake gives you JDK 21 and the Android SDK, so you don't install anything else.

1. Install Nix with flakes turned on.
2. Run `nix develop` in this folder. The first run downloads the SDK, which takes a few minutes.
3. Run the tests: `./gradlew :core:test :app:testDebugUnitTest`
4. Build a debug APK: `./gradlew :app:assembleDebug`. You'll find it at `app/build/outputs/apk/debug/app-debug.apk`.

`nix develop` writes `local.properties` for you, so Gradle can find the SDK.

Without Nix, you need JDK 21 and the Android SDK (platform 35 and build-tools 35.0.0). Create `local.properties` with one line: `sdk.dir=/path/to/android-sdk`.

The app tests also draw each screen to `app/build/screens/`.

## Make a release
The Release workflow runs when you push a tag like `v0.1.0`. It runs the tests, builds a signed APK, and publishes a GitHub release with 2 files:
- `controlme-0.1.0.apk`
- `controlme-0.1.0.apk.sha256`, which the updater uses to check the download

### Set up signing (once)
1. Make a signing key. Keep the file and passwords safe. If you lose them, phones can't update to new versions.
   ```
   keytool -genkeypair -keystore controlme.jks -alias controlme -keyalg RSA -keysize 4096 -validity 10000
   ```
2. In GitHub, go to **Settings → Secrets and variables → Actions** and add 4 repository secrets:
   - `KEYSTORE_BASE64`: the output of `base64 -w0 controlme.jks`
   - `KEYSTORE_PASSWORD`: the keystore password
   - `KEY_ALIAS`: `controlme`, or the alias you chose
   - `KEY_PASSWORD`: the key password

### Publish
```
git tag v0.1.0
git push origin v0.1.0
```
Each new tag must have a higher version than the last one. ControlMe never offers an older version.

## How the code is built
- `core/` holds every rule. It is plain Kotlin with no Android code, so tests run fast.
- `app/` is the Android app. It passes events to the core and carries out what the core decides.
- `docs/mockups/` has the screen designs, and `docs/scenarios.md` has the user stories that the tests check.

See `AGENTS.md` for the rules on writing code and text in this repo.
