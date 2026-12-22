# Mosalsalat · مسلسلات

A free Android app, for phones and Android TV / Google TV, that collects full **Syrian,
Egyptian, Jordanian, Lebanese, Gulf, Iraqi and Moroccan TV series**, TV programmes and classic
Arabic-dubbed cartoons from official YouTube channels. It organizes them into series → seasons →
episodes and plays them with YouTube's official player. No account, no ads of its own, no
tracking. Everything runs on free services.

## Screenshots

| Phone | | | |
|---|---|---|---|
| <img src="fastlane/metadata/android/ar/images/phoneScreenshots/1.png" width="190" alt="Home"> | <img src="fastlane/metadata/android/ar/images/phoneScreenshots/2.png" width="190" alt="Series page"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="190" alt="Browse"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="190" alt="Search"> |

| Android TV | |
|---|---|
| <img src="fastlane/metadata/android/ar/images/tvScreenshots/1.png" width="400" alt="TV home"> | <img src="fastlane/metadata/android/ar/images/tvScreenshots/2.png" width="400" alt="TV series page"> |
| <img src="fastlane/metadata/android/en-US/images/tvScreenshots/1.png" width="400" alt="TV home in English"> | <img src="fastlane/metadata/android/en-US/images/tvScreenshots/3.png" width="400" alt="TV search"> |

The pictures are made on emulators by the **Screenshots** workflow, in Arabic and English
(all of them are in [`fastlane/metadata/android/`](fastlane/metadata/android/)).

## Features

