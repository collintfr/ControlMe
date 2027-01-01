# ControlMe

**WARNING: THIS SOFTWARE IS PROVIDED AS IS WITH NO WARRANTY. IT REQUESTS AND UTILIZES ADMINISTRATIVE PRIVILEGES. THIS APP HAS NOT RECEIVED A SECURITY AUDIT. ALL USAGE AND MODIFICATIONS ARE AT YOUR OWN RISK.** 

ControlMe helps you use your phone less. Unlike Android's Digital Wellbeing, it is hard to get around, but it still lets you override a limit when you really need to.

## What it does
- **Setup walkthrough:** The first time you open ControlMe, it walks you through each step. It sorts your apps into groups, like Social, Video, and Games, and suggests limits from your last 7 days of use. To sort an app, ControlMe looks at what the app can do (like play music, take payments, or open web links), its name, and its category. If no group is a clear match, the app stays out of every group.
- **Sort one by one:** In setup, or whenever you install a new app, ControlMe shows each app on its own so you can pick its group or make a new one.
- **Start over:** Settings can reset everything and open setup again. Like any looser change, it waits unless you're in the grace period.
- **App groups:** Give a whole group one set of rules. Each group's limit can be shared by all its apps, or apply to each app. An app's own rules replace its group's rules.
- **Today's use:** See your top apps or top groups. Apps you set to Not counted stay hidden until you tick a box.
- **Trends:** See your use by day or by week, next to the limit you had then. ControlMe compares your last 7 days with the week before and shows which apps changed most.
- **Banned apps:** ControlMe blocks them and asks you to uninstall them.
- **Controlled apps:** For each app, you choose any of these rules: a daily limit, a wait before opening, allowed times, a limit on opens per day, or an override for every open.
- **Parts of apps:** Block Shorts, Reels, TikTok videos, Spotlight, or Stories, and keep the rest of the app. You can also set a daily limit, a few minutes in every hour, or times when a feed is closed. One set of rules can cover every feed together. An app update can break this until ControlMe catches up.
- **Websites:** Set rules for a website, like reddit.com, or for a whole category: adult, social media, or gambling. Use the same rules as apps, or put a website in a group so it shares a limit with its app. ControlMe covers the page and leaves the address bar free.
  - ControlMe reads your browser's address bar. It doesn't use a VPN, so Tailscale, Proton VPN, and others keep working. It keeps only the names of websites you set rules for.
  - The Websites tab shows which of your browsers work. If ControlMe can't read a browser, the browser still opens, and ControlMe tells you.
  - It can't see websites that open inside other apps, or web apps you install to your home screen. Sound can keep playing under the cover.
  - The category lists come from [HaGeZi's DNS blocklists](https://github.com/hagezi/dns-blocklists) (GPLv3). A copy ships with the app. ControlMe downloads new ones each week, but only for categories you use.
- **Daily total:** One limit for all the apps that count. You choose which apps don't count.
- **Essential apps:** They always open, even during lockdown or when your total runs out. Their time still counts, so your total shows all your phone time.
- **System apps:** ControlMe finds the apps your phone needs, like your home screen, keyboard, phone app, and VPN. It never blocks or counts them. You can see the list in Settings, but you can't change it.
- **Take a breath:** Wait a few seconds before a controlled app opens.
- **Break reminders:** A nudge after you've used an app for a set time.
- **Sleep lockdown:** On a schedule, only essential apps open.
- **Overrides:** Earn more time by writing a 150-word reason, stopping a slider on a number, or tapping numbers in order. You get 2 weekly banks: one to open apps, and one to change rules.
- **Emergency:** One button turns off every limit and block for 24 hours, or the time you choose. You can use it once. To get it back, you must spend an app override. ControlMe records your time during an emergency, but it doesn't count.
- **Step-down plan:** ControlMe lowers your limits a little each week. You choose how: by a percent, by a fixed number of minutes (with a finish date if you like), or matched to how much you used last week. See [what the research says](docs/step-down-research.md).
- **Rules you loosen wait** to start. You choose the wait, from 15 minutes to 24 hours. Rules you tighten start right away. For 24 hours after setup, every change starts right away, unless you turn that grace period off.
- **Its own time:** Changing the phone's clock doesn't shorten a wait, start a new day, or end a lockdown. If you pick a new time zone by hand, it waits like a looser rule. When your phone changes its own clock or time zone, ControlMe follows right away.
- **New apps:** For 24 hours after you install an app for the first time, you can change its rules right away. Lists in Android Settings that show the new app aren't guarded, so you can give it permissions. ControlMe's own page stays guarded.
- **Apps that open other apps:** When an app opens a browser, Android Settings, a file app, or a file picker, the time counts on the app you started from. ControlMe never blocks Android's own file picker. If you open the browser from your home screen, its time counts on the browser.
- **Widgets:** A 1 x 1 ring with your time left, and a 2 x 2 widget with the ring and a list of today's apps that scrolls. When you pass your limit, the ring turns red and shows how far over you are. You can resize both.
- **Your colors:** On Android 12 and newer, the app and widgets use your phone's system colors (Material You).
- **Updater:** ControlMe checks this repo's GitHub Releases.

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
3. Run the tests: `./gradlew :core:test :libscrolless:testDebugUnitTest :app:testDebugUnitTest`
4. Build a debug APK: `./gradlew :app:assembleDebug`. You'll find it at `app/build/outputs/apk/debug/app-debug.apk`.

`nix develop` writes `local.properties` for you, so Gradle can find the SDK.

Without Nix, you need JDK 21 and the Android SDK (platform 35 and build-tools 35.0.0). Create `local.properties` with one line: `sdk.dir=/path/to/android-sdk`.

The app tests also draw each screen to `app/build/screens/`.

## Make a release
Releases happen on their own. When you push to `main`, semantic-release reads the commit messages since the last release and picks the next version:

| Commit starts with | Example | Next version |
|---|---|---|
| `fix:` | `fix: stop the breather from showing twice` | 1.4.2 → 1.4.3 |
| `feat:` | `feat: add app groups` | 1.4.2 → 1.5.0 |
| `feat!:`, or a `BREAKING CHANGE:` footer | `feat!: replace overrides with credits` | 1.4.2 → 2.0.0 |
| `docs:`, `test:`, `ci:`, `chore:`, `refactor:`, `build:` | `docs: fix a typo` | No release |

AGENTS.md has the full rules. Each release has 2 files:
- `controlme-1.2.3.apk`
- `controlme-1.2.3.apk.sha256`, which the updater uses to check the download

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

## How the code is built
- `core/` holds every rule. It is plain Kotlin with no Android code, so tests run fast.
- `libscrolless/` finds video feeds inside other apps. Its code comes from Scrolless.
- `app/` is the Android app. It passes events to the core and carries out what the core decides.
- `docs/mockups/` has the screen designs, and `docs/scenarios.md` has the user stories that the tests check.

See `AGENTS.md` for the rules on writing code and text in this repo.

## License
ControlMe is free software under the [GNU General Public License, version 3](LICENSE). You can use, change, and share it. If you share a changed version, you must share its source code under the same license.

The code that finds video feeds comes from [Scrolless](https://github.com/duartebarbosadev/scrolless). See [libscrolless/README.md](libscrolless/README.md).
