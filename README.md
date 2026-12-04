# CBeebies Player

Toddler-proof show player for a rooted Fire 7 (LineageOS 14.1 / Android 7.1).

- Scans `iplayer-downloads` on the SD card (falls back to the SD card root).
- Each top-level folder is a show; `Show_Series_1`, `Show_Season_2`, `Show S3` folders are merged into one button.
- Tapping a show shuffles every episode in it (all sub-folders) and plays non-stop, reshuffling at the end.
- Only on-screen control while playing: a big back button.
- Button pictures: a `folder.jpg`/`poster.jpg`/`cover.jpg` (or any jpg/png) in the show folder, otherwise a frame from an episode.

## Parent menu
Hold the **top-right corner** of the show list for 3 seconds, then answer the sum.
Check for updates, rescan, Android settings, choose Home app.

## OTA updates
The app reads `update/version.json` from this repo (via the GitHub API) and downloads the APK it names.
It installs silently with root (`su`), otherwise opens the normal installer.

To release: bump `VERSION_CODE` in `version.properties`, run `./build.sh`, commit and push.

Signing key: `signing/cbeebies.jks` is NOT in the repo (the repo is public). Keep your copy safe and put it in `signing/` before running `./build.sh`. Every update must be signed with this same key or Android will refuse it.
