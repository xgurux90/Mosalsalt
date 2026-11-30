# Mosalsalat · مسلسلات

A personal Android app, for phones and Android TV, that collects full **Syrian, Egyptian and
Jordanian TV series**, TV programmes and classic Arabic-dubbed cartoons from official YouTube
channels. It organizes them into series → seasons → episodes and plays them with YouTube's
official player. Everything runs on free services.

## Features

| | |
|---|---|
| **Catalog** | Built from a curated list of official channels ([`pipeline/channels.yaml`](pipeline/channels.yaml)). Each playlist (or a channel's uploads) becomes a series. Episode numbers are read from titles such as "الحلقة 12", "الحلقة الثانية عشر", "ح 12" and "Episode 12", so episodes appear in the right order even when the playlist is out of order. Promos and clips are skipped. |
| **Three sections** | Home has tabs for **مسلسلات** (drama series), **برامج** (TV programmes: talk shows, religious programmes, cooking, فوازير, games and pranks, kids' programmes, sports, documentaries) and **كرتون** (classic Arabic-dubbed cartoons). Programme episodes are dated and listed newest first. |
| **Auto-discovery** | The daily job searches YouTube for more series: known titles from TMDB and Wikidata that aren't in the app yet, plus search phrases such as "مسلسل سوري كامل" or "مسلسل بدوي أردني". Only real series are kept: numbered, full-length episodes, no clips or promos. |
| **New episodes, fast** | A full catalog update runs once a day, and quick updates run four more times a day. A quick update checks the channels' free RSS feeds and fetches only channels with new uploads. |
| **Details** | Posters, story, cast, directors, year and rating come from TMDB, and for series TMDB doesn't know, from [elCinema](https://elcinema.com), Wikidata and Arabic Wikipedia. Cast is also read from "بطولة: …" lines in video descriptions. |
| **Categories** | Country (Syria / Egypt / Jordan first), genre (social, comedy, Levantine period/شامي, Bedouin, historical, crime …), **Ramadan season**, decade, channel, actor/director, airing vs. complete. Sort by recently updated, newest, oldest, rating, A–Z or most episodes. |
| **Search** | Arabic-aware: ignores diacritics and أ/إ/آ/ا, ة/ه, ى/ي differences, tolerates typos, and understands English letters and Arabizi (`bab al hara`, `day3a day3a`). Searches titles, actors, directors and channels. |
| **Popular now** | **Most watched this week** (a Top 10 from YouTube view counts), "Because you watched" and "Because you loved" rows. **Loved it** / **Not for me** buttons tune the suggestions. |
| **Watching** | Continue watching, resume from the exact second, autoplay the next episode with a countdown, skip intro, playback speed, sleep timer, picture-in-picture, subtitles (Arabic/English), *My List*, history and viewing stats. One player is kept ready, so episodes start quickly. |
| **Airing series** | Shows when new episodes usually air (e.g. "Mon, Thu · about 9:00 PM", in your time zone). **Remind me** sends a notification when a new episode is out. |
| **Notifications** | New episodes of series in *My List* (checked about every 8 hours) and of reminded series (checked shortly after their usual airing time). |
| **Android TV app** | A full interface for the remote: profiles with their own lists (a kids profile can be locked with a parent PIN), video quality setting (480p/720p/1080p), H.264 playback for older TVs, "Play in the YouTube app" for TVs with an outdated web player, and a **Continue watching** row on the TV home screen. |
| **Phone and TV sync** | Pair the phone with the TV once with a 6-digit code. After that, My List, progress, ratings and reminders sync by themselves over the home Wi-Fi. Nothing leaves the home network. |
| **Watch on TV** | From the phone, **Watch on TV** opens the episode in the YouTube app at the same position; Cast it to any TV from there. |
| **Extras** | Home-screen widget, backup and restore, light/dark/black themes, and a dedication page. |
| **Languages** | Arabic by default (right-to-left), with English available in Settings. |
| **Devices** | Android 5.0 and newer, phones, tablets and Android TV / Google TV. |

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
A full run that runs out of time or quota continues where it stopped the next day.
Each run writes `REPORT.md` on the `catalog` branch, with the number of titles, quota used,
series per channel, discovery results and anything that went wrong.

### 5. Install the app
Every successful build is published under **Releases**. Builds of `main` are the latest
release; builds of other branches are marked *pre-release*. On the phone or TV, download
`Mosalsalat-x.y.z.apk` and allow *Install unknown apps* when asked. New versions install over
the old one, and your progress is kept.

On a TV, the easiest way is a file manager or "Downloader" app, or send the APK from the phone.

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
The app downloads `catalog.json.gz` (about 7 MB) from the `catalog` branch of this public
repository; no token is needed. It refreshes in the background about every 8 hours.
Each APK also contains a copy of the catalog from the time it was built, so the app works
even before the first download.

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
and then the one with the most episodes.

## Project layout

```
pipeline/   Python catalog builder (YouTube Data API, RSS feeds, TMDB, Wikidata) and its tests
core/       Pure-Kotlin models, Arabic search, categories, suggestions (unit-tested on the JVM)
app/        Android app (Kotlin, Jetpack Compose, Material 3) for phones and Android TV
  data/       catalog download, user data, profiles, phone-TV sync, TV home-screen row
  ui/         phone screens; ui/tv/ the TV interface
.github/    CI: catalog job (daily + quick runs), APK build, Lint report and release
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
