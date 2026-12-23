# Distribution Checklist & Submission Recipes

Release and automatic-update distribution reference for **Bloops** (`dev.jonnybel.bloops`, GPL-3.0).

## 1. Distribution Channels & Recommendation

| Channel | Status | Auto-Updates | Time to Live | Signing Key | Notes |
| --- | --- | --- | --- | --- | --- |
| **Obtainium** | Ready today (`v0.1.0`) | Yes (GitHub Releases) | Immediate | Developer release key | 1-tap redirect link + `obtainium.json` work out of the box; avoids Android Restricted Settings lock |
| **IzzyOnDroid** | Ready after next release tag (`v0.1.1`) | Yes (F-Droid clients / Droid-ify / Neo Store) | Few days after review | Developer release key | Pulls `app-release.apk` directly from GitHub Releases; see AI-policy disclosure note in §4 |
| **Official F-Droid (Reproducible Builds)** | Ready after next release tag (`v0.1.1`) | Yes (F-Droid / Droid-ify / Neo Store) | ~1–4 weeks after MR | Developer release key (`Binaries:` + `AllowedAPKSigningKeys`) | Buildserver rebuilds from source and serves the verified developer-signed APK — zero key conflict across channels |
| **Self-hosted GitHub Pages F-Droid repo** | Not recommended | Yes (manual repo add) | 1–2 hours setup | Developer release key + separate repo index key | See evaluation below |

### Should Bloops host its own GitHub Pages F-Droid repo?

**Recommendation: skip it for now.**

- **Why:** Friends would still need to install an F-Droid client (F-Droid / Droid-ify / Neo Store) and manually paste a custom repo URL + signing fingerprint, while the maintainer takes on permanent custody of a separate `fdroidserver` repo signing key in CI secrets and a GitHub Pages publishing workflow.
- **Better path:** Share the **1-tap Obtainium link today** (immediate automatic updates, zero custom repo URLs, no Restricted Settings block), submit to **official F-Droid with Reproducible Builds** (built into every F-Droid client by default), and optionally submit to **IzzyOnDroid** if eligible under its inclusion policy (built into Droid-ify and Neo Store by default). Because all three ship the exact same developer-signed APK, users can switch channels later without reinstalling.
- **When to reconsider:** Only if friends already use F-Droid/Droid-ify exclusively, refuse Obtainium, and official F-Droid inclusion is stalled for months.

---

## 2. Verified Release & Signing Audit (`v0.1.0`)

Verified against the published `v0.1.0` GitHub Release (`065e7b09c8e4f9d408d0fe0c811d5c23ad3b275a`):

- **Signing certificate:** Release-signed (APK Signature Scheme v2), `O=jonnybel, CN=Bloops`, valid `2026-12-10` to `2054-04-27`.
- **Signing certificate SHA-256 (`AllowedAPKSigningKeys`):**
  ```text
  dcd86a59aaaa11644d3ca9e9f46c12a13d40696119d30ecfc15fffa3cd1cdb41
  ```
