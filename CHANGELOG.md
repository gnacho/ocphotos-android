# Changelog

0.2.3 through 0.2.18 were cut without touching this file. Rather than reconstruct
sixteen entries after the fact, their notes are left where they were written at cut
time, on [the GitHub release of each tag](https://github.com/gnacho/ocphotos-android/releases).
From 0.2.19 on, CI refuses a build whose version has no entry here.

## Unreleased

- The map shows a photo of each place with how many there are, instead of a coloured circle, and going back from a photo finds the map where it was. The map is drawn by `app.photomap`, which is the same code in Gallery; a weekly check says when the two copies differ.

## 0.2.29 (2027-01-02)

- The camera backup folder picker names the root of the phone storage "Internal storage" instead of showing an empty row (#120).
- A failed in-app update install is no longer silent: the update dialog says why Android refused it (for example, an installed build signed with another key, which has to be uninstalled first), with the system's message as detail; a cancelled confirmation is shown as such, and Install can be tapped again (#118).

## 0.2.28 (2027-01-01)

- Test builds are a channel of the same app: Settings > "Update channel" switches the in-app updater between Stable (GitHub releases) and Dev (every build in the F-Droid repository, test builds included); going back to Stable waits for the next stable release instead of downgrading. The versionCode is now computed from the version name (0.2.28 = 2028999, 0.2.28-dev.3 = 2028003), so a stable release replaces its test builds; `scripts/publish-dev.sh` publishes a test build (#116).
- Debug builds show their git build in the version (for example `0.2.27+dev.18.693cf30`), so a test APK can be told apart from the release (#114).
- The timeline no longer groups the whole library by day on the main thread while drawing: grouping runs in the background, in linear time, and is skipped when the library has not changed, so a favourite toggle or a sync on a large library (tens of thousands of photos) no longer stalls scrolling (#94).
- The viewer's download button saves the original to `Pictures/ocphotos` through MediaStore, so it shows up in the phone's gallery and file apps and survives uninstalling the app; a second download of the same name gets a new name instead of overwriting the first, and a failed download says so (#95).
- In the viewer, a double tap zooms a photo to 2.5x on the tapped point and another double tap goes back, and a single tap hides or shows the bars and the system bars; the tap that stops a swipe is ignored (#96).
- Viewer actions that fail (favourite, archive, tags, add to album, video playback) show a message, and a favourite, archive or tag change that did not reach the server is undone instead of staying on screen (#90).
- The viewer swipes through the list it was opened from (album, folder, favourites, archive, tag, search, memories, duplicates), archived photos open instead of "Photo not found", archiving the open photo moves to its neighbour, and the button reads "Unarchive" on an archived photo (#89).
- The sync interval chosen in Settings is now applied, at start and whenever it changes; the options are 15, 30 and 60 minutes (the 5-minute option never worked) and syncing waits for a network connection (#91).
- A cold start with a saved session no longer flashes the sign-in form: the app shows a blank screen until the stored session has been read (#92).
- Opt-in "Camera backup" uploads new phone photos and videos to the OpenCloud personal space over WebDAV, with per-folder rules (choose which phone folders are backed up and, for each, browse the personal space to pick any destination folder or name a new one), plus Wi-Fi only, only while charging and include existing options (#85).
- The "On this day" cards on the Summary are near-square (5:4) and at most 400dp wide, so an unfolded foldable or tablet shows several side by side instead of one wide banner (#108).
- The app opens on a Summary screen led by a large, swipeable "On this day" carousel (one page per year, tap to open the photo) with shortcuts to every section below it (#100).
- The sign-in form no longer autocorrects the username or app password, accepts a server address without `https://` or with stray spaces, and says "Invalid server URL" instead of a generic error (#93).
- A zoomed-in photo can be moved with one finger, not only with two (#86).
- The map opens at once: it draws the last known places straight away, no longer downloads every geotagged photo, and draws all places in one layer. Pinch and pan are no longer taken over by the navigation drawer (#103).
- Map places are grouped by zoom level: each bubble shows how many photos it holds, tapping a group zooms in and tapping a single place opens it. Before, overlapping places were hidden instead of grouped (#105).
- Tapping a map place opens a sheet that can be dragged up (or opened with "See all") to show every photo of the place in a grid; a photo opens the viewer on that place's photos only. Dragging down collapses it and then closes it, and Back does the same (#107).

## 0.2.27 (2026-12-30)

- The in-app updater installs through a system PackageInstaller session, so the update confirmation no longer goes through the Google Play Protect "analyse this app?" prompt on every release (#80).
- Saving the photo folders shows "Updating the library..." until the scan it queues has finished, then syncs the gallery (#82).

## 0.2.26 (2026-12-30)

- The navigation drawer is at most 80% of the screen wide, so the gallery stays visible behind it on narrow phones (foldables closed), and it keeps the 360dp cap on wide screens (#77).

## 0.2.25 (2026-12-30)

- Thumbnails are requested a few at a time, so opening a grid of HEIC photos no longer asks the server for a screenful of decodes at once (#74).

## 0.2.24 (2026-12-30)

- The navigation drawer scrolls, so Settings and Sign out are reachable on short screens (#69).
- Settings no longer shows "Something went wrong" while loading the photo folders before the session is ready (#70).

## 0.2.23 (2026-12-29)

- Settings now lists the photo folders the server scans and the subfolders inside them to ignore, with a folder picker. Both lists are saved to the server and start a scan (#64).
- The About section shows the version, the source code link and the license.

## 0.2.22 (2026-12-29)

- The viewer shows a spinner while the saved library loads instead of "Photo not found" for a few seconds, and no longer shows the first photo when the requested one is missing (#63).
- Full-screen photos use the JPEG preview from the backend, so HEIC/HEIF photos display and load faster.

## 0.2.21 (2026-12-29)

- Sync works again on large libraries: stale assets are deleted in chunks instead of one statement with every id, which broke past ~999 photos (#60).

## 0.2.20 (2026-12-29)

- Signing in to a server on the local network timed out on Android 17 because the
  app did not declare or request the local network permission (#57).

## 0.2.19 (2026-12-27)

- The release APK no longer carries Google's dependency metadata, an encrypted blob
  in the signing block that only Google Play can read. Measured on the published
  0.2.18 APK it was 9950 bytes under id `0x504b4453`; this build carries the v2
  signature and padding, nothing else (#52).
- README screenshots refreshed (#51).

## 0.2.2 (2026-11-09)

- Fix the real cause of the release login error: the ProGuard rules kept
  `app.ocnotes.**` (copied from another project) instead of `app.ocphotos.**`,
  so R8 removed the DTO serializers. Now kept for `app.ocphotos.**`.

## 0.2.0 (2026-11-08)

- Fix release-only login crash: R8 stripped the Retrofit suspend signatures, so
  the app asked for a converter for `java.lang.Object` (method `stats`). Added
  the Retrofit keep rules.

## 0.1.8 (2026-11-08)

- Fix dark mode: text was light-on-white on screens without a background
  surface (login). The theme now paints its own background.

## 0.1.6 (2026-11-08)

- Swipe between photos in the viewer.
- Pinch-to-zoom (two fingers, never blocks the swipe).
- Rewind scrubber expands years into months.
- Brand theme (#0EA5E9 light/dark), friendly error messages, action feedback.
- Confirm before deleting an album, icon badges, grouped drawer.

## 0.1.4 (2026-11-08)

- In-app video playback with Media3 (signed stream URL).
- Year Rewind scrubber on the timeline.
- Encrypted app-password storage (EncryptedSharedPreferences).
- Clear image cache on logout (no cross-account images).
- Serialize sync with a Mutex (no overlapping runs).
- GitHub Actions CI (build + unit tests).
- Harden date formatting (runtime locale) and skip sync work when signed out.

## 0.1.2 (2026-11-08)

- Initial release of the native ocphotos Android client.
- Timeline grouped by day with authenticated thumbnails.
- Full-screen viewer with EXIF details and quick actions (favorite, archive, tag, add to album, download, play video).
- Memories (on this day + highlights), Explore (search), Map (OSM clusters).
- Favorites, Archive, Tags, Albums, Folders, Duplicates.
- Room local cache and WorkManager periodic sync.
- Basic app-password auth on every request (images included).
- Light/dark theme and configurable sync interval.

## [0.2.6] - 2026-11-10

### Changed

- New icon: flat #20434F background with the photo glyph in #E2BAFF, matching ocnews and ocnotes.

## [0.2.4] - 2026-11-09

### Changed

- New app icon background: the OpenCloud radial gradient (lilac centre to dark teal edge) replaces the flat blue, matching ocnews. The gradient radius is tuned so the dark rim stays inside the launcher mask.