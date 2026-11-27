# Mosalsalat · مسلسلات

A personal Android app that collects full **Syrian, Egyptian and Jordanian TV series**
from official YouTube channels, organizes them into series → seasons → episodes, and plays
them with YouTube's official player. Everything runs on free services.

## Features

| | |
|---|---|
| **Catalog** | Built every day from a curated list of official channels ([`pipeline/channels.yaml`](pipeline/channels.yaml)). Each playlist (or a channel's uploads) becomes a series. Episode numbers are read from titles such as "الحلقة 12", "الحلقة الثانية عشر", "ح 12" and "Episode 12", so episodes appear in the right order even when the playlist is out of order. Promos and clips are skipped. |
| **Details** | Posters, story, cast, directors, year and rating come from TMDB. Cast is also read from "بطولة: …" lines in video descriptions. |
| **Categories** | Country (Syria / Egypt / Jordan first), genre (social, comedy, Levantine period/شامي, Bedouin, historical, crime …), **Ramadan season** (Ramadan 2024, 2025 …), era/decade, channel, actor/director, airing vs. complete. Sort by recently updated, newest, oldest, rating, A–Z or most episodes. |
| **Search** | Arabic-aware: ignores diacritics and أ/إ/آ/ا, ة/ه, ى/ي differences, tolerates typos, and understands English letters and Arabizi (`bab al hara`, `day3a day3a`). Searches titles, actors, directors and channels, and can be combined with the filters above. |
| **Watching** | Continue watching across all series, resume from the exact second, autoplay the next episode with a 10-second countdown, per-episode progress bars and watched marks, *My List*, and watch history. |
| **On the TV** | **Watch on TV** opens the episode in the YouTube app at the same position, with the season playlist. Tap the Cast icon there and pick your Android TV; YouTube keeps playing the rest of the season on the TV. This is free and needs no setup. |
| **Notifications** | Checks for new episodes of the series in *My List* about every 8 hours. |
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

### 6. Private repository?
The app downloads `catalog.json` from the `catalog` branch. If this repository is **private**, choose one:

* make the repository public (it contains no secrets; the API keys stay in GitHub Secrets), **or**
* in GitHub, create a *fine-grained personal access token* for this repository only, with
  **Contents: Read-only**, and paste it into the app under **Settings → GitHub token**.

Each APK also contains a copy of the catalog from the time it was built, so the app works even before this step.

## Adding or removing channels
Edit [`pipeline/channels.yaml`](pipeline/channels.yaml). Each entry takes an `id` (UC…), a `handle` (@name)
or a legacy `username`, plus the `countries` to use when TMDB has no data. Entries marked
`# unverified handle` are best guesses. The daily report shows whether each one resolved.
Prefer official broadcaster or production-company channels.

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