- **Google Play `DEPENDENCY_INFO_BLOCK` (`0x504b4453`):** Absent (`dependenciesInfo { includeInApk = false; includeInBundle = false }`).
- **VCS metadata (`META-INF/version-control-info.textproto`):** Absent (`vcsInfo.include = false`).
- **Dependencies:** Pure AndroidX + Jetpack Compose + Kotlin stdlib (zero GMS, Firebase, ads, trackers, or proprietary blobs). `libandroidx.graphics.path.so` comes from Apache-2.0 `androidx.graphics:graphics-path`.
- **APK size:** ~2.2 MB (well under IzzyOnDroid's 30 MB per-app cap).
- **Gradle wrapper:** `gradle-9.6.0-bin.zip` pinned with verified `distributionSha256Sum`.

### Why tag `v0.1.1` before submitting to IzzyOnDroid or F-Droid

Both F-Droid and IzzyOnDroid read Fastlane metadata **from the exact release tag** they build/fetch, and F-Droid's buildserver runs `./gradlew assembleRelease` without `CI=true`:

1. `v0.1.0` predates `fastlane/metadata/android/en-US/`.
2. `v0.1.0` had debug-signing fallback when `CI != true`, PNG crunching enabled, ART baseline profiles (`assets/dexopt/baseline.prof*`), R8 obfuscation, and combined `assembleRelease bundleRelease` in one Gradle invocation (known AGP 9 non-determinism trigger).

**Pre-submission release steps:**

1. Bump `versionCode = 2` and `versionName = "0.1.1"` in `app/build.gradle.kts`.
2. Add `fastlane/metadata/android/en-US/changelogs/2.txt` (plain ASCII, ≤500 bytes).
3. Merge to `main`, verify CI is green, then tag and push `v0.1.1` so `.github/workflows/release.yml` publishes `app-release.apk`, `app-release.aab`, and `SHA256SUMS.txt`.
4. Note the full 40-char commit SHA of `v0.1.1` (`git rev-parse v0.1.1^{commit}`) for the F-Droid recipe below.

*(Note on `fastlane/metadata/android/en-US/images/phoneScreenshots/1.png`: `540×1205` has a 2.23:1 aspect ratio, which is standard for 20:9 phones and accepted by F-Droid and IzzyOnDroid. If you later run `validate-fastlane-supply-metadata` for Google Play, Play's linter enforces ≤2.0:1; adding 1–2 extra screenshots such as the long-press sheet and light theme as `2.png`/`3.png` also improves the store listing.)*

---

## 3. Obtainium (Live Today)

- **`obtainium.json`** is validated against Obtainium's GitHub source (`apkFilterRegEx: "^app-release\\.apk$"`, `fallbackToOlderReleases: true`, `verifyLatestTag: false`, `versionDetection: true`).
- **1-tap redirect link:** Published in [`README.md`](../README.md#install--automatic-updates) using `apps.obtainium.imranr.dev/redirect?r=obtainium://app/...` (works without a directory listing, per `BADGING.md`).
- **Crowdsourced directory (`apps.obtainium.imranr.dev`) note:** Directory PRs require ≥100 GitHub stars and a repo age of ≥8 months (`CONTRIBUTING.md`). Until then, the 1-tap redirect link above provides the exact same experience.

---

## 4. IzzyOnDroid Inclusion Request Draft

- **Where to submit:** <https://codeberg.org/IzzyOnDroid/repodata/issues/new/choose> → **App Inclusion Request** (IzzyOnDroid moved its tracker from GitLab to Codeberg).
- **Important policy check before submitting:** IzzyOnDroid enforces a strict **AI policy** (<https://izzyondroid.org/docs/general/AppInclusionPolicy/#ai-policy>) and requires filling out the **AI Tools Usage** fields honestly on the issue form. Apps whose code was generated with AI tools may be rejected, and non-disclosure leads to permanent rejection. Review that policy and fill the AI Tools Usage fields accurately before opening the issue.

### Form fields (matching `.forgejo/issue_template/app-inclusion-request.yaml`)

- **Issue title:** `[AppRequest] Bloops`
- **Guidelines checkboxes:**
  - `[x]` I am the developer of the app.
  - `[x]` The app complies with the App Inclusion Policy. *(Confirm AI policy eligibility first.)*
  - `[x]` The app is not already listed in the repo or issue tracker.
  - `[x]` The Fastlane folder is available in the app's repo.
- **Link to the source code:** `https://github.com/jonnybel/bloops`
- **Link to app in another app store:** *(leave blank until F-Droid / Play listing exists)*
- **License used:** `GPL-3.0-only`
- **Categories:** `System`, `Theming`
- **Summary:**
  ```text
  Oil-paint physics home screen where used apps sink and unused ones drift away
  ```
- **Description:**
  ```text
  Bloops is an offline Android 13+ home screen launcher where installed apps appear as soft, oil-painted blobs over holographic foil. Frequently used apps grow larger, richer in colour, and heavier (settling toward the bottom via tilt gravity), while neglected apps shrink, darken, and drift toward the top. Uses Kubelka-Munk spectral pigment mixing, 20-point soft-body squish physics, and AGSL RuntimeShader lighting. Declares no INTERNET permission, disables cloud backups, and keeps all usage stats and preferences strictly on device.
  ```
- **Build instructions:**
  ```text
  Requires JDK 21 (Eclipse Temurin / OpenJDK 21) and Android SDK 36 (platforms;android-36, build-tools;36.0.0).

  git clone https://github.com/jonnybel/bloops.git
  cd bloops
  git checkout v0.1.1
  ./gradlew assembleRelease --no-build-cache --no-configuration-cache --no-daemon

  Produces an unsigned release APK at app/build/outputs/apk/release/app-release-unsigned.apk when no keystore is configured.
  Release CI workflow: https://github.com/jonnybel/bloops/blob/main/.github/workflows/release.yml
  ```
- **AI Tools Usage (`Assistance Level`, `"AI" Tool(s)`, `What did the tools help with, and how?`, `AI Accountability`):** Fill accurately as the author.
- **Further Notices:**
  ```text
  Fastlane metadata is in fastlane/metadata/android/en-US/ starting from v0.1.1.
  Release APKs are built cleanly in GitHub Actions with Temurin JDK 21, dependenciesInfo disabled, vcsInfo disabled, PNG crunching disabled, ART baseline profiles disabled, and R8 obfuscation disabled (-dontobfuscate) for reproducible builds.
  Signing certificate SHA-256: dcd86a59aaaa11644d3ca9e9f46c12a13d40696119d30ecfc15fffa3cd1cdb41
  ```

---

## 5. Official F-Droid Recipe (`metadata/dev.jonnybel.bloops.yml`)

- **Where to submit:** Fork <https://gitlab.com/fdroid/fdroiddata>, create branch `dev.jonnybel.bloops`, add `metadata/dev.jonnybel.bloops.yml`, and open a Merge Request titled `New app: Bloops`.
- **JDK compatibility:** F-Droid's `debian:trixie` buildserver ships OpenJDK 21 by default (`default-jdk-headless`), matching `.github/workflows/release.yml`'s JDK 21.
- **Replace `<FULL_40_CHAR_COMMIT_SHA_OF_v0.1.1>`** (and `versionName`/`versionCode` if different) after tagging `v0.1.1`:

```yaml
Categories:
  - Launcher
  - Theming
License: GPL-3.0-only
AuthorName: jonnybel
SourceCode: https://github.com/jonnybel/bloops
IssueTracker: https://github.com/jonnybel/bloops/issues
Changelog: https://github.com/jonnybel/bloops/releases

AutoName: Bloops

RepoType: git
Repo: https://github.com/jonnybel/bloops.git
Binaries: https://github.com/jonnybel/bloops/releases/download/v%v/app-release.apk

Builds:
  - versionName: 0.1.1
    versionCode: 2
    commit: <FULL_40_CHAR_COMMIT_SHA_OF_v0.1.1>
    subdir: app
    gradle:
      - yes

AllowedAPKSigningKeys: dcd86a59aaaa11644d3ca9e9f46c12a13d40696119d30ecfc15fffa3cd1cdb41

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9]+\.[0-9]+\.[0-9]+$
CurrentVersion: 0.1.1
CurrentVersionCode: 2
```

### Local Verification Before Opening the F-Droid MR

Test the recipe against F-Droid's official buildserver image (or let GitLab CI on your `fdroiddata` fork run the full pipeline):

```bash
git clone --depth=1 https://gitlab.com/fdroid/fdroidserver ~/fdroidserver
docker run --pull=always --rm -itu vagrant --entrypoint /bin/bash \
  -v ~/fdroiddata:/build:z \
  -v ~/fdroidserver:/home/vagrant/fdroidserver:Z \
  registry.gitlab.com/fdroid/fdroidserver:buildserver
```

Inside the container:

```bash
. /etc/profile
export PATH="$fdroidserver:$PATH" PYTHONPATH="$fdroidserver"
export serverwebroot=/build
cd /build
fdroid readmeta
fdroid rewritemeta dev.jonnybel.bloops
fdroid checkupdates --allow-dirty dev.jonnybel.bloops
fdroid lint dev.jonnybel.bloops
fdroid build -v -l dev.jonnybel.bloops
```

Confirm the `fdroid build` output verifies the rebuilt unsigned APK byte-for-byte against the GitHub Release `app-release.apk` (signature-copy verification). If `diffoscope` reports any difference, inspect the diff artifact before opening the MR.
