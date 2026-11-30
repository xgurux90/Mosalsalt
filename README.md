# Mosalsalat · مسلسلات

A personal Android app that collects full **Syrian, Egyptian and Jordanian TV series**
from official YouTube channels, organizes them into series → seasons → episodes, and plays
them with YouTube's official player. Everything runs on free services.

## Features

| | |
|---|---|
| **Catalog** | Built every day from a curated list of official channels ([`pipeline/channels.yaml`](pipeline/channels.yaml)). Each playlist (or a channel's uploads) becomes a series. Episode numbers are read from titles such as "الحلقة 12", "الحلقة الثانية عشر", "ح 12" and "Episode 12", so episodes appear in the right order even when the playlist is out of order. Promos and clips are skipped. |
| **Three sections** | Home has tabs for **مسلسلات** (drama series), **برامج** (TV programmes: talk shows, religious programmes, cooking, فوازير, games and pranks, kids' programmes, sports, documentaries) and **كرتون** (classic Arabic-dubbed cartoons). Programme episodes are dated and listed newest first. Channels and search phrases in `channels.yaml` can set `kind: show` or `kind: cartoon`. |
| **Auto-discovery** | Each day the job also runs about 25 YouTube searches (such as "مسلسل سوري كامل", "مسلسل صعيدي كامل" or "مسلسل بدوي أردني") and moves further through the results on each run. Every playlist it finds is checked, and only real series are kept: numbered, full-length episodes, no clips or promos. A channel with 3 or more real series is then scanned completely. |
| **Details** | Posters, story, cast, directors, year and rating come from TMDB. Cast is also read from "بطولة: …" lines in video descriptions. |
| **Categories** | Country (Syria / Egypt / Jordan first), genre (social, comedy, Levantine period/شامي, Bedouin, historical, crime …), **Ramadan season** (Ramadan 2024, 2025 …), era/decade, channel, actor/director, airing vs. complete. Sort by recently updated, newest, oldest, rating, A–Z or most episodes. |
| **Search** | Arabic-aware: ignores diacritics and أ/إ/آ/ا, ة/ه, ى/ي differences, tolerates typos, and understands English letters and Arabizi (`bab al hara`, `day3a day3a`). Searches titles, actors, directors and channels, and can be combined with the filters above. |
| **Watching** | Continue watching across all series, resume from the exact second, autoplay the next episode with a 10-second countdown, per-episode progress bars and watched marks, *My List*, and watch history. |
| **On the TV** | **Watch on TV** opens the episode in the YouTube app at the same position, with the season playlist. Tap the Cast icon there and pick your Android TV; YouTube keeps playing the rest of the season on the TV. This is free and needs no setup. |
| **Notifications** | Checks for new episodes of the series in *My List* about every 8 hours. **Remind me** on a series that is airing also checks shortly after its usual airing time. |
| **Popular now** | "Most watched this week" (Top 10 from YouTube view counts), "Loved it" / "Not for me" to tune suggestions, and when new episodes usually air. |
| **Android TV app** | A full TV interface for the remote, with profiles (kids profile with a parent PIN), video quality and subtitle settings, and a "Continue watching" row on the TV home screen. |
| **Phone and TV sync** | Pair the phone with the TV once (6-digit code in the TV's Settings); My List, progress, ratings and reminders then sync by themselves over the home Wi-Fi. Nothing leaves the home network. |
| **Older devices** | Runs on Android 5.0 and newer. |
| **UI** | Arabic by default (right-to-left), with English available in Settings. Dark theme. |

## One-time setup (about 10 minutes, all free)

### 1. Get a YouTube API key
1. Go to <https://console.cloud.google.com/>, then create a project (any name).
2. Open **APIs & Services → Library**, search for **YouTube Data API v3**, and click **Enable**.
3. Open **APIs & Services → Credentials → Create credentials → API key**, then copy the key.
   No billing account is needed. The free quota is 10,000 units per day, and the builder stays under that.

### 2. (Recommended) Get a TMDB key for posters and cast
Create a free account at <https://www.themoviedb.org/>, then go to **Settings → API** and request a
developer key. Either the "API Key" or the "API Read Access Token" works.

### 3. Add both keys to this repository
On GitHub, open **Settings → Secrets and variables → Actions → New repository secret**:

* `YOUTUBE_API_KEY` (required)
* `TMDB_API_KEY` (optional)

### 4. Build the catalog
Open **Actions → Catalog → Run workflow**. The job then runs on its own every day.
The first run can take a few days of quota to cover every channel, because it continues where it stopped.
Each run writes `REPORT.md` on the `catalog` branch. The report lists how many series each channel
produced and any channel handles that could not be found.

### 5. Install the app on the phone (Galaxy S10+, Android 12)
Every successful build is published under **Releases**. On the phone, open the newest release,
download `Mosalsalat-x.y.z.apk` and allow *Install unknown apps* when asked.
New versions install over the old one, and your progress is kept.

### 6. Where the app gets the catalog
The app downloads `catalog.json.gz` from the `catalog` branch of this (public) repository; no token is needed.
The catalog job runs fully once a day and quickly four more times a day to pick up new episodes.

Each APK also contains a copy of the catalog from the time it was built, so the app works even before this step.

## Adding, removing and hiding series
Everything is in [`pipeline/channels.yaml`](pipeline/channels.yaml):

* `channels`: channels to scan completely. Each entry takes an `id` (UC…), a `handle` (@name) or a legacy
  `username`, plus the `countries` to use when TMDB has no data. Entries marked `# unverified handle` are
  best guesses; the daily report shows whether each one resolved.
* `playlists`: individual series playlists.
* `discovery`: the search phrases used to find new series automatically, and how many searches to run per day.
* `blocked_channels` / `blocked_playlists`: hide anything you don't want. Discovery can also pick up
  unofficial re-uploads, and the report lists every channel it found, so these lists are how you remove one.

When the same series appears in several places, the app prefers the copy from your own channel list, and then the one with the most episodes.

## Project layout

```
pipeline/   Python catalog builder (YouTube Data API + TMDB) and its tests
core/       Pure-Kotlin models, Arabic search, categories (unit-tested on the JVM)
app/        Android app (Kotlin, Jetpack Compose, Material 3)
.github/    CI: daily catalog job, APK build + release
```

Run the tests locally:

```bash
cd pipeline && pip install -r requirements.txt && python -m pytest -q tests
./gradlew :core:test          # requires the Android SDK for the full project
```

## Notes
* Videos play in YouTube's official embedded player, as YouTube's terms require: ads are not blocked and nothing is downloaded.
* Some channels disable embedding. Those episodes show an **Open in YouTube** button.
* This product uses the TMDB API but is not endorsed or certified by TMDB.

## Author

Made by **[xgurux90](https://github.com/xgurux90)**.

## License

Copyright © 2026 xgurux90

This program is free software: you can redistribute it and/or modify it under the terms of the
GNU Affero General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version. See [LICENSE](LICENSE).

Bundled fonts (IBM Plex Sans Arabic, Aref Ruqaa) are under the SIL Open Font License 1.1
(see `app/licenses/` and `licenses/`).
