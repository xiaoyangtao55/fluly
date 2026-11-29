# Fluly

**An Android launcher (HOME app) for smartwatches**, written in Kotlin with Jetpack Compose.

A watch home screen that aims to be usable every day: watch faces, app drawer, Smart Stack and
notification center live in one process, so gestures and transitions stay continuous instead of
bouncing between separate apps.

The repository also contains a second app, **Fluly Studio**, hosting the watch face creation
editor and an experimental AI agent; store browsing and installation live in the HOME app itself.
The control center has been removed; the music card stays on Smart Stack.

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![CI](https://github.com/xiaoyangtao55/fluly/actions/workflows/ci.yml/badge.svg)](https://github.com/xiaoyangtao55/fluly/actions/workflows/ci.yml)
![minSdk 27](https://img.shields.io/badge/minSdk-27-informational)
![Kotlin](https://img.shields.io/badge/Kotlin-2.3-7F52FF?logo=kotlin&logoColor=white)

Current version `2.4.0 (31)`. Beta: usable, still being polished.

中文文档见 [README.md](README.md)。

## Two apps

| | Fluly (HOME) | Fluly Studio |
|---|---|---|
| Package | `com.fluly.launcher` | `com.fluly.studio` |
| Role | Launcher, watch faces, notifications, store | Watch face editor, AI agent |
| Modules | `:app` (+ shared libraries) | `:studio` (+ `:agent`, `:watchface-editor`) |

The two apps install separately; HOME's settings can open Studio. Faces created in Studio are
imported through HOME's "import watch face" flow for now — a cross-app install contract is
planned for a later version.

## Features

- **Watch face home** — built-in digital clock face, image and video faces with
  automatic color extraction, plus scanning and switching of installed third-party faces.
- **Lock screen face** — keep showing the current face on the lock screen; on secure locks a
  full-screen-intent notification pulls up the face activity (with retries against ROMs that
  suppress the intent), on non-secure locks an overlay window is used; swipe up to dismiss the
  keyguard with the PIN prompt drawn over the face.
- **Watch face runtimes (interoperability)** — `.watch` (WatchMaker-compatible) with Lua scripts
  executed inside a Fluly-owned whitelist sandbox, and JB watch faces. XML and zip parsing
  disables DTDs and external entities. Static layers are baked and bucketed by tag to reduce
  frame drops on complex faces.
- **App drawer** — honeycomb and list layouts, ADW icon pack support, fisheye and "time warp"
  animations, palette derived from the current watch face.
- **Smart Stack** — quick app slots, aggregated notification previews, battery and step count.
- **Notification center** — grouped notifications, swipe to dismiss, rubber-band pull gestures.
- **Fluly Studio** — watch face creation editor (layer editing, video import with FFmpeg
  transcoding, publishing to the marketplace) and an experimental AI agent with local tool
  calling, a user-supplied API key and a PRoot-based workspace.
- **Settings** — hidden apps, performance toggles, appearance, backup and restore, and a watch
  face marketplace client that can point at your own server.

## Requirements

| | |
|---|---|
| OS | Android 8.1 (API 27)+, works with Wear OS and vendor watch ROMs |
| Display | Round or square, adaptive layout |
| ABI | `arm64-v8a`, `armeabi-v7a` (the AI agent workspace is `arm64-v8a` only) |
| Build | JDK 21, Android SDK 36, AGP 8.13.2, Kotlin 2.3.21 |

## Install

1. Download the APK from [Releases](https://github.com/xiaoyangtao55/fluly/releases).
2. `adb install -r Fluly-release.apk`, or open it from a file manager on the watch.
3. Set Fluly as the default home app when the system asks.
4. Grant notification access for the notification center, accessibility for double-tap screen-off.
5. Install Fluly Studio separately for face creation and the AI agent; HOME prompts when needed.

Verify the signature before installing:

```
certificate SHA-256: 433d77cec5b2b5ad107da347f469b48b2d46560ee48faf91ed84b2eb16d59e3b
```

```bash
apksigner verify --print-certs Fluly-release.apk
```

Fluly ships no in-app updater, so builds with a different fingerprint are not official.

## Permissions

A launcher asks for more than a normal app. Each permission below is tied to a concrete feature;
the full table (with when it is requested) is in the [Chinese README](README.md#权限说明).

Highlights: package enumeration for the app drawer, watch face status tags (Wi-Fi signal,
Bluetooth state), the notification listener for the notification center, the lock screen face
notifications and full-screen intent, an accessibility service used **only** for double-tap
screen-off and the power menu (`canRetrieveWindowContent="false"`), and device admin for
`force-lock`. Everything stays on the device. See [SECURITY.md](SECURITY.md).

## Build from source

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
# shared libraries and Studio
./gradlew :ui-kit:testDebugUnitTest :watchface-core:testDebugUnitTest :watchface-runtime:testDebugUnitTest :watchface-editor:testDebugUnitTest :watchface-store-client:testDebugUnitTest :watchface-store:testDebugUnitTest :agent:testDebugUnitTest :studio:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleRelease :studio:assembleRelease --no-daemon --console=plain  # unsigned without signing config (Studio has no release signing yet)
./gradlew :app:installDebug :studio:installDebug
```

Release signing is read from `keystore.properties` (local, never committed) or the
`FLULY_SIGNING_STORE_FILE` / `FLULY_SIGNING_STORE_PASSWORD` / `FLULY_SIGNING_KEY_ALIAS` /
`FLULY_SIGNING_KEY_PASSWORD` environment variables.

Point the marketplace client at your own server without touching source:

```bash
./gradlew :app:assembleRelease -PflulyWatchStoreBaseUrl=https://your-host/api
```

## Layout

```text
:app                     HOME launcher (com.fluly.launcher)
  ui/                    home, drawer, smartstack, notification, settings
  lockscreen/            lock screen face (overlay, FSI, screen-off trigger)
  service/               notification listener, accessibility, device admin
  watchface/             face selection, built-in faces, store host
:studio                  Fluly Studio creation app
:ui-kit                  shared themes, controls, motion, round-screen geometry
:watchface-core          face models, expression classification, pure algorithms
:watchface-runtime       WatchMaker / JB parsing, Lua sandbox, rendering
:watchface-editor        face creation editor (FFmpeg transcoding included)
:watchface-store-client  store API, credentials, install transactions
:watchface-store         store browse / install / upload UI hosted by HOME
:agent                   agent conversations, providers, workspace tools
```

Each module keeps its JVM tests under `src/test` — about 270 test files in total. PRoot binaries
ship inside `studio/src/main/jniLibs/` (see `third_party/proot`); design documents and validation
records live in `docs/`.

## Contributing

**Pull requests are welcome.** Fork, branch from `main`, keep one topic per branch, make
`:app:testDebugUnitTest` pass, and include device verification for UI, notification or gesture
changes. See [CONTRIBUTING.md](CONTRIBUTING.md).

Please open an issue first for: large refactors, new third-party dependencies, changes to watch
face format semantics, or anything that adds permissions.

## Known limitations

- Weather uses an undocumented Xiaomi endpoint that may break at any time.
- The default marketplace endpoint points at a community service maintained by the author.
- Third-party watch face support is an interoperability implementation and does not cover every
  feature of every vendor format.
- The editor and AI agent live in Fluly Studio, which is a separate install; the agent workspace
  needs `arm64-v8a` and downloads a ~30 MB Ubuntu Base image on first use.
- Faces created in Studio are imported through HOME's "import watch face" flow for now.
- Round and square layouts need real-device tuning; reports are welcome.

## Security

Report vulnerabilities through
[private reporting](https://github.com/xiaoyangtao55/fluly/security/advisories/new), not a public issue.

## License

[GPL-3.0](LICENSE). Any distributed modified APK must ship
the complete corresponding source.

Bundled third-party components (PRoot, FFmpegKit, and others) keep their own licenses — see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Fluly is not affiliated with WatchMaker, JB, or
any other watch face platform; their names and trademarks belong to their owners.

## Acknowledgements

Fluly grew out of the upstream project [Flue-next](https://github.com/xumidcm/Flue-next);
thanks to its author and contributors.
