# ocphotos-android

<p align="center">
  <a href="README.md">English</a> |
  <a href="README.es.md">Español</a>
</p>

![release](https://img.shields.io/github/v/release/gnacho/ocphotos-android)

Native Android client for [ocphotos](https://github.com/gnacho/ocphotos), a
Memories-style photo app for [OpenCloud](https://opencloud.eu). It talks the
ocphotos REST API served by [ocapps](https://github.com/gnacho/ocapps) under
`/ocphotos-api/api/`.

Kotlin + Jetpack Compose + MVVM. Not a fork of any Nextcloud client: it is a
clean implementation against the ocphotos API (the `nextcloud/memories` app is
only a functional reference).

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/screenshot-timeline-en-dark.jpg">
    <source media="(prefers-color-scheme: light)" srcset="assets/screenshot-timeline-en-light.jpg">
    <img alt="Photo timeline grouped by day, with a year scrubber" src="assets/screenshot-timeline-en-light.jpg" width="240">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/screenshot-info-en-dark.jpg">
    <source media="(prefers-color-scheme: light)" srcset="assets/screenshot-info-en-light.jpg">
    <img alt="Photo details: date, camera, lens and exposure" src="assets/screenshot-info-en-light.jpg" width="240">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/screenshot-map-en-dark.jpg">
    <source media="(prefers-color-scheme: light)" srcset="assets/screenshot-map-en-light.jpg">
    <img alt="Map of Spain and Portugal with photo pins and the photos taken in Ronda" src="assets/screenshot-map-en-light.jpg" width="240">
  </picture>
</p>

<p align="center"><sub>Taken on an emulator against a mock server with made-up data. They follow your light or dark theme.</sub></p>

## Install

Android 10 or later.

- **F-Droid client** (F-Droid, Droid-ify, Neo Store...): add the repository of
  the cloudless.club apps, `https://fdroid.cloudless.club/repo`, with the
  fingerprint `A48781F4D34B36BD22F64093BEFD5AA184047E42388758EFD7167FD224176F4A`,
  or open [this link](fdroidrepos://fdroid.cloudless.club/repo?fingerprint=a48781f4d34b36bd22f64093befd5aa184047e42388758efd7167fd224176f4a)
  on the phone. It is maintained in
  [gnacho/cloudless-fdroid](https://github.com/gnacho/cloudless-fdroid).
- **APK**: download it from [the latest release](../../releases/latest).

Both are the same APK signed with the same key, so you can move from one to the
other without reinstalling.

## Features

- Timeline grouped by day/month with authenticated thumbnails
- Full-screen viewer with EXIF details and quick actions (favorite, archive,
  tag, add to album, download, play video)
- Memories ("on this day" + highlights)
- Explore (search)
- Map with geotagged clusters (OpenStreetMap via osmdroid)
- Favorites, Archive, Tags, Albums, Folders, Duplicates
- Local cache (Room) and periodic sync (WorkManager)
- Camera backup: upload new phone photos and videos to your OpenCloud over WebDAV
- Light / dark theme, configurable sync interval
- English and Spanish

## Build

- Android SDK: `commandline-tools` + `platforms;android-37.0` +
  `build-tools;37.0.0` + `platform-tools` (see `docs/mvp-spec.md`).
- `./gradlew :app:assembleDebug`
- `./gradlew :app:testDebugUnitTest` (JVM unit tests)
- `./gradlew :app:assembleRelease` (signed when `keystore.properties` exists,
  unsigned otherwise)

## Dev channel

Test builds ship as a separate app, `app.ocphotos.dev` ("ocphotos dev", orange
icon), that installs next to the stable one. It is a release build (R8
included) signed with its own key, its versionCode is the commit time of HEAD
in minutes since 2026-01-01, and its in-app updater reads the F-Droid
repository above instead of GitHub Releases, offering the build with the
highest versionCode.

- `./gradlew :app:assembleDev` (signed when
  `~/.android-keys/ocphotos-dev.properties` or `$OCPHOTOS_DEV_KEYSTORE_PROPS`
  exists, unsigned otherwise)
- `scripts/publish-dev.sh [--no-deploy]` builds it from a clean tree, checks
  the signer and publishes it to the F-Droid repository

## Usage

Sign in with your OpenCloud server URL, username and an app password (the
OpenCloud app passwords are a six-word passphrase, not the hex token).

## Stack

AGP 9.4.1, Kotlin 2.4.21, Compose BOM 2026.09.00, KSP 2.3.9, Room 2.8.5,
Retrofit 3 + OkHttp 5 + kotlinx.serialization, Coil 3, osmdroid 6.1.20,
WorkManager. `compileSdk 37`, `minSdk 29`.

## License

AGPL-3.0. See [LICENSE](LICENSE).
