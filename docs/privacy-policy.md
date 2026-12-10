# Privacy policy for Bloops

Effective date: 2026-12-08

Bloops (`dev.jonnybel.bloops`) is an offline Android home screen that never connects to the internet.

`AndroidManifest.xml` does not declare `INTERNET`, and cloud backups are disabled (`android:allowBackup="false"`). The app includes no analytics, crash-reporting SDKs, or user accounts.

To act as a usage-reactive home screen, Bloops reads two things locally on your phone:

- Usage access (`PACKAGE_USAGE_STATS` via `UsageStatsManager`) to measure how often and how long you open apps so their shapes can grow, shrink, and change weight.
- Installed app queries (`<queries>` for `ACTION_MAIN` with `CATEGORY_LAUNCHER` or `CATEGORY_HOME`) to find launchable apps, ignore other launchers when ranking usage, and read app icons and categories for colour mixing.

Your settings, hidden apps, custom colour mixes, and cached usage snapshots live in app-private `SharedPreferences`. If Bloops crashes, it writes the latest stack trace to `last_crash.txt` in app-private storage so you can copy or clear it under Settings -> Diagnostics. Uninstalling Bloops or clearing its storage removes all of that data.

Because Bloops collects nothing, it collects nothing from children either. Updates to this policy ship in this repository alongside the app, and questions can go to [GitHub Issues](https://github.com/jonnybel/bloops/issues).