| | |
|---|---|
| **Catalog** | Built from a curated list of official channels ([`pipeline/channels.yaml`](pipeline/channels.yaml)). Each playlist (or a channel's uploads) becomes a series. Episode numbers are read from titles such as "الحلقة 12", "الحلقة الثانية عشر", "ح 12" and "Episode 12", so episodes appear in the right order even when the playlist is out of order. Promos and clips are skipped. Programmes keep their newest 300 episodes; series stay complete. Where elCinema or TMDB know how many episodes a series has, the app says whether all are there or which ones aren't on YouTube (and the catalog searches YouTube for them). |
| **Three sections** | **مسلسلات** (drama series), **برامج** (TV programmes: talk shows, religious programmes, cooking, فوازير, games, kids' programmes, sports, documentaries) and **كرتون** (classic Arabic-dubbed cartoons). |
| **Auto-discovery** | The daily job searches YouTube for more series: known titles from TMDB, Wikidata and elCinema that aren't in the app yet, plus search phrases per country. Only real series are kept: numbered, full-length episodes. |
| **New episodes, fast** | A full catalog update once a day, and quick updates four more times a day from the channels' free RSS feeds. The app downloads only what changed. |
| **Details** | Posters, story, cast (with photos), directors, year, rating and episode titles/summaries from TMDB, [elCinema](https://elcinema.com), Wikidata and Arabic Wikipedia. |
| **Finding something** | Home rows by country and genre (chosen at first start), **Top 10 this week**, new this week, Ramadan series, "Because you watched / loved". Browse by country, genre, Ramadan season, decade, channel, actor, airing vs. complete. |
| **Search** | Arabic-aware: ignores diacritics and أ/إ/آ/ا, ة/ه, ى/ي differences, tolerates typos, understands English letters and Arabizi (`bab al hara`). Voice search. |
| **Watching** | Continue watching from the exact second, next episode with a countdown, skip intro, speed (each series keeps its own), sleep timer, subtitles (Arabic/English), picture-in-picture, *My List*, history and stats. **Shuffle** for programmes and cartoons; **Today's episodes** plays the new episodes from My List one after another. **Mark watched up to here** with a long press. Cards show where you are ("3 days ago • 2 episodes left"). **Moments**: save a scene with one tap, then return to it or share it at that exact second. **Your year in series**: a card with your hours, top series and actors, to share as a picture. |
| **Phone player** | Double-tap the sides to skip ±10 s, swipe for brightness (left) and volume (right), **lock** the screen for children, an Episodes sheet in landscape, headphone / Bluetooth / picture-in-picture buttons; pauses for calls and when headphones are unplugged. |
| **Android TV app** | A full interface for the remote: hold ◀ / ▶ to move faster, ▼ for the episodes, hold Back for Home, muted previews behind Home, hold OK on the menu's profile picture to switch profile, a screensaver with the time, date (Hijri in Arabic) and weather, profiles (a kids profile with a parent PIN and a daily time limit), video quality (480p–1080p), H.264 for older TVs, "Play in the YouTube app" for old web players. On the TV home screen: **Continue watching** and a **Mosalsalat row** (new episodes, Top 10); the TV's own search finds series in the app. |
| **Phone and TV together** | Pair once with a 6-digit code; then My List, progress, ratings and reminders sync over the home Wi-Fi. **Play on TV** continues an episode on the TV, and the phone works as its remote. **Take it with you**: stop an episode on one, and the other offers to continue at the same second. The phone offers to pair by itself when it finds the TV. Nothing leaves the home network. |
| **Airing series** | When new episodes usually air (in your time zone); **Remind me** notifies when one is out. New episodes of series in *My List* are notified too. **This week** shows which of your series (or all of them) have an episode each day. In Ramadan, **Tonight's episodes** starts with your own series and says which are out. |
| **Fewer dead episodes** | When an episode is removed or can't be played inside apps, the player switches by itself to another upload of the same episode (the catalog keeps up to two from other channels). |
| **Data and connection** | **Data saver** on mobile data (480p video, smaller pictures), an offline notice, and the catalog bundled in the APK so the app works before the first download. |
| **Extras** | Two home-screen widgets (Continue watching, New episodes from My List), app icon shortcuts (Continue watching, Search, My List), backup and restore, themes (gold, black, cream, Material You, **Auto** light/dark), bigger text, in-app updates from GitHub Releases, crash reports you can send (nothing is sent by itself), a dedication page. |
| **Languages** | Arabic by default (right-to-left), English in Settings. |
| **Devices** | Android 7.0 and newer: phones, tablets and Android TV / Google TV. |

## Install

* **GitHub Releases**: every build of `main` is published as the latest release (tag `v1.0.N`);
  download `Mosalsalat-1.0.N.apk` on the phone or TV and allow *Install unknown apps*. After that
  the app offers new versions by itself (Settings → Check for updates).
* **F-Droid**: the store texts, screenshots and a build recipe are ready; see
  [`fdroid/README.md`](fdroid/README.md). An F-Droid build is signed by F-Droid, so it can't
  update a GitHub install (uninstall first when switching).

On a TV, the easiest way is a file manager or "Downloader" app, or send the APK from the phone.

## One-time setup (about 10 minutes, all free)

### 1. Get a YouTube API key
1. Go to <https://console.cloud.google.com/>, then create a project (any name).
2. Open **APIs & Services → Library**, search for **YouTube Data API v3**, and click **Enable**.
3. Open **APIs & Services → Credentials → Create credentials → API key**, then copy the key.
   No billing account is needed. The free quota is 10,000 units per day; all of the day's catalog
   runs together stay under 9,500.

### 2. (Recommended) Get a TMDB key for posters and cast
Create a free account at <https://www.themoviedb.org/>, then go to **Settings → API** and request a
developer key. Either the "API Key" or the "API Read Access Token" works.

### 3. Add the keys to this repository
On GitHub, open **Settings → Secrets and variables → Actions → New repository secret**:

* `YOUTUBE_API_KEY` (required)
* `TMDB_API_KEY` (optional)

Never put keys in the code or in a commit; they belong only in these secrets.

### 4. Build the catalog
Open **Actions → Catalog → Run workflow**. After that it runs by itself: a full run every day at
09:17 UTC (after YouTube's quota resets) and quick runs at 13:17, 17:17, 21:17 and 02:17 UTC.
A full run that runs out of time or quota continues where it stopped the next day; when GitHub
skips the 09:17 run, the next quick run does the full run instead. Quick runs share whatever
quota the full run left (it would be lost at the daily reset) to look up episode lengths.
From a week before Ramadan until two days after it there is a quick run every hour, and each
hour gets an equal share of that quota.
A push to `main` that changes the pipeline makes a quick run; pushes to other branches only run
the pipeline's tests (they never publish).
Each run writes `REPORT.md` on the `catalog` branch, with the number of titles, quota used,
series per channel, discovery results, completeness (seasons with missing episodes) and anything
that went wrong; full runs add a **Needs attention** list (gaps in episode numbers, names that
look like the same series, seasons that may mix series, the most watched series without a poster,
configured channels without any series).

A run that would publish noticeably fewer series or episodes than the catalog already published
(more than 5%) keeps the published one and says so in the report. After a planned clean-up, run the
workflow by hand with **allow drop** ticked.

### 5. Install the app
See [Install](#install) above. Builds of other branches are published as *pre-releases*
tagged `test-1.0.N`; new versions install over the old one, and your progress is kept.

### 6. (Optional) Use a private signing key
By default, CI signs the APK with the shared key in [`app/keystore/`](app/keystore/), which is
public. To sign with your own key, add these repository secrets:
`SIGNING_KEYSTORE_BASE64` (the keystore, base64-encoded), `SIGNING_STORE_PASSWORD`,
`SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`. Android only installs an update signed with the
same key, so after switching: export a backup, uninstall the old app once, install the new one,
and restore the backup.

### 7. Phone and TV sync
1. Open the app on the TV: **Settings → Phone and TV sync** shows a 6-digit pairing code.
2. On the phone: **Settings → Phone and TV sync → Find the TV**, then enter the code.

Both devices must be on the same Wi-Fi. After pairing, the phone syncs whenever the app is
opened or closed (while the TV app is open or still in memory). The TV merges into its main profile.

## Where the app gets the catalog
The app downloads the catalog from the `catalog` branch of this public repository (no token):
a small series list (`catalog-index.cbor.gz`), each series' episodes on demand (`episodes/`),
and between full runs only the changes (`catalog-delta.cbor.gz`). It refreshes in the background
about every 8 hours. Each APK also contains a copy from the time it was built.

## Adding, removing and hiding series
Everything is in [`pipeline/channels.yaml`](pipeline/channels.yaml):

* `channels`: channels to scan completely. Each entry takes an `id` (UC…), a `handle` (@name) or a legacy
  `username`, plus the `countries` to use when TMDB has no data, and optionally `kind: show` or `kind: cartoon`.
  Entries marked `# unverified handle` are best guesses; the report shows whether each one resolved.
* `playlists`: individual series playlists.
* `discovery`: the search phrases used to find new series, and how many searches to run per day.
* `blocked_channels` / `blocked_playlists`: hide anything you don't want. Discovery can also pick up
  unofficial re-uploads, and the report lists every channel it found, so these lists are how you remove one.

When the same series appears in several places, the app prefers the copy from your own channel list,
and then the one with the most episodes. Channels found by discovery whose playlists are mostly real
series rank like your own; channels whose playlists rarely are series are searched and re-read less often.

### Fixing single entries
[`pipeline/corrections.yaml`](pipeline/corrections.yaml) holds fixes by hand that every run applies:
a series' title, countries, year, poster or kind, hiding a series or single videos, merging two entries
into one series and splitting a season off. Series are named by their id (shown in REPORT.md and in the
app's "Report a problem" issue) or their exact title.

The same fixes can come from GitHub issues (the **Catalog fix** issue form, or the app's "Report a
problem"): when a maintainer adds the `catalog-fix` label, the next run applies the issue's
`fix:` lines (for example `fix: title = الاسم الصحيح`, `fix: country = SY`,
`fix: hide_video = https://youtu.be/…`, `fix: merge = s0123456789`) and closes the issue.
Only the label makes an issue count, and only maintainers can add labels.

## Project layout

```
pipeline/   Python catalog builder (YouTube Data API, RSS feeds, TMDB, Wikidata, elCinema) and its tests
core/       Pure-Kotlin models, Arabic search, categories, suggestions (unit-tested on the JVM)
app/        Android app (Kotlin, Jetpack Compose, Material 3) for phones and Android TV
  data/       catalog download, user data, profiles, phone-TV sync, TV home screen, updates
  ui/         phone screens; ui/tv/ the TV interface
fastlane/   store texts, icon and screenshots (F-Droid)
fdroid/     F-Droid build recipe and how to submit it
crash-reports/  crash reports to decode (see below)
```

### Automatic checks (GitHub Actions)

| Workflow | What it does |
|---|---|
| **Catalog** | Builds the catalog (daily full run, quick runs) and publishes it to the `catalog` branch; applies `catalog-fix` issues. |
| **Android APK** | Unit tests, release build, Lint report, GitHub release with the APK and its code map. |
| **UI tests** | Runs the app on a phone and an Android TV emulator: screens, Back and focus, page flow, features, memory leaks (LeakCanary), accessibility (every button labelled, pages have headings), the largest text size in Arabic and English with cut-off text checks and screenshots, and performance numbers. |
| **Screenshots** | Store screenshots (phone and TV, Arabic and English), icon and feature graphic. |
| **Catalog quality** | Once a week checks the published catalog for series whose data looks wrong (year, titles that look like video titles, the same title twice, very short series, a playlist in two series) and keeps one open issue labelled `catalog-quality` up to date. Nothing is changed. |
| **Visual baselines** | Records the reference pictures the UI tests compare the building blocks against (TV menu, cards, buttons). Run it after an intended change in looks. |
| **Performance** | Measures the release build on a phone and a TV emulator (start-up time, frame times while scrolling Home and opening a series) and compares them with main, measured on the same machine; slower by more than 10% shows a warning. |
| **Startup profile** | Records which code runs when the app starts and opens its main screens; Android compiles it ahead of time on install (faster first start). |
| **Read a crash report** | Put a crash report from the app in `crash-reports/` and push: the run decodes it into real class and line names. |

Run the tests locally:

```bash
cd pipeline && pip install -r requirements.txt && python -m pytest -q tests
./gradlew :core:test :app:testReleaseUnitTest   # requires the Android SDK
```

## Notes
* Videos play in YouTube's official embedded player, as YouTube's terms require: ads are not blocked and nothing is downloaded.
* Some channels disable embedding. Those episodes show an **Open in YouTube** button.
* This product uses the TMDB API but is not endorsed or certified by TMDB.
* Some posters, stories and details come from elCinema.com (read politely: about one page a second, cached for weeks), Wikidata (CC0) and Arabic Wikipedia (CC BY-SA).
* Open-source licences of the libraries and fonts are listed in the app under **Settings → Open-source licences**.

## Author

Made by **[xgurux90](https://github.com/xgurux90)**.

## License

Copyright © 2026 xgurux90

This program is free software: you can redistribute it and/or modify it under the terms of the
GNU Affero General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version. See [LICENSE](LICENSE).

Bundled fonts (IBM Plex Sans Arabic, Aref Ruqaa) are under the SIL Open Font License 1.1
(see [`licenses/`](licenses/) and [`app/licenses/`](app/licenses/)).
