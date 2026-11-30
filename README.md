# YouTube Upload Date Repair (Android)

Standalone Android app for repairing upload dates directly in the Penguinz0 app's `catalogue.js`.

## Use with your GitHub catalogue
1. Open the repository's `app/src/main/assets/catalogue.js` on GitHub.
2. Download the **raw** file (or download the repository ZIP and extract `catalogue.js`).
3. In this app, choose `catalogue.js` and start date repair.
4. Keep the app open and online. Pause if needed.
5. Export the repaired `catalogue.js`.
6. Review it, then replace `app/src/main/assets/catalogue.js` in your repository and commit/push.

The app reads the `window.P0_CATALOGUE = [...]` assignment and writes the same assignment with the catalogue's `id`, `title`, `publishedAt`, and `thumb` fields. It also accepts CSV as a fallback.

## Features
- Direct `catalogue.js` import and export; no CSV conversion required.
- Detects each video ID and retrieves the video's upload-date metadata.
- Updates `publishedAt`; preserves video order, IDs, titles and thumbnails.
- Pause/resume, progress, unresolved count and export.
- 2-second pause between requests; keep the app open and online.
- Failed lookups are not guessed; their existing date is retained.

## Build
Open this folder in Android Studio (JDK 17+; Android SDK 35) and build the app. The environment used to create this project did not have Android SDK/Gradle installed, so an APK could not be compiled here.

## Notes
YouTube may rate-limit or serve consent/challenge pages. Those rows remain unresolved. This app repairs dates based on public watch-page metadata; the returned date is the date YouTube exposes on that page, and some videos may not provide it. Review the exported file before committing it.
