<h1><img src="docs/media/icon.png" width="38" alt="Bloops icon" align="absmiddle" /> Bloops</h1>

An Android home screen where every app gets its colour and shape from its vibe — and grows or shrinks in size depending on how much you use it.

<p>
  <img src="docs/media/demo.webp" width="260" alt="Bloops pop-in animation and tilt physics" />
  &nbsp;&nbsp;
  <img src="docs/media/home.png" width="260" alt="Bloops home screen with oil-paint blobs" />
</p>

## Why I made it

I watched Julio Torres's HBO special *Color Theories* and couldn't stop thinking about the "green" bit — where every app has its own colour, shape, and size based on what it's for and how much you use it — plus the clear glass plate of primary paints at the end (yellow circles for play, blue squares for logic, red triangles for rage).

I wanted to try living with that on my actual phone. A widget couldn't break out of a grid, so I built a full launcher and went down a few fun rabbit holes: porting Kubelka-Munk pigment mixing from `spectral.js` so yellow and blue actually mix into green instead of grey, morphing polygons between circles/squares/triangles, writing a 20-point soft-body squish simulation, and layering tilt-reactive chrome over holographic foil.

## How it works

Each app gets a yellow/blue/red mix (play / logic / rage) from a keyword list first, then Android's app category, then its icon's dominant hue — and you can remix any app with three sliders in the app list.

Size and weight come from Android's `UsageStatsManager` over your chosen window (`Week`, `Month`, `Year`, `All time`), rechecked every 30 minutes. Newly installed apps start at a medium **Novelty scale** weight for a few days so they don't vanish right away, and apps below your minimum usage threshold stay off the canvas.

Every blob is a 20-point soft-body ring: tapping squishes before launching, dragging stretches and dents neighbours, shaking jostles the pile, and blobs dodge screen corners and camera cutouts. AGSL shaders handle brushstroke ridges, touch ripples, and tilt-reactive `Chrome`, `Holo`, `Gloss`, or `Off` shine over light or dark holographic foil.

Long-press anywhere on the home screen to open the sheet:
- **Refresh** the layout and replay the pop-in animation
- Switch the usage window (`Week`, `Month`, `Year`, `All time`)
- Browse **Allowed** and **Hidden** apps with real minutes and launch counts (swipe to hide with undo, tap a colour pie to remix)
- Open **Settings** for **Look** (theme, shine, stars), **Shapes** (min/max diameter, fill, gravity), **Apps** (minimum usage threshold), **Screen edges** (status/nav bar insets), and **Diagnostics** (local crash logs)

## Install & automatic updates

Requires **Android 13+ (API 33+)** for AGSL `RuntimeShader`.

- **Obtainium (recommended — automatic updates):**
  1. Install [Obtainium](https://obtainium.imranr.dev/) if you don't have it yet.
  2. Tap **[Add Bloops in Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.jonnybel.bloops%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fjonnybel%2Fbloops%22%2C%22author%22%3A%22jonnybel%22%2C%22name%22%3A%22Bloops%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Eapp-release%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22about%5C%22%3A%5C%22An%20oil-paint%20physics%20home%20screen%20for%20Android%5C%22%7D%22%2C%22overrideSource%22%3A%22GitHub%22%7D)** on your phone (or import [`obtainium.json`](obtainium.json) / add `https://github.com/jonnybel/bloops` manually).
  Installing through Obtainium keeps Bloops updated automatically and avoids Android's Restricted Settings lock on Usage access.
- **Direct APK from GitHub Releases:** Download `app-release.apk` from [Releases](https://github.com/jonnybel/bloops/releases). On Android 13+ / GrapheneOS, sideloaded APKs start with Usage access locked under Restricted Settings — Bloops's onboarding screen has an **Open App info** button so you can tap **⋮ → Allow restricted settings**, grant Usage access, and set Bloops as your default Home app.
- **IzzyOnDroid & F-Droid (planned):** Prepared for reproducible builds so future listings serve the same developer-signed APK — no reinstall needed when switching from Obtainium. See [`docs/distribution-checklist.md`](docs/distribution-checklist.md) for signing verification and submission recipes.

<details>
<summary>Share with a friend (copy-paste text)</summary>

> Try Bloops (an Android 13+ home screen where apps get their colour & shape from their vibe and grow or shrink with usage):
> 1. Install Obtainium (auto-updater for open-source Android apps): https://obtainium.imranr.dev/
> 2. Tap this link on your phone to install Bloops with automatic updates:
>    https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.jonnybel.bloops%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fjonnybel%2Fbloops%22%2C%22author%22%3A%22jonnybel%22%2C%22name%22%3A%22Bloops%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22%5Eapp-release%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22about%5C%22%3A%5C%22An%20oil-paint%20physics%20home%20screen%20for%20Android%5C%22%7D%22%2C%22overrideSource%22%3A%22GitHub%22%7D

</details>

## Privacy

Bloops has no `INTERNET` permission, sets `android:allowBackup="false"`, and scopes `<queries>` strictly to launchable and home apps. Usage stats, custom mixes, and any local `last_crash.txt` stay on your phone ([privacy policy](docs/privacy-policy.md)).

## Building from source

Requires **JDK 21** and **Android SDK 36**.

```bash
git clone https://github.com/jonnybel/bloops.git
cd bloops
./gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/` (unsigned unless you add `keystore.properties` or set `RELEASE_STORE_*` env vars; run `./gradlew assembleDebug` for a debug-signed local install).

## Credits & license

Built with Jetpack Compose, Material 3, [`androidx.graphics:graphics-shapes`](https://developer.android.com/jetpack/androidx/releases/graphics), and AGSL `RuntimeShader`. Pigment mixing in `SpectralPaint.kt` is a Kotlin port of [`spectral.js`](https://github.com/rvanwijnen/spectral.js) 3.0.0 by Ronald van Wijnen (MIT).

Unofficial fan project inspired by Julio Torres's *Color Theories*, *My Favorite Shapes*, *Problemista*, and *Fantasmas* — no affiliation with Julio Torres or HBO.

Licensed under [GPL-3.0](LICENSE).
