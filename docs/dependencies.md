# Dependencies and their licences

Tattle is GPL-3.0-or-later. Everything it bundles is free software, pinned to an exact version in `gradle/libs.versions.toml`, and comes from Maven Central or Google's Maven. The one exception to "comes from a repository" is `cpu_features`, whose source is kept in this repository.

Each licence below was read from the published artifact's own metadata (its POM file) or from the upstream repository, on 20 December 2026.

## Shipped in the app

| Dependency | Version | Licence | Source | Used for |
|---|---|---|---|---|
| Jetpack Compose (`androidx.compose`, through the BOM) | BOM 2026.12.00 | Apache-2.0 | Google's Maven | The whole interface |
| `androidx.activity:activity-compose` | 1.13.1 | Apache-2.0 | Google's Maven | Hosting Compose in the activity, permission requests |
| `androidx.core:core` | 1.19.0 | Apache-2.0 | Google's Maven | `FileProvider`, for sharing an export |
| `androidx.glance:glance-appwidget` | 1.2.0 | Apache-2.0 | Google's Maven | The two home-screen widgets |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.13.0 | Apache-2.0 | Maven Central | The JSON export |
| `dev.rikka.shizuku:api` and `:provider` | 13.1.5 | MIT | Maven Central | Optional access through Shizuku |
| `google/cpu_features` | v0.11.0 | Apache-2.0 | Source in `app/src/main/cpp/third_party/cpu_features` | CPU feature detection in native code |
| Material Symbols, the "memory" glyph | sharp, weight 700, filled | Apache-2.0 | `github.com/google/material-design-icons`, copied into `ic_launcher_foreground.xml` | The launcher icon |
| Material Symbols, 36 glyphs | rounded, 24 px | Apache-2.0 | The same repository, converted to `res/drawable/ic_*.xml` | The icons in the interface |

Glance brings in further AndroidX libraries of its own, all Apache-2.0: WorkManager, Room, SQLite, Startup and DataStore. The Kotlin standard library and kotlinx.coroutines, which Compose depends on, are Apache-2.0.

Apache-2.0 and MIT are both compatible with GPL-3.0-or-later.

## Used only to build and test

| Dependency | Version | Licence |
|---|---|---|
| Android Gradle Plugin | 9.5.3 | Apache-2.0 |
| Kotlin compiler, Compose and serialization plugins | 2.5.0 | Apache-2.0 |
| JUnit | 4.13.2 | EPL-1.0 |
| `androidx.test.ext:junit`, `androidx.test:runner` | 1.3.0, 1.7.0 | Apache-2.0 |

These are not part of the installed app.

## What is not bundled, and why

- **No root library.** The usual one, libsu, is published only on JitPack. Root commands go through a plain `su` call.
- **No device marketing-name table and no SoC table.** Every candidate found derives from data whose licence could not be confirmed.
- **No tracker list.** The Exodus Privacy database is under the ODbL, and whether it can be bundled with a GPL app was not established.
- **No Google Play Services, Firebase, analytics, advertising or crash reporting library.** The Google-tied identifiers are read with plain Binder and ContentResolver calls.
- **No chart library.** The graphs are drawn on a Compose canvas.
