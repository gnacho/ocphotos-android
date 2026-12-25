# ocphotos-android

Native Android client for [ocphotos](https://github.com/gnacho/ocphotos), a
Memories-style photo app for [OpenCloud](https://opencloud.eu). It talks the
ocphotos REST API served by [ocapps](https://github.com/gnacho/ocapps) under
`/ocphotos-api/api/`.

Kotlin + Jetpack Compose + MVVM. Not a fork of any Nextcloud client: it is a
clean implementation against the ocphotos API (the `nextcloud/memories` app is
only a functional reference).

## Install

Android 8 or later.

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
- Light / dark theme, configurable sync interval

## Build

- Android SDK: `commandline-tools` + `platforms;android-37.0` +
  `build-tools;37.0.0` + `platform-tools` (see `docs/mvp-spec.md`).
- `./gradlew :app:assembleDebug`
- `./gradlew :app:testDebugUnitTest` (JVM unit tests)
- `./gradlew :app:assembleRelease` (signed when `keystore.properties` exists,
  unsigned otherwise)

## Usage

Sign in with your OpenCloud server URL, username and an app password (the
OpenCloud app passwords are a six-word passphrase, not the hex token).

## Stack

AGP 9.4.1, Kotlin 2.4.21, Compose BOM 2026.09.00, KSP 2.3.9, Room 2.8.5,
Retrofit 3 + OkHttp 5 + kotlinx.serialization, Coil 3, osmdroid 6.1.20,
WorkManager. `compileSdk 37`, `minSdk 29`.

## License

AGPL-3.0, see `LICENSE`.
