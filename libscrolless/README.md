# libscrolless

This module finds short-video feeds inside other apps, and closes or covers them. ControlMe uses it to block parts of apps.

The code comes from [Scrolless](https://github.com/duartebarbosadev/scrolless), commit `f04999a`, by duartebarbosadev and contributors. It is under the GNU GPL, version 3 or later. See `LICENSE` at the top of this repo.

## What it covers
| App | Part | How it closes |
|---|---|---|
| Instagram, Instagram Lite | Reels, and Stories in Instagram | Goes back |
| YouTube, YouTube Kids, ReVanced, Morphe | Shorts | Goes back |
| TikTok, TikTok Lite | Videos | Covers the video, so your inbox still works |
| Facebook, Facebook Lite | Reels and Stories | Goes back |
| Snapchat | Spotlight and Stories | Goes back |

## How to use it
Make a `ScreenWatcher` in your accessibility service, and send it every accessibility event. It tells you which feed is on screen. You answer with `allow` or `block`. The library holds no rules about limits or times.

## What changed from Scrolless
- Files keep their names and packages, so you can compare them with Scrolless when it updates. Each changed file says what changed at the top.
- `ScreenWatcher` replaces Scrolless's accessibility service.
- The library reports Stories and videos sent in messages. ControlMe's core decides what to do with them.
- The limits, times, and intervals moved to `core/`, in `Feeds.kt`.

When an app update breaks a feed, first check if Scrolless has a fix. The view names are in `BlockableApp.kt`.
