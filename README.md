<h1><img src="docs/media/icon.png" width="38" alt="Bloops icon" align="absmiddle" /> Bloops</h1>

An Android home screen where the apps you reach for swell up and sink toward the bottom, while the ones you ignore shrink, darken, and drift away.

<p>
  <img src="docs/media/demo.webp" width="260" alt="Bloops pop-in animation and tilt physics" />
  &nbsp;&nbsp;
  <img src="docs/media/home.png" width="260" alt="Bloops home screen with oil-paint blobs" />
</p>

## Why I made it

I watched Julio Torres's HBO special *Color Theories* and couldn't stop thinking about the "green" bit — where every app has its own shape and weight, the ones you use grow bigger and heavier, and the neglected ones drift off — plus the clear glass plate of primary paints at the end (yellow circles for play, blue squares for logic, red triangles for rage).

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

## Install & updates

Requires **Android 13+ (API 33+)** for AGSL `RuntimeShader`.

- **Obtainium (easiest):** Import [`obtainium.json`](obtainium.json) or add `https://github.com/jonnybel/bloops` in [Obtainium](https://obtainium.imranr.dev/) for automatic updates and no Restricted Settings block.
- **APK from GitHub Releases:** Download from [Releases](https://github.com/jonnybel/bloops/releases). On Android 13+ / GrapheneOS, sideloaded APKs start with Usage access locked under Restricted Settings — Bloops's onboarding screen has an **Open App info** button so you can tap **⋮ → Allow restricted settings**, grant Usage access, and set Bloops as your default Home app.

## Privacy

Bloops has no `INTERNET` permission, sets `android:allowBackup="false"`, and scopes `<queries>` strictly to launchable and home apps. Usage stats, custom mixes, and any local `last_crash.txt` stay on your phone ([privacy policy](docs/privacy-policy.md)).

## Building from source

Requires **JDK 21** and **Android SDK 36**.

```bash
git clone https://github.com/jonnybel/bloops.git
cd bloops
./gradlew assembleRelease
```

The APK lands in `app/build/outputs/apk/release/` (debug-signed locally unless you add `keystore.properties` or set `RELEASE_STORE_*` env vars).

## Credits & license

Built with Jetpack Compose, Material 3, [`androidx.graphics:graphics-shapes`](https://developer.android.com/jetpack/androidx/releases/graphics), and AGSL `RuntimeShader`. Pigment mixing in `SpectralPaint.kt` is a Kotlin port of [`spectral.js`](https://github.com/rvanwijnen/spectral.js) 3.0.0 by Ronald van Wijnen (MIT).

Unofficial fan project inspired by Julio Torres's *Color Theories*, *My Favorite Shapes*, *Problemista*, and *Fantasmas* — no affiliation with Julio Torres or HBO.

Licensed under [GPL-3.0](LICENSE).
