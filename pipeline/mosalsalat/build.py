"""Build ``catalog.json`` from the configured YouTube channels.

Usage::

    YOUTUBE_API_KEY=... TMDB_API_KEY=... python -m mosalsalat.build \
        --channels channels.yaml --state out/state.json --out out

The run is incremental: everything fetched is cached in ``state.json`` so the
next run only spends quota on playlists that changed. When the daily budget is
reached the run stops fetching, still writes a catalog from what it has and
continues the next day.
"""
from __future__ import annotations

import argparse
import gzip
import collections
import datetime as dt
import difflib
import hashlib
import json
import logging
import os
import re
import statistics
import sys
import time
from pathlib import Path

import cbor2
import yaml

from .arabic import has_arabic, normalize, to_western_digits
from . import chapters as chapter_marks
from .classify import (channel_country, clean_description, country_hints, detect_ramadan, detect_status, merge_genres,
                       shared_description)
from .curation import (apply_corrections, collapse_notes, load_corrections, internal_gaps, missing_numbers, needs_attention, gap_lines,
                       parse_issue, publish_guard, ranges, write_json)
from .discovery import Discovery
from .enrich import DUBBED, audio_of, describe, enrich, is_rerun
from .elcinema import (DATA_VERSION as ELCINEMA_DATA_VERSION, FOREIGN_VERSION as ELCINEMA_FOREIGN_VERSION, NEAR_VERSION as ELCINEMA_NEAR_VERSION, PEOPLE_VERSION as ELCINEMA_PEOPLE_VERSION, refresh_elcinema,
                       refresh_elcinema_extras, refresh_elcinema_genres)
from .feeds import Feeds
from .images import Pictures, merge_same_uploads, same_uploads
from .links import link_related, one_spelling, person_key
from .sources import (TmdbIndex, match_key, refresh_arwiki_summaries, refresh_tmdb_index, refresh_wikidata,
                      search_arwiki,
                      wikidata_details, wikidata_playlists, wikidata_titles)
from .names import known_dramas, original_names, hand_names
from .parsing import (
    KIND_CARTOON,
    KIND_SERIES,
    KIND_SHOW,
    cartoon_key,
    classify_kind,
    clean_cartoon_title,
    clean_show_title,
    is_cartoon,
    is_descriptor_only,
    show_genre,
    split_ordinal_suffix,
    looks_dubbed,
    split_trailing_season,
    title_variant,
    extract_series_title,
    looks_like_clip,
    LANG_EN,
    clean_english_cartoon_title,
    english_key,
    is_foreign_language,
    is_not_english_cartoon,
    looks_dated_english,
    episode_number,
    is_generic_name,
    looks_dated,
    is_compilation,
    is_drama_list,
    is_strong_clip,
    parse_episode_number,
    parse_part,
    rated_list_title,
    parse_season_number,
    parse_trailing_number,
    series_key,
)
from .ramadan import in_hourly_window, ramadan_info, refresh_announced
from .tmdb import Tmdb
from .youtube import QuotaExhausted, RateLimited, YouTube, best_thumb, parse_duration

log = logging.getLogger("mosalsalat")

CATALOG_VERSION = 1
MIN_EPISODES = 3
MIN_EPISODE_SECONDS = 8 * 60          # shorter videos are clips / promos
MIN_MEDIAN_SECONDS = 15 * 60
# per kind: (shortest episode kept, minimum median episode length)
KIND_SECONDS = {KIND_SERIES: (8 * 60, 15 * 60), "show": (5 * 60, 8 * 60), "cartoon": (3 * 60, 5 * 60)}
PLAYLIST_RECHECK_DAYS = 1
TMDB_FOUND_TTL = 30
TMDB_MISSING_TTL = 10
TMDB_CACHE_VERSION = 2
DETAILS_PER_RUN = 120_000     # video lookups per run (50 per unit): finishes the backlog in ~2 days
RECHECK_PER_RUN = 25_000      # old videos re-checked per run (~500 units)
SEARCH_RESERVE = 1_500        # quota kept back from searching
NEW_PLAYLIST_DAYS = 3          # a newly read playlist gets its details until it is judged
OTHER_PLAYLIST_RECHECK_DAYS = 30
REFRESH_FLOOR = 3_600         # stop re-reading channels below this, so ~31 searches can still run
DAILY_QUOTA = 9_500           # all runs of one quota day together stay under YouTube's 10,000
FULL_BUDGET = 6_800           # the daily full run; the rest is for the quick runs during the day
QUICK_BUDGET = 600            # a quick run: new episodes of channels with fresh uploads only
QUICK_DETAILS = 10_000        # video lookups in a quick run (newest first, ~200 units)
ELCINEMA_PER_RUN = 400          # series looked up on elCinema per day (about 3 pages each, 1 s apart)
PROGRAMME_TEXT_RETRY_DAYS = 90   # programmes whose episodes shared no description: asked again after this
PROGRAMME_TEXTS_PER_RUN = 1200  # programmes and series whose newest episodes are read for a description (1 unit per 50 videos)
ELCINEMA_GENRES_PER_RUN = 400   # work pages read again for their genres (older entries)
ELCINEMA_PROGRAMME_VIEWS = 5_000_000   # programmes watched less than this wait until every drama was looked up
ELCINEMA_MINUTES = 12
ELCINEMA_EXTRAS_PER_RUN = 500   # episode lists and actor photos (one page each)
ELCINEMA_EXTRAS_MINUTES = 9
ARWIKI_SEARCH_PER_RUN = 250    # Arabic Wikipedia searches for series Wikidata doesn't link
ARWIKI_PER_RUN = 300           # Arabic Wikipedia summaries fetched per day (free, polite)
RECENT_VIEWS_DAYS = 60        # series with an episode in this many days get daily view counts
VIEWS_PER_RUN = 30_000        # at most ~600 units a day for those counts
ROTATE_DAYS = 7               # channels without feed news are still re-read this often
LOW_YIELD = 3                 # fewer playlist series than this: also group the channel's uploads
NEW_UPLOAD_CHANNELS_PER_RUN = 8
UPLOADS_FIRST_PAGES = 60      # 3,000 newest uploads on a channel's first read
MISSING_MAX = 12               # more missing episodes than this: not searched for one by one
MISSING_SEARCHES_PER_RUN = 10  # YouTube searches (100 units each) for missing episodes per full run
GAP_SEARCHES_PER_RUN = 16     # searches for a whole upload of a series with many gaps (100 units each)
QUICK_GAP_SEARCHES = 4        # ...and in a quick run after the day's full run, from what that left
IDLE_REST_DAYS = 60           # a channel that was read and gives the catalog nothing is read this rarely
MISSING_RETRY_DAYS = 30
ARAB_COUNTRIES = {"SY", "EG", "JO", "LB", "PS", "IQ", "SA", "KW", "AE", "QA", "BH", "OM", "MA", "TN", "DZ"}
GENERIC_TITLES = {"كوميديه", "كوميدي", "تاريخيه", "تاريخي", "قديمه", "قديم", "حلقات", "الحلقات", "رمضان",
                  "افلام", "فيلم", "اجتماعي", "بدوي", "جديد", "جديده", "كامل", "كامله", "مسلسلات", "مسلسل",
                  "دراما", "سوري", "مصري", "اردني", "خليجي", "عربي", "series", "drama"}


def _today() -> dt.date:
    return dt.datetime.now(dt.timezone.utc).date()


def _epoch(iso: str | None) -> int:
    if not iso:
        return 0
    try:
        return int(dt.datetime.fromisoformat(iso.replace("Z", "+00:00")).timestamp())
    except ValueError:
        return 0


def _date(epoch: int) -> dt.date | None:
    return dt.datetime.fromtimestamp(epoch, dt.timezone.utc).date() if epoch else None


_STARRING = re.compile(r"(?:بطولة|بطوله|تمثيل|starring)\s*[:：\-]?\s*(.+)", re.IGNORECASE)
_NAME_SPLIT = re.compile(r"\s*(?:[،,؛;|/\n]|\s-\s|\s+و\s+)\s*")


def extract_starring(description: str) -> list[str]:
    for line in (description or "").splitlines():
        m = _STARRING.search(line)
        if m:
            names = [n.strip(" .-–—:") for n in _NAME_SPLIT.split(m.group(1))]
            names = [n for n in names if 2 <= len(n) <= 30 and has_arabic(n) and len(n.split()) <= 4]
            return names[:10]
    return []


# ---------------------------------------------------------------------------
# State file (gzip: the plain JSON outgrew GitHub's 100 MB file limit)
# ---------------------------------------------------------------------------
def load_state(path: Path) -> dict:
    """Reads ``path`` (gzip if it ends in .gz); falls back to the plain / gzip sibling."""
    candidates = [path]
    if path.suffix == ".gz":
        candidates.append(path.with_suffix(""))
    else:
        candidates.append(path.with_name(path.name + ".gz"))
    for p in candidates:
        if not p.exists():
            continue
        if p.suffix == ".gz":
            with gzip.open(p, "rt", encoding="utf-8") as fh:
                return json.load(fh)
        return json.loads(p.read_text(encoding="utf-8"))
    return {}


def save_state(path: Path, state: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(state, ensure_ascii=False, separators=(",", ":"))
    if path.suffix == ".gz":
        with gzip.open(path, "wt", encoding="utf-8", compresslevel=6) as fh:
            fh.write(text)
    else:
        path.write_text(text, encoding="utf-8")


# ---------------------------------------------------------------------------
# Fetching
# ---------------------------------------------------------------------------
class Fetcher:
    def __init__(self, yt: YouTube, state: dict):
        self.yt = yt
        self.state = state
        state.setdefault("channels", {})
        state.setdefault("playlists", {})
        state.setdefault("uploads", {})
        state.setdefault("videos", {})
        state.setdefault("tmdb", {})
        state.setdefault("channelCheckedAt", {})
        self.report: list[str] = []

    def resolve_cached(self, cfg: dict) -> dict | None:
        return self.state["channels"].get(cfg.get("id") or cfg.get("handle") or cfg.get("username"))

    def resolve_channel(self, cfg: dict) -> dict | None:
        key = cfg.get("id") or cfg.get("handle") or cfg.get("username")
        cached = self.state["channels"].get(key)
        if cached:
            return cached
        ch = self.yt.channel_by(id=cfg.get("id"), handle=cfg.get("handle"), username=cfg.get("username"))
        if not ch:
            self.report.append(f"- ❌ could not resolve channel `{key}` ({cfg.get('name')})")
            return None
        rec = {
            "id": ch["id"],
            "title": ch["snippet"]["title"],
            "thumb": best_thumb(ch["snippet"].get("thumbnails")),
            "uploads": ch["contentDetails"]["relatedPlaylists"]["uploads"],
            "videoCount": int(ch.get("statistics", {}).get("videoCount", 0)),
            "country": ch["snippet"].get("country") or "",
        }
        self.state["channels"][key] = rec
        return rec

    def refresh_channel(self, ch: dict, mode: str) -> None:
        cid = ch["id"]
        if mode in ("playlists", "both"):
            for pl in self.yt.channel_playlists(cid):
                pid = pl["id"]
                count = pl["contentDetails"]["itemCount"]
                title = pl["snippet"]["title"]
                if count < MIN_EPISODES or looks_like_clip(title):
                    continue
                old = self.state["playlists"].get(pid)
                if old and old["itemCount"] == count and old.get("title") == title:
                    continue
                if old and not self.wanted_playlist(pid, old):
                    continue   # changed, but not one of ours: re-read at most monthly
                self.store_playlist(pl, channelId=cid, channelTitle=ch["title"])
        if mode in ("uploads", "both"):
            known = self.state["uploads"].get(cid, [])
            known_ids = {i[0] for i in known}
            # first read: the newest UPLOADS_FIRST_PAGES x 50 uploads; later reads stop at known ones
            items = self.yt.playlist_items(ch["uploads"], stop_at=known_ids or None,
                                           max_pages=200 if known_ids else UPLOADS_FIRST_PAGES)
            new = [self._item(i) for i in items if self._item(i) and i["contentDetails"]["videoId"] not in known_ids]
            self.state["uploads"][cid] = new + known
        self.state["channelCheckedAt"][cid] = _today().isoformat()

    def store_playlist(self, pl: dict, **extra) -> None:
        """Fetch a playlist's items and keep them in the state."""
        pid = pl["id"]
        items = self.yt.playlist_items(pid)
        old = self.state["playlists"].get(pid, {})
        rec = {
            "channelId": pl["snippet"].get("channelId", ""),
            "channelTitle": pl["snippet"].get("channelTitle", ""),
            "title": pl["snippet"]["title"],
            "description": (pl["snippet"].get("description") or "")[:600],
            "itemCount": pl["contentDetails"]["itemCount"],
            "items": [self._item(i) for i in items if self._item(i)],
            "starring": next((s for s in (extract_starring(i["snippet"].get("description", ""))
                                          for i in items[:3]) if s), []),
        }
        for k in ("origin", "countries", "kind", "lang"):
            if k in old:
                rec[k] = old[k]
        rec["at"] = _today().isoformat()
        rec.update(extra)
        self.state["playlists"][pid] = rec

    def wanted_playlist(self, pid: str, rec: dict) -> bool:
        """Whether a known playlist is worth quota: it is in the catalog, is waiting to be
        judged, was read in the last few days (new), or hasn't been re-read for a month.
        Channels' other playlists (talk-show clips, songs...) change daily and would eat
        the quota otherwise."""
        in_catalog = self.state.get("lastPlaylists")
        if not in_catalog:            # no catalog yet: everything counts
            return True
        if pid in self._catalog_set() or pid in set(self.state.get("discovery", {}).get("pending", [])):
            return True
        at = rec.get("at")
        if not at:
            return False
        age = (_today() - dt.date.fromisoformat(at)).days
        return age <= NEW_PLAYLIST_DAYS or age >= OTHER_PLAYLIST_RECHECK_DAYS

    def _catalog_set(self) -> set[str]:
        key = len(self.state.get("lastPlaylists", []))
        if getattr(self, "_cat_key", None) != key:
            self._cat_key = key
            self._cat = set(self.state.get("lastPlaylists", []))
        return self._cat

    def refresh_extra_playlists(self, wanted: dict[str, dict]) -> None:
        """Hand-picked and discovered playlists: re-fetch the ones whose size changed
        (1 unit per 50 playlists to check)."""
        if not wanted:
            return
        for pl in self.yt.playlists_by_id(sorted(wanted)):
            pid = pl["id"]
            old = self.state["playlists"].get(pid)
            if old and old["itemCount"] == pl["contentDetails"]["itemCount"]:
                old.update({k: v for k, v in wanted[pid].items()})
                continue
            self.store_playlist(pl, **wanted[pid])

    @staticmethod
    def _item(i: dict) -> list | None:
        sn = i.get("snippet", {})
        title = sn.get("title", "")
        if title in ("Deleted video", "Private video") or i.get("status", {}).get("privacyStatus") == "private":
            return None
        return [i["contentDetails"]["videoId"], title, sn.get("position", 0),
                _epoch(i["contentDetails"].get("videoPublishedAt") or sn.get("publishedAt"))]

    def fetch_details_for(self, ids: list[str]) -> None:
        """Look up length / embeddable for specific videos (1 unit per 50)."""
        missing = sorted({v for v in ids if v not in self.state["videos"]})
        log.info("fetching details for %d queued videos", len(missing))
        self._store_details(missing)

    def _store_details(self, ids: list[str]) -> None:
        found = set()
        views = self.state.setdefault("views", {})
        kids = self.state.setdefault("kidsVideos", {})
        marks = self.state.setdefault("chapters", {})
        for v in self.yt.videos(ids):
            found.add(v["id"])
            # Recap / opening titles / end credits times, when the description lists them.
            if found_marks := chapter_marks.parse(v["snippet"].get("description", ""),
                                                  parse_duration(v["contentDetails"].get("duration"))):
                marks[v["id"]] = found_marks
            else:
                marks.pop(v["id"], None)
            self.state["videos"][v["id"]] = [
                parse_duration(v["contentDetails"].get("duration")),
                1 if v.get("status", {}).get("embeddable", True) else 0,
                _epoch(v["snippet"].get("publishedAt")),
            ]
            count = (v.get("statistics") or {}).get("viewCount")
            if count is not None:
                views[v["id"]] = int(count)
            # YouTube's own "made for kids" mark (set by the uploader, checked by YouTube).
            if (v.get("status") or {}).get("madeForKids"):
                kids[v["id"]] = 1
            else:
                kids.pop(v["id"], None)
        for v in ids:
            if v not in found:  # deleted / private
                self.state["videos"][v] = [0, 0, 0]
                views.pop(v, None)
                marks.pop(v, None)
                kids.pop(v, None)

    def missing_details(self) -> list[str]:
        """Videos whose length / playability is unknown, newest series first."""
        videos = self.state["videos"]
        in_catalog = set(self.state.get("lastPlaylists", []))
        lists = []
        for pid, pl in self.state["playlists"].items():
            if not self.wanted_playlist(pid, pl):
                continue   # not shown in the app: its videos' lengths don't matter
            newest = max((i[3] for i in pl["items"]), default=0)
            lists.append((pid in in_catalog, newest, [i[0] for i in pl["items"]]))
        for items in self.state["uploads"].values():
            ids = [i[0] for i in items if parse_episode_number(i[1]) is not None and not looks_like_clip(i[1])]
            lists.append((True, max((i[3] for i in items), default=0), ids))
        out, seen = [], set()
        # Episodes the app shows first. (A programme joined from several playlists has no
        # playlist of its own in the catalog, so its videos are listed one by one.)
        for v in self.state.get("lengthsWanted", []):
            if v not in videos and v not in seen:
                seen.add(v)
                out.append(v)
        # then series already in the catalog, newest first
        for _, _, ids in sorted(lists, key=lambda x: (not x[0], -x[1])):
            for v in ids:
                if v not in videos and v not in seen:
                    seen.add(v)
                    out.append(v)
        return out

    def fetch_missing_details(self, max_videos: int) -> int:
        """Look up length / playability of up to ``max_videos`` videos (1 unit per 50)."""
        ids = self.missing_details()[:max_videos]
        if ids:
            log.info("fetching details for %d videos (%d still unknown)", len(ids), len(self.missing_details()))
            self._store_details(ids)
        return len(ids)

    def recheck_videos(self, max_videos: int) -> int:
        """Re-reads a rotating slice of known videos, so deleted ones or ones that stopped
        playing inside apps leave the catalog (a full round takes about a week)."""
        known = sorted(v for v, d in self.state["videos"].items() if d != [0, 0, 0])
        if not known:
            return 0
        st = self.state.setdefault("videoCheck", {"cursor": 0})
        start = st.get("cursor", 0) % len(known)
        ids = (known[start:] + known[:start])[:max_videos]
        self._store_details(ids)
        st["cursor"] = (start + len(ids)) % len(known)
        return len(ids)

    def recent_catalog_videos(self, days: int = RECENT_VIEWS_DAYS) -> list[str]:
        """Episodes of catalog playlists that got a new episode in the last [days] days
        (what "most watched this week" is about), newest playlists first."""
        cutoff = time.time() - days * 86_400
        catalog = self._catalog_set()
        recent = []
        for pid in catalog:
            items = self.state["playlists"].get(pid, {}).get("items") or []
            newest = max((i[3] for i in items if len(i) > 3 and i[3]), default=0)
            if newest >= cutoff:
                recent.append((newest, [i[0] for i in items]))
        recent.sort(key=lambda r: -r[0])
        return [v for _, ids in recent for v in ids if self.state["videos"].get(v, [0, 0, 0]) != [0, 0, 0]]

    def refresh_views(self, max_videos: int) -> int:
        """Daily view counts for recent series (1 unit per 50 videos), for the weekly Top 10."""
        ids = self.recent_catalog_videos()[:max_videos]
        self._store_details(ids)
        return len(ids)

    def channels_with_news(self, feeds: Feeds, channel_ids: list[str]) -> set[str]:
        """Channels whose free RSS feed shows uploads we haven't seen (no quota used)."""
        known = set(self.state["videos"])
        for pl in self.state["playlists"].values():
            known.update(i[0] for i in pl["items"])
        for items in self.state["uploads"].values():
            known.update(i[0] for i in items)
        seen = self.state.setdefault("feedSeen", {})
        changed = set()
        for cid, feed in feeds.channels(channel_ids).items():
            if feed is None:
                continue
            ids = [v for v, _ in feed]
            if any(v not in known and v not in set(seen.get(cid, [])) for v in ids):
                changed.add(cid)
            seen[cid] = ids
        return changed

    def search_missing(self, wanted: list[dict], today: dt.date, max_searches: int) -> int:
        """Looks on YouTube for episodes a series is missing ("مسلسل X الحلقة 12"): an upload
        whose title names the series and one of the missing numbers fills that gap.
        state['foundEpisodes'][key][season][n] = videoId. Returns how many were found."""
        searched = self.state.setdefault("missingSearched", {})
        store = self.state.setdefault("foundEpisodes", {})
        found_ids: list[str] = []
        done = 0
        for w in wanted:
            if done >= max_searches:
                break
            slot = f"{w['key']}|{w['season']}"
            last = searched.get(slot) or searched.get(w["key"])
            if isinstance(last, str):
                last = {"at": last, "tried": []}
            tried = set(last.get("tried", [])) if last else set()
            have = set(map(int, store.get(w["key"], {}).get(str(w["season"]), {})))
            left = [n for n in w["n"] if n not in have and n not in tried]
            if not left:   # every number asked about once: start over after a while
                if last and (today - dt.date.fromisoformat(last["at"])).days < MISSING_RETRY_DAYS:
                    continue
                left, tried = [n for n in w["n"] if n not in have], set()
            if not left:
                continue
            if last and last["at"] == today.isoformat():
                continue
            n_ask = left[0]
            part = f" الجزء {w['season']}" if w["season"] > 1 else ""
            try:
                data = self.yt.search_videos(f"مسلسل {w['title']}{part} الحلقة {n_ask}")
            except RateLimited:
                break
            done += 1
            searched[slot] = {"at": today.isoformat(), "tried": sorted(tried | {n_ask})}
            want = set(w["n"]) - have
            for item in data.get("items", []):
                vid = item.get("id", {}).get("videoId")
                title = (item.get("snippet") or {}).get("title") or ""
                n = parse_episode_number(title)
                if not vid or n not in want or looks_like_clip(title) or is_compilation(title):
                    continue
                if series_key(extract_series_title(title)) != w["key"].split("#")[0]:
                    continue
                if (parse_season_number(title) or 1) != w["season"]:
                    continue
                store.setdefault(w["key"], {}).setdefault(str(w["season"]), {}).setdefault(str(n), vid)
                want.discard(n)
                found_ids.append(vid)
        if found_ids:
            self.fetch_details_for(found_ids)
        log.info("missing episodes: %d searches, %d found", done, len(found_ids))
        return len(found_ids)

    def fill_channel_countries(self) -> int:
        """The country each channel gives on YouTube, for channels read before it was kept
        (1 unit per 50 channels)."""
        todo = {c["id"]: c for c in self.state["channels"].values() if "country" not in c}
        if not todo:
            return 0
        got = {ch["id"]: (ch.get("snippet") or {}).get("country") or "" for ch in self.yt.channels(sorted(todo))}
        for cid, rec in todo.items():
            rec["country"] = got.get(cid, "")
        return len(todo)

    def fetch_programme_texts(self, wanted: dict[str, list[str]], today: dt.date) -> int:
        """A programme's description from what its newest episodes' descriptions share
        (1 unit per 50 videos): state['programmeTexts'][key] = {at, text, starring}. Dramas too,
        when nobody else tells their story or cast."""
        store = self.state.setdefault("programmeTexts", {})
        ids = sorted({v for vids in wanted.values() for v in vids})
        if not ids:
            return 0
        descs = {v["id"]: (v.get("snippet") or {}).get("description", "") for v in self.yt.videos(ids)}
        for key, vids in wanted.items():
            said = [descs.get(v, "") for v in vids]
            store[key] = {"at": today.isoformat(), "text": shared_description(said),
                          "starring": next((names for d in said if (names := extract_starring(d))), [])}
        return len(wanted)

    def fetch_video_details(self) -> None:
        wanted = set()
        for pl in self.state["playlists"].values():
            wanted.update(i[0] for i in pl["items"])
        for items in self.state["uploads"].values():
            for i in items:
                n = parse_episode_number(i[1])
                if n is not None and not looks_like_clip(i[1]):
                    wanted.add(i[0])
        missing = sorted(v for v in wanted if v not in self.state["videos"])
        log.info("fetching details for %d videos", len(missing))
        self._store_details(missing)


# ---------------------------------------------------------------------------
# Series assembly
# ---------------------------------------------------------------------------
def _majority(values: list, min_share: float):
    vals = [v for v in values if v]
    if not vals:
        return None
    (val, n), = collections.Counter(vals).most_common(1)
    return val if n / len(values) >= min_share else None


def _split_in_parts(rows: list[dict]) -> list[dict]:
    """Episodes uploaded in pieces ("Episode 05 Partie 02"): all pieces, in order, one after
    another (a season listed by episode number alone would show only the first piece of each).
    [] when hardly any episodes are in pieces."""
    pieces: dict[int, dict[int, dict]] = collections.defaultdict(dict)
    for r in sorted(rows, key=lambda r: r["pos"]):
        if (part := parse_part(r.get("title") or "")) and r["n"] > 0:
            pieces[r["n"]].setdefault(part, r)
    several = {n for n, p in pieces.items() if len(p) >= 2}
    whole = {r["n"] for r in rows if not parse_part(r.get("title") or "")}
    # (a few episodes in pieces count too, when there is no upload of them in one piece)
    if len(several) < 0.5 * len({r["n"] for r in rows}) and (len(several) < 3 or several & whole):
        return []
    for r in rows:
        if r["n"] > 0 and r["n"] not in pieces:
            pieces[r["n"]][1] = r   # this one was uploaded whole
    ordered = [pieces[n][p] for n in sorted(pieces) for p in sorted(pieces[n])]
    for idx, r in enumerate(ordered, 1):
        r["n"] = idx
        r["guess"] = True
    return ordered


def _order_episodes(rows: list[dict]) -> list[dict]:
    numbered = [r for r in rows if r["n"] is not None]
    if len(numbered) >= 0.6 * len(rows):
        top = max((r["n"] for r in numbered if r["n"] > 0), default=0)
        for r in rows:
            if r["n"] == -1:
                r["n"] = top + 1
        if split := _split_in_parts(numbered):
            return split
        seen: dict[int, dict] = {}
        rest = []
        for r in sorted(rows, key=lambda r: r["pos"]):
            if r["n"] is None:
                rest.append(r)
            elif r["n"] not in seen:
                seen[r["n"]] = r
        ordered = [seen[k] for k in sorted(seen)]
        # unnumbered items (bonus / special episodes) follow in playlist order,
        # numbered after the last real episode
        nxt = max((r["n"] for r in ordered), default=0)
        for r in rest:
            nxt += 1
            r["n"] = nxt
            r["guess"] = True   # numbered by place: not matched with other uploads' episode numbers
        return ordered + rest
    ordered = sorted(rows, key=lambda r: r["pos"])
    for idx, r in enumerate(ordered, 1):
        r["n"] = idx
        r["guess"] = True
    return ordered


def _numbers_in_name(rows: list[dict]) -> None:
    """"100 سؤال - حلقة مع ...": the same number in most titles, and it is part of the name,
    is not the episode number (episode_number looks again without the name)."""
    common = collections.Counter(r["n"] for r in rows if r["n"] is not None).most_common(1)
    if not common or common[0][1] < max(2, 0.6 * len(rows)):
        return
    n = common[0][0]
    for r in rows:
        if r["n"] == n and r["t"] and str(n) in normalize(r["t"]).split():
            r["n"] = episode_number(r["title"], r["t"])


LATIN_LIST = 0.7     # this share of a list's titles without Arabic letters ...
DATED_LIST = 0.5     # this share of titles naming an air date: a programme, not a series
_ENGLISH_WORDS = re.compile(r"\b(?:the|and|of|with|best|moments|funny|kids|for|my|your|official|compilation|cartoons?)\b", re.I)
STRAYS: collections.Counter = collections.Counter()   # what drop_strays left out, for the report
LONG_EPISODE = 2.5     # this many times the season's typical length: several episodes in one video
SHORT_EPISODE = 0.4    # this share of it or less: a clip, not an episode
# Another dub than the Arabic one (or its original): "Tom & Jerry em Português", Hindi stories.
# Turkish isn't here: original Turkish series are listed as they are.
_OTHER_LANGUAGE = re.compile(
    r"portugu[eê]s|\bdeutsch\b|espa[ñn]ol|en fran[cç]ais|italiano|\bhindi\b|dublado|doblado|po polsku|"
    r"bahasa|[\u0900-\u097F]|[\u0400-\u04FF]",
    re.IGNORECASE,
)
_FULL_EPISODE = re.compile(r"كامل[ةه]?\b|بدون فواصل|full episode", re.IGNORECASE)
MAX_OTHER_SERIES = 0.3  # more "other series" rows than this: a mixed list if unnumbered, else names just vary


def drop_strays(rows: list[dict], kind: str, counts: collections.Counter | None = None,
                also: tuple[str, ...] = ()) -> list[dict]:
    """A season's videos without the ones that aren't one of its episodes: clips ("أقوى مشهد",
    promos), compilations ("الحلقات 1-5", a 3-hour video among 45-minute ones), and, in a
    numbered season, videos of another series or unnumbered videos without the series' name.
    [also]: other names of the same series (its original one: "La lola - Capitulo 104")."""
    if len(rows) < MIN_EPISODES or kind == KIND_SHOW:
        return rows   # programmes vary in length and name their guests, not the programme
    durations = [r["d"] for r in rows if r.get("d")]
    median = statistics.median(durations) if durations else 0
    compiled = [is_compilation(r["title"]) for r in rows]
    compiled_ok = sum(compiled) >= 0.5 * len(rows)   # the channel posts two episodes a video
    names = [series_key(r["t"]) if r.get("t") else "" for r in rows]
    main = _majority([n for n in names if n], 0.4)
    numbered = sum(1 for r in rows if r.get("n") is not None) >= 0.6 * len(rows)

    def other(name: str) -> bool:
        return bool(main and name and len(name) >= 3
                    and not (main in name or name in main or _similar(name, main)))

    others = sum(1 for n in names if other(n))
    if others > MAX_OTHER_SERIES * len(rows) and not numbered:
        if counts is not None:
            counts["mixed list"] += len(rows)
        return []   # unnumbered clips of several series ("السهرة كوميدي"): not one series' season
    other_ok = others <= MAX_OTHER_SERIES * len(rows)
    foreign = [bool(_OTHER_LANGUAGE.search(r["title"])) for r in rows]
    foreign_ok = sum(foreign) >= 0.5 * len(rows)   # the whole list is that language
    out = []
    for r, comp, name, lang in zip(rows, compiled, names, foreign):
        d = r.get("d") or 0
        why = None
        if lang and not foreign_ok:
            why = "other language"
        elif is_strong_clip(r["title"]) and not is_strong_clip(r.get("t") or ""):   # not "كواليس المدينة"
            why = "clip"
        elif comp and not compiled_ok and not is_compilation(r.get("t") or ""):
            why = "compilation"
        elif (len(rows) >= 5 and median >= 8 * 60 and d >= LONG_EPISODE * median
              and not _FULL_EPISODE.search(r["title"])):   # a whole episode among split parts stays
            why = "compilation"
        elif len(rows) >= 5 and median >= 10 * 60 and d and d <= SHORT_EPISODE * median:
            why = "clip"
        elif other_ok and other(name) and not any(len(a) >= 4 and a in name for a in also):
            why = "other series"
        elif numbered and r.get("n") is None and not name:
            why = "unnumbered"
        if why:
            if counts is not None:
                counts[why] += 1
            continue
        out.append(r)
    return out


UNNAMED_LIST = 0.3     # a list whose videos name its series less often than this, with no common name: not one series
SHARED_SERIES = 3      # a video in playlists of this many different series is no one's episode


_PLAIN_WORDS = {
    "الحلقه", "حلقه", "الحلقات", "حلقات", "كامله", "كامل", "مدبلج", "مدبلجه", "بالعربي", "بالعربيه", "العربيه", "عربي",
    "كرتون", "اطفال", "للاطفال", "الاطفال", "رسوم", "متحركه", "الموسم", "الجزء", "مسلسل", "فيلم", "جديد", "جديده",
    "episode", "episodes", "full", "cartoon", "cartoons", "kids", "children", "classic", "compilation", "official",
    "arabic", "season", "part", "minutes", "hour", "hours", "the", "and", "for", "with", "new", "best", "funny",
    "movie", "clip", "scene", "scenes", "video", "videos", "song", "songs", "show", "series", "channel", "family",
}


def _common_word(titles) -> bool:
    """Most of the videos share a name word ("Aşk", "ميراكولوس"), so they are one series even
    when its name isn't the list's ("العشق وماوي" of "Aşk ve Mavi 1. Bölüm" uploads)."""
    titles = list(titles)
    counts: collections.Counter = collections.Counter()
    for t in titles:
        words = {w for w in re.findall(r"\w+", normalize(t).lower()) if len(w) >= 3 and not w.isdigit()}
        counts.update(words - _PLAIN_WORDS)
    return bool(counts) and counts.most_common(1)[0][1] >= 0.6 * len(titles)


def shared_videos(playlists: dict) -> set[str]:
    """Videos that playlists of several different series all list ("كيكي", "ياماتو" and
    "ديفلمان" made of the same Tom & Jerry compilation): such a video is an episode of none
    of them, unless its own title names the series."""
    seen: dict[str, set[str]] = collections.defaultdict(set)
    for pl in playlists.values():
        key = series_key(extract_series_title(pl["title"]) or pl["title"])
        for item in pl.get("items", []):
            if len(seen[item[0]]) < SHARED_SERIES:
                seen[item[0]].add(key)
    return {v for v, keys in seen.items() if len(keys) >= SHARED_SERIES}


def english_cartoon_candidates(pid: str, pl: dict, videos: dict, trusted: bool,
                               shared: set[str] | frozenset = frozenset()) -> list[dict]:
    """Seasons of an English cartoon ("PAW Patrol | Season 1 Episode 5 | ..."). Numbered
    episodes of one show only: English kids' channels mostly post compilations and clips."""
    min_episode, min_median = KIND_SECONDS[KIND_CARTOON]
    rows = []
    for vid, title, pos, published in pl["items"]:
        dur, embeddable, vpub = videos.get(vid, [0, 1, 0])
        if (dur and dur < min_episode) or videos.get(vid) == [0, 0, 0]:
            continue
        if looks_like_clip(title) and parse_episode_number(title) is None:
            continue
        rows.append({
            "v": vid, "title": title, "pos": pos, "d": dur, "e": embeddable,
            "p": vpub or published, "n": parse_episode_number(title),
            "s": parse_season_number(title), "t": clean_english_cartoon_title(extract_series_title(title) or title),
        })
    EN_LISTS["read"] += 1
    if len(rows) < MIN_EPISODES:
        EN_LISTS["too few episodes"] += 1
        return []
    titles = [r["title"] for r in rows]
    if is_foreign_language(pl["title"]) or sum(1 for t in titles if is_foreign_language(t)) >= 0.4 * len(rows):
        EN_LISTS["other language"] += 1
        return []   # "Ganze Folge", "Episódio Completo": the same show dubbed for another country
    if sum(1 for t in titles if looks_dated_english(t)) >= 0.5 * len(rows):
        EN_LISTS["TV serial by air date"] += 1
        return []   # "Full Episode | 24th August, 2020": a daily live-action serial
    if is_not_english_cartoon(pl["title"]) or sum(1 for t in titles if is_not_english_cartoon(t)) >= 0.5 * len(rows):
        EN_LISTS["not a cartoon"] += 1
        return []   # live action (Power Rangers, classic Mr Bean), game or toy-building videos
    durations = [r["d"] for r in rows if r["d"]]
    if durations and not min_median <= statistics.median(durations) <= 40 * 60:
        EN_LISTS["clips or long compilations"] += 1
        return []   # clips, or films / hour-long compilations
    if sum(1 for r in rows if r["n"] is not None) < 0.5 * len(rows) and not trusted:
        EN_LISTS["episodes not numbered"] += 1
        return []
    name = _majority([english_key(r["t"]) for r in rows if r["t"]], 0.4)
    display = next((r["t"] for r in rows if r["t"] and english_key(r["t"]) == name), None) if name else None
    display = display or clean_english_cartoon_title(extract_series_title(pl["title"]) or pl["title"])
    if not display or is_compilation(display) or is_strong_clip(display):
        EN_LISTS["no show name"] += 1
        return []
    if is_not_english_cartoon(display):
        EN_LISTS["not a cartoon"] += 1
        return []
    key = english_key(display)
    if shared:
        before = len(rows)
        rows = [r for r in rows if r["v"] not in shared or key in english_key(r["title"])]
        if before - len(rows):
            STRAYS["shared with other series"] += before - len(rows)
        if len(rows) < 0.5 * before:
            EN_LISTS["other shows' videos"] += 1
            return []
    seasons = collections.Counter(r["s"] for r in rows if r["s"])
    groups: dict[int | None, list[dict]] = {}
    if len([x for x, c in seasons.items() if c >= MIN_EPISODES]) >= 2:
        for r in rows:
            groups.setdefault(r["s"], []).append(r)
    else:
        groups[parse_season_number(pl["title"]) or _majority([r["s"] for r in rows], 0.6)] = rows
    out = []
    for season, srows in groups.items():
        srows = drop_strays(srows, KIND_CARTOON, STRAYS)
        if len(srows) < MIN_EPISODES:
            continue
        out.append({
            "key": f"{LANG_EN}:{key}", "title": display, "season": season or 1, "kind": KIND_CARTOON,
            # the id as it was before spellings were merged ("Zig & Sharko" / "Zig and Sharko"),
            # so watch history and lists keep working
            "idKey": f"{LANG_EN}:{cartoon_key(display)}", "lang": LANG_EN, "playlistId": pid, "channelId": pl["channelId"], "source": "playlist",
            "variant": "", "texts": [pl["title"], pl.get("description", "")], "starring": [],
            "episodes": _order_episodes(srows),
        })
    EN_LISTS["accepted" if out else "too few episodes"] += 1
    return out


def season_candidates_from_playlist(pid: str, pl: dict, videos: dict, default_kind: str = KIND_SERIES,
                                    shared: set[str] | frozenset = frozenset(), lang: str | None = None,
                                    dramas: set[str] | frozenset = frozenset()) -> list[dict]:
    trusted = pl.get("origin") == "config"
    if (pl.get("lang") or lang) == LANG_EN:
        return english_cartoon_candidates(pid, pl, videos, trusted, shared)
    default_kind = pl.get("kind") or default_kind
    kind0 = classify_kind(extract_series_title(pl["title"]) or pl["title"], pl["title"], default=default_kind)
    if kind0 != KIND_CARTOON and is_cartoon(*[i[1] for i in pl["items"][:5]]):
        kind0 = KIND_CARTOON
    if kind0 is None:
        if not trusted:
            return []
        kind0 = default_kind
    if kind0 == KIND_SHOW and is_drama_list(pl["title"], [i[1] for i in pl["items"]],
                                             known=_is_known_drama(pl["title"], dramas)):
        kind0 = default_kind = KIND_SERIES   # a drama on a channel of programmes
    min_episode, min_median = KIND_SECONDS.get(kind0, KIND_SECONDS[KIND_SERIES])

    rows = []
    for vid, title, pos, published in pl["items"]:
        dur, embeddable, vpub = videos.get(vid, [0, 1, 0])
        if dur and dur < min_episode:
            continue
        if videos.get(vid) == [0, 0, 0]:
            continue
        if looks_like_clip(title) and parse_episode_number(title) is None:
            continue
        name = extract_series_title(title)
        rows.append({
            "v": vid, "title": title, "pos": pos, "d": dur, "e": embeddable,
            "p": vpub or published, "n": parse_episode_number(title),
            "s": parse_season_number(title), "t": name,
        })
    if len(rows) < MIN_EPISODES:
        return []
    _numbers_in_name(rows)
    rows = _without_pieces_of_whole(rows)
    _parts_are_not_seasons(rows)
    if (not trusted and sum(1 for r in rows if not has_arabic(r["title"])) >= LATIN_LIST * len(rows)
            and sum(1 for r in rows if _ENGLISH_WORDS.search(r["title"])) >= 0.5 * len(rows)
            and sum(1 for r in rows if r["n"] is None) >= 0.5 * len(rows)):
        return []   # English videos ("Shrek's Best Dad Moments!"): only English-cartoon lists take them
    durations = [r["d"] for r in rows if r["d"]]
    if durations and statistics.median(durations) < min_median:
        return []
    if (kind0 == KIND_SERIES and "مسلسل" not in pl["title"]
            and sum(1 for r in rows if looks_dated(r["title"])) >= DATED_LIST * len(rows)
            and sum(1 for r in rows if "مسلسل" in r["title"]) < 0.5 * len(rows)):
        kind0 = KIND_SHOW   # "إلا خمسة - ... - 7 أغسطس 2026": a programme named by air dates
    if (kind0 == KIND_CARTOON and durations and statistics.median(durations) > 32 * 60
            and not is_cartoon(pl["title"], *[r["title"] for r in rows[:5]])):
        # "مسلسل … مدبلج" with 40-minute episodes is a dubbed drama, not a cartoon
        kind0 = KIND_SERIES
        if statistics.median(durations) < KIND_SECONDS[KIND_SERIES][1]:
            return []
    numbered_share = sum(1 for r in rows if r["n"] is not None) / len(rows)
    if kind0 == KIND_SHOW:
        # Programmes are dated ("حلقة 12 مايو" is a date, not episode 12):
        # always order them by air date and number them in that order.
        for r in rows:
            r["n"] = None
            r["pos"] = r["p"] or r["pos"]
    elif numbered_share < 0.5 and "مسلسل" not in pl["title"] and not (kind0 == KIND_CARTOON and is_cartoon(pl["title"])):
        # Try "Series 12" style titles before giving up.
        trailing = [parse_trailing_number(r["title"]) for r in rows]
        if sum(1 for t in trailing if t) / len(rows) >= 0.7:
            for r, t in zip(rows, trailing):
                r["n"] = t
        elif not trusted:
            return []

    # A single playlist may contain several seasons.
    seasons = collections.Counter(r["s"] for r in rows if r["s"])
    groups: dict[int | None, list[dict]] = {}
    if len([s for s, c in seasons.items() if c >= MIN_EPISODES]) >= 2:
        for r in rows:
            groups.setdefault(r["s"], []).append(r)
    else:
        groups[parse_season_number(pl["title"]) or _majority([r["s"] for r in rows], 0.6)] = rows

    title_from_items = _majority([series_key(r["t"]) for r in rows if r["t"]], 0.4)
    if not title_from_items and kind0 != KIND_SHOW:
        # A compilation ("روائع الكرتون القديم"): split it into one entry per title.
        split = season_candidates_from_uploads(pl["channelId"], [i for i in pl["items"]], videos, kind0)
        if split:
            for c in split:
                c.update(source="playlist", texts=[pl["title"], ""], starring=[])
            return split
    display = None
    if title_from_items:
        display = next(r["t"] for r in rows if r["t"] and series_key(r["t"]) == title_from_items)
    if not display or not has_arabic(display) or is_generic_name(display):
        display = extract_series_title(pl["title"]) or display
    if kind0 == KIND_SERIES:
        display = rated_list_title(pl["title"]) or display
    if not display or is_generic_name(display):
        return []   # "الأولى", "الرومانسي": no name to list it under
    if not title_from_items and not trusted and kind0 != KIND_SHOW and numbered_share < 0.5:
        # Nothing in common between the videos' names, and few name the list's series either:
        # a list called "كيكي" made of Tom & Jerry and Looney Tunes compilations.
        name = series_key(display)
        named = sum(1 for r in rows if name and name in normalize(r["title"]).replace(" ", ""))
        if named < UNNAMED_LIST * len(rows) and not _common_word(r["title"] for r in rows):
            return []
    display, trailing_season = split_trailing_season(display)
    if trailing_season and len(groups) == 1 and None in groups:
        groups = {trailing_season: groups[None]}
    if len(groups) > 1 and None in groups and len(groups[None]) < 0.5 * len(rows):
        # (not when most are: sketches are named one by one, "مرايا لوحات")
        # Unnumbered videos of other titles in a list whose own episodes name their season are not its season 1.
        name = series_key(display)
        groups[None] = [r for r in groups[None] if r["n"] is not None or not r["t"]
                        or name in normalize(r["title"]).replace(" ", "")]
    kind = classify_kind(display, pl["title"], default=kind0)
    if kind is None:
        if not trusted:
            return []
        kind = kind0
    if kind == KIND_CARTOON:
        display = clean_cartoon_title(display)
        if not display:
            return []
    if kind == KIND_SHOW:
        display = clean_show_title(display)
        groups = {None: rows}   # programmes have no seasons; monthly playlists are merged later
        for r in rows:
            r["n"] = None
            r["pos"] = r["p"] or r["pos"]

    if not trusted and (is_compilation(display) or is_strong_clip(display)):
        return []   # "2×2 تجميع حلقات", "أفضل حلقات شباب البومب": a compilation, not the series
    if shared and kind != KIND_SHOW:
        name = series_key(display)
        before = sum(len(g) for g in groups.values())
        groups = {k: [r for r in g if r["v"] not in shared or name in normalize(r["title"]).replace(" ", "")]
                  for k, g in groups.items()}
        gone = before - sum(len(g) for g in groups.values())
        if gone:
            STRAYS["shared with other series"] += gone
        if gone > 0.5 * before:
            return []   # a list made of other series' videos
    out = []
    also = (_list_key(pl["title"]), *(series_key(n) for n in hand_names(display)))
    for season, srows in groups.items():
        srows = drop_strays(srows, kind, STRAYS, also)
        if len(srows) < MIN_EPISODES:
            continue
        out.append({
            "key": cartoon_key(display) if kind == KIND_CARTOON else series_key(display),
            "title": display, "season": season or 1, "kind": kind,
            "playlistId": pid, "channelId": pl["channelId"], "source": "playlist",
            "variant": title_variant(pl["title"], display),
            "texts": [pl["title"], pl.get("description", "")], "starring": pl.get("starring", []),
            "episodes": _order_episodes(srows),
        })
    return out


def season_candidates_from_uploads(channel_id: str, items: list, videos: dict, default_kind: str = KIND_SERIES) -> list[dict]:
    groups: dict[tuple[str, int], list[dict]] = {}
    titles: dict[str, str] = {}
    for vid, title, pos, published in items:
        if looks_like_clip(title) or looks_dated(title):
            continue   # dated videos are a programme's (they need its playlists)
        name = extract_series_title(title)
        n = parse_episode_number(title)
        if n is None or (name and is_generic_name(name)):
            continue
        dur, embeddable, vpub = videos.get(vid, [0, 1, 0])
        kind = classify_kind(name, title, default=default_kind) if name else None
        if kind is None or kind == KIND_SHOW:
            continue   # programmes need their playlists (they are dated, not numbered)
        if kind == KIND_CARTOON:
            name = clean_cartoon_title(name)
            if not name:
                continue
        if (dur and dur < KIND_SECONDS[kind][0]) or videos.get(vid) == [0, 0, 0]:
            continue
        k = cartoon_key(name) if kind == KIND_CARTOON else series_key(name)
        titles.setdefault(k, name)
        s = parse_season_number(title) or 1
        groups.setdefault((k, s), []).append({
            "v": vid, "title": title, "pos": -(vpub or published), "d": dur, "e": embeddable,
            "p": vpub or published, "n": n, "s": s, "t": name, "kind": kind,
        })
    out = []
    for (k, s), rows in groups.items():
        _numbers_in_name(rows)
        rows = [r for r in rows if r["n"] is not None]
        rows = drop_strays(rows, _majority([r["kind"] for r in rows], 0.5) or KIND_SERIES, STRAYS)
        if len(rows) < MIN_EPISODES:
            continue
        # uploads are newest-first: use publish time as fallback order
        for r in rows:
            r["pos"] = r["p"]
        out.append({
            "key": k, "title": titles[k], "season": s, "kind": _majority([r["kind"] for r in rows], 0.5) or KIND_SERIES,
            "playlistId": None, "channelId": channel_id,
            "source": "uploads", "variant": "", "texts": [], "starring": [], "episodes": _order_episodes(rows),
        })
    return out


def _same_production(a: dict, b: dict) -> bool:
    """Two uploads of one series, or two different series sharing a name?

    Playlist titles name the lead cast, a channel or a slogan, so different labels alone
    don't make different productions: the same number of episodes of about the same
    length does make the same one (another channel's upload of the series)."""
    va, vb = normalize(a.get("variant", "")), normalize(b.get("variant", ""))
    if not (va and vb and va != vb and va not in vb and vb not in va):
        return True
    if _similar(va, vb):
        return True   # spelling differences: "عريس دليفري" / "عريس ديليفري"
    # One upload names the cast ("حرائر | أيمن زيدان - سلاف فواخرجي"), the other mentions
    # them too (description, episode titles), and both have about as many episodes:
    # one production. ("ألف ليلة وليلة" stories each name their own tale: kept apart.)
    na, nb = len(a.get("episodes", [])), len(b.get("episodes", []))
    if not na or not nb or abs(na - nb) > max(2, 0.1 * max(na, nb)):
        return False
    return _mentions(a, vb) or _mentions(b, va)


def _mentions(c: dict, variant: str) -> bool:
    name = set(normalize(c.get("title", "")).split())
    words = [w for w in variant.split() if w not in name]   # the series name itself proves nothing
    if len(words) < 2:
        return False
    blob = normalize(" ".join(list(c.get("texts", [])) + [e.get("title", "") for e in c.get("episodes", [])[:5]]))
    return " ".join(words[:2]) in blob


def _similar(a: str, b: str, ratio: float = 0.8) -> bool:
    return difflib.SequenceMatcher(None, a.replace(" ", ""), b.replace(" ", "")).ratio() >= ratio


MIN_SAME = 4              # numbered episodes of exactly the same length in two lists...
SAME_SHARE = 0.6          # ...and this share of the shorter one: one recording under two names
FALSE_NAMES = 3           # a channel gives one recording this many names: at most one is right


def known_works(state: dict) -> dict[str, set]:
    """Series an outside source knows: key -> its ids there. Two keys without an id in common
    are two works."""
    out: dict[str, set] = collections.defaultdict(set)
    for name, src in (("t", state.get("tmdb", {})), ("e", state.get("sources", {}).get("elcinema", {}))):
        for key, entry in src.items():
            d = entry.get("data") or {}
            if i := d.get("tmdbId" if name == "t" else "id"):
                out[key].add((name, i))
    return out


def _lengths(c: dict) -> dict[int, int]:
    return {e["n"]: e["d"] for e in c["episodes"] if isinstance(e.get("n"), int) and e["n"] > 0 and (e.get("d") or 0) >= 300}


def _one_recording(a: dict[int, int], b: dict[int, int]) -> bool:
    both = [n for n in a if n in b]
    same = sum(1 for n in both if a[n] == b[n])
    return same >= MIN_SAME and same >= SAME_SHARE * min(len(a), len(b)) and len({a[n] for n in both}) > 0.5 * len(both)


def false_uploads(candidates: list[dict], known: dict[str, set], views: dict[str, int]) -> tuple[list[dict], list[str]]:
    """Some channels post one series' videos again under the names of others ("مولانا" as "لوبي
    الغرام"). For each recording a channel gives the names of several known works:
      * a name that another channel has a different recording for is false there, and so are
        the other names once another channel confirms one of them;
      * with three names or more and nothing to tell, only the most watched stays.
    Returns the lists that stay, and "false name (what it really is, or ?)" for the report."""
    by_channel: dict[str, list[dict]] = collections.defaultdict(list)
    by_key: dict[tuple[str, int], list[dict]] = collections.defaultdict(list)
    for c in candidates:
        if c["kind"] == KIND_SERIES and c["key"] in known:
            by_channel[c["channelId"]].append(c)
            by_key[(c["key"], c["season"])].append(c)
    lengths: dict[int, dict[int, int]] = {}

    def of(c: dict) -> dict[int, int]:
        return lengths.setdefault(id(c), _lengths(c))

    gone: set[int] = set()
    told: list[str] = []
    for channel, own in by_channel.items():
        slots: dict[tuple[int, int], list[int]] = collections.defaultdict(list)
        for i, c in enumerate(own):
            for slot in of(c).items():
                slots[slot].append(i)
        shared: collections.Counter = collections.Counter()
        for at in slots.values():
            if 1 < len(at) <= 30:
                shared.update((x, y) for k, x in enumerate(at) for y in at[k + 1:])
        group = list(range(len(own)))

        def root(i: int) -> int:
            while group[i] != i:
                i = group[i]
            return i
        for (x, y), n in shared.items():
            a, b = own[x], own[y]
            if n >= MIN_SAME and a["key"] != b["key"] and not known[a["key"]] & known[b["key"]] \
                    and not _similar(normalize(a["title"]), normalize(b["title"]), 0.7) and _one_recording(of(a), of(b)):
                group[root(x)] = root(y)
        clusters: dict[int, list[dict]] = collections.defaultdict(list)
        for i, c in enumerate(own):
            clusters[root(i)].append(c)
        for cluster in clusters.values():
            names = {c["key"]: c["title"] for c in cluster}
            if len(names) < 2:
                continue
            right, wrong = set(), set()
            for c in cluster:
                for o in by_key[(c["key"], c["season"])]:
                    both = len(of(o).keys() & of(c).keys())
                    if o["channelId"] == channel or both < MIN_SAME:
                        continue
                    if _one_recording(of(c), of(o)):
                        right.add(c["key"])
                    elif len(of(o)) >= 0.5 * len(of(c)):
                        wrong.add(c["key"])
            wrong -= right
            if len(right) == 1:
                wrong = set(names) - right
            elif not right and len(set(names) - wrong) >= FALSE_NAMES:
                seen: collections.Counter = collections.Counter()
                for c in cluster:
                    seen[c["key"]] += sum(views.get(e["v"], 0) for e in c["episodes"])
                left = [k for k in names if k not in wrong]
                wrong |= set(left) - {max(left, key=lambda k: seen[k])}
            truth = names[next(iter(right))] if len(right) == 1 else "?"
            for c in cluster:
                if c["key"] in wrong:
                    gone.add(id(c))
            told += [f"{names[k]} ({truth})" for k in sorted(wrong)]
    return [c for c in candidates if id(c) not in gone], told


def fold_ordinal_titles(candidates: list[dict]) -> int:
    """"باب الحارة الأول" and "كان ياما كان الثاني" are seasons of "باب الحارة" and
    "كان ياما كان", not titles of their own. Folded when the plain name is listed too, or when
    the name comes with two or more different ordinals; "الرجل الثالث" alone stays as it is."""
    def key_of(kind: str, title: str) -> str:
        return cartoon_key(title) if kind == KIND_CARTOON else series_key(title)

    plain = {c["key"] for c in candidates if c["kind"] != KIND_SHOW and c.get("lang") != LANG_EN}
    split: list[tuple[dict, str, int]] = []
    for c in candidates:
        if c["kind"] == KIND_SHOW or c.get("lang") == LANG_EN:
            continue
        base, n = split_ordinal_suffix(c["title"])
        if n and c["season"] in (1, n):   # 1: nothing else in the name said which season
            split.append((c, base, n))
    ordinals: dict[str, set[int]] = collections.defaultdict(set)
    for c, base, n in split:
        ordinals[key_of(c["kind"], base)].add(n)
    folded = 0
    for c, base, n in split:
        k = key_of(c["kind"], base)
        if k in plain or len(ordinals[k]) >= 2:
            c.update(title=base, key=k, season=n)
            folded += 1
    return folded


def pick_sources(candidates: list[dict], score) -> dict[tuple[str, int], dict]:
    """Best copy of every (series, season). Same-named but different productions are
    kept apart and labelled with their cast or year instead of being dropped."""
    groups: dict[tuple[str, int], list[dict]] = collections.defaultdict(list)
    for c in candidates:
        groups[(c["key"], c["season"])].append(c)
    best: dict[tuple[str, int], dict] = {}
    for (key, season), cands in groups.items():
        if all(c.get("kind") == KIND_SHOW for c in cands) and len(cands) > 1:
            best[(key, season)] = _merge_programme(cands, score)
            continue
        clusters: list[list[dict]] = []
        for c in sorted(cands, key=score, reverse=True):
            for cl in clusters:
                if _same_production(cl[0], c):
                    cl.append(c)
                    break
            else:
                clusters.append([c])
        for i, cl in enumerate(clusters):
            top = cl[0]
            if len(cl) > 1:
                top = with_alternates(top, cl[1:])
            if i == 0:
                best[(key, season)] = top
                continue
            label = top.get("variant") or str(i + 1)
            variant = dict(top, key=f"{key}#{normalize(label)}", title=f"{top['title']} ({label})")
            best[(variant["key"], season)] = variant
    return best


MAX_ALTERNATES = 2
TMDB_ENGLISH_VERSION = 1   # English shows looked up by their English name
TMDB_PROGRAMME_VIEWS = 2_000_000   # programmes watched this much are looked up on TMDB
TMDB_DUBBED_VERSION = 1    # dubbed series looked up among all languages, not Arabic originals only
EN_LISTS: collections.Counter = collections.Counter()   # English cartoon lists read / accepted / why not
FILLED: collections.Counter = collections.Counter()   # gaps filled from other uploads, for the report


def with_alternates(top: dict, others: list[dict]) -> dict:
    """Other uploads of the same episodes (other channels), by episode number, so the app
    can play one of them when the chosen video is removed or blocked. Embeddable ones only."""
    alts: dict[int, list[str]] = collections.defaultdict(list)
    for o in others:
        for e in o.get("episodes", []):
            n = e.get("n")
            if isinstance(n, int) and n > 0 and e.get("e", 1) and e.get("v") and not e.get("guess"):
                alts[n].append(e["v"])
    if not alts:
        return top
    episodes = []
    for e in top.get("episodes", []):
        # The same video can come from two lists (a playlist and the channel's uploads): once each.
        found = [] if e.get("guess") else [
            v for v in dict.fromkeys(alts.get(e.get("n"), [])) if v != e.get("v")][:MAX_ALTERNATES]
        episodes.append({**e, "alts": found} if found else e)
    return {**top, "episodes": _fill_gaps(episodes, others)}


def _fill_gaps(episodes: list[dict], others: list[dict]) -> list[dict]:
    """Episodes the chosen upload lacks, taken from other uploads of the same production
    ("الحلقة 12" missing from one channel's list, there in another's), when they are
    the usual length (not a clip or several episodes in one video)."""
    if any(e.get("guess") for e in episodes):
        return episodes
    have = {e.get("n") for e in episodes}
    durations = [e["d"] for e in episodes if e.get("d")]
    median = statistics.median(durations) if durations else 0
    extra: dict[int, dict] = {}
    for o in others:
        for e in o.get("episodes", []):
            n = e.get("n")
            if not isinstance(n, int) or n <= 0 or n in have or n in extra or e.get("guess") or not e.get("v"):
                continue
            if median and e.get("d") and not 0.5 * median <= e["d"] <= 2 * median:
                continue
            extra[n] = {k: v for k, v in e.items() if k != "alts"}
    if not extra:
        return episodes
    FILLED["episodes"] += len(extra)
    return sorted(episodes + list(extra.values()), key=lambda e: e["n"])


_NUMBERED_TITLE = re.compile(r"^(.*\S)\s+(\d{1,2})$")
MAX_NUMBERED_SEASON = 15


def merge_numbered_seasons(best: dict[tuple[str, int], dict], score) -> dict[tuple[str, int], dict]:
    """"صرخة روح 4" is season 4 of "صرخة روح", not a series of its own.

    A title ending in a small number (1-15) becomes that season of the title without
    the number, when that series exists or several numbered parts do. Bigger numbers
    are usually years or editions ("مرايا 97", "القاهرة 80") and stay apart. When a
    season is already there, the better copy is kept."""
    def base_of(c: dict) -> tuple[str, str, int] | None:
        m = _NUMBERED_TITLE.match(c["title"])
        if not m or c.get("kind") == KIND_SHOW or c.get("lang"):   # "Ben 10" is its own show
            return None
        n = int(m.group(2))
        if not 1 <= n <= MAX_NUMBERED_SEASON:
            return None
        base = m.group(1)
        key = cartoon_key(base) if c.get("kind") == KIND_CARTOON else series_key(base)
        return key, base, n

    plain_keys = {k for (k, _), c in best.items() if base_of(c) is None}
    numbered = {pk: b for pk, c in best.items() if pk[1] == 1 and (b := base_of(c))}
    parts = collections.Counter(b[0] for b in numbered.values())
    out: dict[tuple[str, int], dict] = {}
    for pk, c in best.items():
        b = numbered.get(pk)
        if b and (b[0] in plain_keys or parts[b[0]] >= 2):
            key, base, n = b
            plain = next((x for (k, _), x in best.items() if k == key and base_of(x) is None), None)
            c = dict(c, key=key, season=n, title=plain["title"] if plain else base)
            pk = (key, n)
        if pk not in out or score(c) > score(out[pk]):
            out[pk] = c
    return out


_COUNT_WORDS = {"خمس": 5, "خمسه": 5, "ست": 6, "سته": 6, "سبع": 7, "سبعه": 7, "ثمان": 8, "ثماني": 8, "ثمانيه": 8,
                "تسع": 9, "تسعه": 9, "عشر": 10, "عشره": 10, "ثلاث": 3, "ثلاثه": 3, "اربع": 4, "اربعه": 4}


def merge_counted_seasons(best: dict[tuple[str, int], dict], score) -> dict[tuple[str, int], dict]:
    """"عيلة خمس نجوم", "عيلة ست نجوم", "عيلة سبع نجوم": one series whose name counts up
    with every season. Titles that differ only in one number (word or digit) become the
    seasons of the first one, in order, when at least two such titles exist."""
    groups: dict[tuple[str, str], dict[int, tuple[str, int]]] = collections.defaultdict(dict)
    for pk, c in best.items():
        if pk[1] != 1 or c.get("kind") == KIND_SHOW or c.get("lang"):
            continue
        words = normalize(c["title"]).split()
        if len(words) < 2:
            continue
        hits = [(i, _COUNT_WORDS.get(w) or (int(w) if w.isdigit() and 2 <= int(w) <= 12 else None))
                for i, w in enumerate(words)]
        hits = [(i, n) for i, n in hits if n]
        if len(hits) != 1:
            continue
        i, n = hits[0]
        pattern = " ".join(words[:i] + ["#"] + words[i + 1:])
        groups[(pattern, c.get("kind", KIND_SERIES))].setdefault(n, pk)
    moved: dict[tuple[str, int], tuple[str, int, str]] = {}
    for (_, _), parts in groups.items():
        if len(parts) < 2:
            continue
        order = sorted(parts)
        first = best[parts[order[0]]]
        for season, n in enumerate(order, 1):
            if season > 1:
                moved[parts[n]] = (first["key"], season, first["title"])
    out: dict[tuple[str, int], dict] = {}
    for pk, c in best.items():
        if pk in moved:
            key, season, title = moved[pk]
            c = dict(c, key=key, season=season, title=title)
            pk = (key, season)
        if pk not in out or score(c) > score(out[pk]):
            out[pk] = c
    return out


_YEAR_IN_TEXT = re.compile(r"(?<!\d)(19[5-9]\d|20[0-4]\d)(?!\d)")


def year_in_text(*texts: str, today: dt.date | None = None) -> int | None:
    """"مسلسل الندم 2016" -> 2016 (not dates: "08 05 2023" is an air date)."""
    top = (today or _today()).year
    for t in texts:
        if not t or looks_dated(t):
            continue
        years = {int(y) for y in _YEAR_IN_TEXT.findall(to_western_digits(t)) if int(y) <= top}
        if len(years) == 1:
            return years.pop()
    return None


def uploaded_as_aired(episodes: list[dict]) -> bool:
    """Episodes posted one after another as they were shown (daily or weekly), not a finished
    series uploaded all at once or spread over years: then the upload year is its year."""
    times = sorted(e["p"] for e in episodes if e.get("p"))
    if len(times) < 3:
        return False
    span = (times[-1] - times[0]) / 86400
    return 0.4 * len(times) <= span <= min(8 * len(times) + 14, 450)


def _with_found(season: dict, found: dict[str, str], videos: dict) -> dict:
    """A season with the missing episodes found on YouTube added in their place."""
    have = {e["n"] for e in season["episodes"]}
    extra = []
    for n, vid in found.items():
        info = videos.get(vid)
        if not n.isdigit() or int(n) in have or not info or info == [0, 0, 0]:
            continue
        extra.append({"v": vid, "title": "", "pos": 0, "d": info[0], "e": info[1], "p": info[2], "n": int(n), "s": None})
    if not extra:
        return season
    return {**season, "episodes": sorted(season["episodes"] + extra, key=lambda e: e["n"])}


def _genres_for(kind: str, meta: dict, texts: list[str]) -> list[str]:
    if kind == KIND_SHOW:
        return [show_genre(*texts) or "talk"]
    genres = merge_genres(meta.get("genreIds", []), *texts)
    if kind == KIND_CARTOON:
        genres = ["animation"] + [g for g in genres if g not in ("animation", "drama", "soap")]
    return genres


def _merge_programme(cands: list[dict], score) -> dict:
    """A programme is usually split into monthly playlists: join them, ordered by air date."""
    top = max(cands, key=score)
    seen, episodes = set(), []
    for c in cands:
        for e in c["episodes"]:
            if e["v"] not in seen:
                seen.add(e["v"])
                episodes.append(dict(e))
    episodes.sort(key=lambda e: e["p"] or 0)
    for i, e in enumerate(episodes, 1):
        e["n"] = i
    return dict(top, episodes=episodes, playlistId=top["playlistId"] if len(cands) == 1 else None)


KIDS_SHARE = 0.6   # this share of a series' episodes marked "made for kids" on YouTube: it is for kids


def made_for_kids_share(episodes: list[dict], kids_videos: dict) -> float:
    """The share of these episodes their uploader marked "made for kids" on YouTube."""
    if not episodes:
        return 0.0
    marked = sum(1 for e in episodes if kids_videos.get(e["v"]))
    return marked / len(episodes) if marked >= 2 else 0.0


def with_kids_genre(genres: list[str], kind: str, share: float) -> list[str]:
    """Adds the kids genre (kids profiles and sections show it) when YouTube says it is made for kids."""
    if share < KIDS_SHARE:
        return genres
    tag = "kidsshow" if kind == KIND_SHOW else "kids"
    return genres if tag in genres else genres + [tag]


def _popularity(state: dict, key: str, episodes: list[dict], today: dt.date) -> dict:
    """Total YouTube views of a series and how many it gained over the last week.

    View counts arrive with video details (free with them); a daily total per series is
    kept for ~2 weeks so the weekly gain can be worked out."""
    counts = state.get("views", {})
    total = sum(counts.get(e["v"], 0) for e in episodes)
    if not total:
        return {}
    hist = state.setdefault("seriesViews", {}).setdefault(key, {})
    hist[today.isoformat()] = total
    for day in sorted(hist)[:-15]:
        del hist[day]
    week_ago = (today - dt.timedelta(days=7)).isoformat()
    older = [d for d in sorted(hist) if d <= week_ago]
    out = {"views": total}
    if older:
        out["weekViews"] = max(0, total - hist[older[-1]])
    return out


def best_episodes(series: dict, views: dict[str, int], limit: int = 8) -> list[str]:
    """Programmes (talk shows, cooking, ...) with many episodes: the most watched ones, a place
    to start that isn't episode 1. Drama series start at the beginning, so none for them."""
    if series.get("kind") != KIND_SHOW:
        return []
    eps = [e["v"] for s in series["seasons"] for e in s["episodes"]]
    if len(eps) < 30:
        return []
    ranked = sorted((v for v in eps if views.get(v)), key=lambda v: -views[v])
    return ranked[:limit] if len(ranked) >= 3 else []


def airing_schedule(episodes: list[dict], status: str, today: dt.date) -> dict | None:
    """When new episodes of an ongoing series usually appear: weekdays (Mon=0) and the
    usual UTC hour, from the last episodes' upload times. None if there's no pattern."""
    if status != "ongoing":
        return None
    times = sorted(dt.datetime.fromtimestamp(e["p"], dt.timezone.utc) for e in episodes if e.get("p"))[-10:]
    if len(times) < 4 or (today - times[-1].date()).days > 21:
        return None
    gaps = [(b - a).total_seconds() / 86400 for a, b in zip(times, times[1:])]
    days = collections.Counter(t.weekday() for t in times)
    hours = sorted(t.hour + t.minute / 60 for t in times)
    hour = hours[len(hours) // 2]
    if sum(1 for h in hours if abs(h - hour) <= 2) < len(hours) * 0.6:
        return None   # uploads at all hours: no reliable time
    if statistics.median(gaps) <= 1.3:
        week = list(range(7))   # daily (e.g. Ramadan)
    else:
        week = sorted(d for d, n in days.items() if n >= 2)
        if not week:
            return None
    return {"days": week, "h": int(hour), "m": int((hour % 1) * 60) // 5 * 5}


def _episode_text(entry: list | None) -> dict:
    """Episode title ("t") and summary ("s") from elCinema, when known."""
    if not entry:
        return {}
    title, summary = (entry + ["", ""])[:2]
    return {**({"t": title} if title else {}), **({"s": summary} if summary else {})}


def catalog_delta(base: dict, current: dict) -> dict:
    """What changed from the full catalog [base] to [current]: changed / new series in
    full, ids of removed ones, plus the (small) channel list and new people. The app
    applies it to the full catalog it has, if that is the same base."""
    old = {s["id"]: s for s in base.get("series", [])}
    now_ids = {s["id"] for s in current.get("series", [])}
    base_people = base.get("people", {})
    return {
        "version": CATALOG_VERSION,
        "base": base.get("generatedAt", ""),
        "generatedAt": current.get("generatedAt", ""),
        "channels": current.get("channels", []),
        "people": {k: v for k, v in current.get("people", {}).items() if base_people.get(k) != v},
        "series": [s for s in current.get("series", []) if old.get(s["id"]) != s],
        "removed": sorted(i for i in old if i not in now_ids),
        **({"ramadan": current["ramadan"]} if current.get("ramadan") else {}),
    }


PROGRAMME_EPISODES = 300   # newest episodes kept per TV programme (series keep all of theirs)


def merge_duplicate_titles(series_list: list[dict], report: list[str] | None = None) -> list[dict]:
    """Two entries with the same name and kind. The same production (same TMDB entry or
    leading cast) uploaded twice: the smaller one's episodes fill the bigger one's gaps,
    when their numbers belong there. Different series sharing a name: told apart by year."""
    groups: dict[tuple[str, str], list[dict]] = collections.defaultdict(list)
    for s in series_list:
        groups[(normalize(s["title"]), s["kind"])].append(s)
    gone: set[str] = set()
    merged = 0
    for group in groups.values():
        if len(group) < 2:
            continue
        group.sort(key=lambda s: -_count(s))
        big = group[0]
        rest = []
        for small in group[1:]:
            same = (big.get("tmdbId") and big.get("tmdbId") == small.get("tmdbId")) or \
                (big.get("cast")[:2] and big.get("cast")[:2] == small.get("cast")[:2]) or \
                (len({person_key(n) for n in big.get("cast") or []} & {person_key(n) for n in small.get("cast") or []}) >= 3
                 and not (big.get("tmdbId") and small.get("tmdbId"))) or \
                (big.get("year") and big.get("year") == small.get("year"))
            if same and (_fill_from_copy(big, small) or _count(small) <= 0.5 * _count(big)):
                # (a few stray uploads of it that don't fit its numbering: left out)
                gone.add(small["id"])
                merged += 1
                for k in ("views", "weekViews"):   # the more watched copy may be the shorter one
                    if small.get(k):
                        big[k] = (big.get(k) or 0) + small[k]
                for k in ("overview", "poster", "backdrop", "rating", "titleEn", "year"):
                    if small.get(k) and not big.get(k):
                        big[k] = small[k]
            else:
                rest.append(small)
        years = {s.get("year") for s in [big] + rest}
        if rest and len(years) == len(rest) + 1 and None not in years:
            for s in [big] + rest:
                s["title"] = f"{s['title']} ({s['year']})"
    if merged and report is not None:
        report.append(f"- copies of the same series merged: {merged}")
    return [s for s in series_list if s["id"] not in gone]


def _count(series: dict) -> int:
    return sum(len(se["episodes"]) for se in series["seasons"])


def _fill_from_copy(big: dict, small: dict) -> bool:
    """Adds [small]'s episodes to [big] where [big] lacks them; False (nothing changed) when
    some of them don't fit: numbers past [big]'s end or seasons it doesn't have."""
    seasons = {se["n"]: se for se in big["seasons"]}
    adds = []
    for se in small["seasons"]:
        target = seasons.get(se["n"])
        if target is None:
            return False
        have = {e["n"] for e in target["episodes"]}
        top = max(have, default=0)
        durations = [e["d"] for e in target["episodes"] if e.get("d")]
        median = statistics.median(durations) if durations else 0
        for e in se["episodes"]:
            if e["n"] in have:
                continue
            if e["n"] > top or (median and e.get("d") and not 0.5 * median <= e["d"] <= 2 * median):
                return False
            adds.append((target, e))
    for target, e in adds:
        target["episodes"].append(e)
    for se in big["seasons"]:
        se["episodes"].sort(key=lambda e: e["n"])
        if se.get("first"):   # the copy may have had the beginning
            se["first"] = min(e["n"] for e in se["episodes"])
            if se["first"] <= 1:
                se.pop("first")
        if "missing" in se:   # recount what is still missing
            numbers = [e["n"] for e in se["episodes"]]
            holes = missing_numbers(numbers, se["total"]) if se.get("total") else internal_gaps(numbers)
            if holes:
                se["missing"] = ranges(holes)
            else:
                se.pop("missing")
    return True


_DRAMA_GENRES = {"دراما", "كوميدي", "جريمة", "تشويق وإثارة", "رومانسي", "أكشن", "غموض", "تاريخي"}
_OTHER_GENRES = {"رسوم متحركة", "ديني", "وثائقي"}


DUB_WORTH = 1.25
WHOLE_FROM = 3   # more missing episodes than this: look for another upload of the whole season


def _numbers_in(text: str | None) -> list[int]:
    """"12-15, 20" -> [12, 13, 14, 15, 20] (what curation.ranges wrote)."""
    out: list[int] = []
    for part in (text or "").split(","):
        a, _, b = part.strip().partition("-")
        if a.isdigit():
            out += range(int(a), int(b or a) + 1)
    return out


def _season_starts(seasons: list[dict]) -> dict[int, dict]:
    """{season: {"first": n}} for seasons whose first episodes aren't there ("المؤسس عثمان" from episode
    167). A season that goes on counting from the one before it isn't missing anything."""
    out: dict[int, dict] = {}
    last = 0
    for s in seasons:
        numbers = [e["n"] for e in s["episodes"] if isinstance(e["n"], int) and e["n"] > 0]
        if not numbers:
            continue
        low = min(numbers)
        if low > 1 and not (last and low - last in range(-3, 6)):
            out[s["season"]] = {"first": low}
        last = max(numbers)
    return out


def _list_key(list_title: str) -> str:
    return series_key(clean_show_title(extract_series_title(list_title) or ""))


def _is_known_drama(list_title: str, dramas: set[str] | frozenset) -> bool:
    key = _list_key(list_title)
    return key in dramas or re.sub(r"\d+$", "", key) in dramas   # "الرباعة الموسم الثاني 02"


_BOLUM = re.compile(r"\s*\b\d{1,3}\s*\.?\s*B[öo]l[üu]m\w*", re.I)


def _without_pieces_of_whole(rows: list[dict]) -> list[dict]:
    """"تذكر يا عزيزي الحلقة 22 الجزء 3" (18 minutes) in a list that has episode 22 in full (85 minutes):
    the pieces go. Real seasons ("الجزء 2") are as long as the others, so they stay."""
    whole = {r["n"]: r["d"] for r in rows if r["n"] and r["d"] and not parse_part(r["title"])}
    pieces = [r["d"] for r in rows if r["n"] and r["d"] and parse_part(r["title"])]
    if len(whole) < 5 or not pieces or statistics.median(whole.values()) < 2 * statistics.median(pieces):
        return rows
    kept = [r for r in rows if not (parse_part(r["title"]) and r["d"] and 2 * r["d"] <= whole.get(r["n"], 0))]
    if len(kept) < len(rows):
        for r in kept:   # "Hatırla Sevgili 12. Bölüm": one name for them all. (Only here: elsewhere it would
            r["t"] = _BOLUM.sub("", r["t"] or "")   # let Turkish originals take the place of dubbed uploads.)
    return kept


def _parts_are_not_seasons(rows: list[dict]) -> None:
    """"لالولا الحلقة 78 الجزء 2" beside "… الحلقة 78 الجزء 4": pieces of episode 78, not seasons 2 and 4.
    Only when few episodes are like that and none of the first ones: real seasons start at 1."""
    parts = collections.defaultdict(set)
    for r in rows:
        if r["n"] and (part := parse_part(r["title"])):
            parts[r["n"]].add(part)
    if any(r["s"] and not parse_part(r["title"]) for r in rows):
        return   # the list names its seasons ("فريج - موسم 1 - الحلقة 6 - ضيف (الجزء الثاني)")
    if not parts or min(parts) <= 2 or len(parts) > 0.3 * len({r["n"] for r in rows if r["n"]}):
        return
    for r in rows:
        if len(parts.get(r["n"], ())) >= 2 and r["s"] == parse_part(r["title"]):
            r["s"] = None


def _drama_siblings(playlists: dict, channel_cfg: dict[str, dict], known: set[str]) -> set[str]:
    """Titles with one list that is clearly a drama's season: their other lists on channels of
    programmes are its seasons too, so the drama isn't split between the two kinds."""
    out = set()
    for pl in playlists.values():
        cfg = channel_cfg.get(pl["channelId"]) or {}
        if (pl.get("kind") or cfg.get("kind")) == KIND_SHOW and cfg.get("lang") != LANG_EN and len(pl["items"]) >= 5:
            if is_drama_list(pl["title"], [i[1] for i in pl["items"]]):
                out.add(_list_key(pl["title"]))
    return out - known - {""}


def drama_keys(state: dict) -> set[str]:
    """Series elCinema lists as a "مسلسل" with a drama's genre, or named in names.yaml: a
    numbered list of one is a drama, even on a channel of programmes."""
    out = set(known_dramas())
    for key, entry in state.get("sources", {}).get("elcinema", {}).items():
        d = entry.get("data") or {}
        genres = set(d.get("genres") or [])
        if "مسلسل" in (d.get("category") or "") and genres & _DRAMA_GENRES and not genres & _OTHER_GENRES:
            out.add(key)
    return out


_EVENT = re.compile(
    r"(?:^|\s)(?:و|ل|ب)?(?:ال|لل)?(?:موتمر|معرض|فعاليات|احتفال|احتفالات|احتفاليه|اجتماع|اجتماعات|زياره|قمه|افتتاح|يفتتح|يتفقد|"
    r"ملتقي|منتدي|ندوه|كلمه الرييس|الرييس السيسي|رييس الوزراء|يشهد|مراسم|استقبال|تغطيه|تغطيات|مهرجان|"
    r"انتخابات|محاكمه|عيد الاضحي|عيد الفطر|اليوم الوطني)(?=\s|$)")
WEAK_QUIET_DAYS = 60       # a programme with an episode this recent is never weak
WEAK_EVENT_VIEWS = 50_000  # coverage of one event (a conference, a visit), watched less than this
WEAK_BURST_VIEWS = 10_000  # up to WEAK_EPISODES videos posted within two days
WEAK_VIEWS = 1_500         # up to WEAK_EPISODES episodes hardly anyone watched
WEAK_EPISODES = 6


def is_weak_programme(series: dict, views: dict[str, int], today: dt.date) -> bool:
    """Not a programme to watch: news-like coverage of one event, or a handful of videos that
    ended long ago and that hardly anyone watched. Never one that is still running, that has a
    poster or a cast, or whose views aren't all known yet."""
    if series.get("kind") != KIND_SHOW or series.get("status") == "ongoing":
        return False
    if series.get("poster") or series.get("tmdbId") or series.get("cast"):
        return False
    episodes = [e for se in series["seasons"] for e in se["episodes"]]
    dates = [e["p"] for e in episodes if e.get("p")]
    last = _date(max(dates)) if dates else None
    if not last or (today - last).days < WEAK_QUIET_DAYS or any(e["v"] not in views for e in episodes):
        return False
    seen = sum(views[e["v"]] for e in episodes)
    if _EVENT.search(normalize(series["title"])):
        return seen < WEAK_EVENT_VIEWS
    if len(episodes) > WEAK_EPISODES:
        return False
    return seen < (WEAK_BURST_VIEWS if max(dates) - min(dates) <= 2 * 86400 else WEAK_VIEWS)


def idle_reason(channel_id: str, state: dict, catalog: dict) -> str:
    """Why a channel adds nothing to the catalog: its series come from another channel, or it
    has no list that is a whole series."""
    names = {normalize(s["title"]): s["title"] for s in catalog["series"]}
    lists = [p for p in state["playlists"].values() if p["channelId"] == channel_id]
    same = sorted({names[k] for p in lists if (k := normalize(extract_series_title(p["title"]) or "")) in names})
    if same:
        return f"its series are in the app from channels with more episodes: {', '.join(same[:6])}"
    return f"{len(lists)} playlists read, none of them a whole series"


def is_loose_clip(series: dict) -> bool:
    """One or two videos that no source knows as a series (no TMDB match, poster or cast): a clip,
    a short film or a stray upload. A series that has just started, or that shares its few
    uploaded episodes with a real entry on TMDB / elCinema, stays."""
    if series.get("kind") == KIND_SHOW or series.get("status") == "ongoing":
        return False
    if series.get("tmdbId") or series.get("poster") or series.get("cast"):
        return False
    return sum(len(se["episodes"]) for se in series["seasons"]) < MIN_EPISODES


def trim_programme(series: dict, keep: int = PROGRAMME_EPISODES) -> None:
    """A daily talk show can have 20,000 episodes; the app keeps the newest [keep] (by
    publish date) and notes how many older ones exist ("older") for a YouTube link.
    Drama series and cartoons are never trimmed."""
    if series.get("kind") != KIND_SHOW:
        return
    episodes = [e for se in series["seasons"] for e in se["episodes"]]
    if len(episodes) <= keep:
        return
    newest = {e["v"] for e in sorted(episodes, key=lambda e: -(e.get("p") or 0))[:keep]}
    for se in series["seasons"]:
        se["episodes"] = [e for e in se["episodes"] if e["v"] in newest]
    series["seasons"] = [se for se in series["seasons"] if se["episodes"]]
    series["older"] = len(episodes) - keep


def write_split_catalog(out: Path, catalog: dict) -> None:
    """The catalog the app loads: a series list without episodes (catalog-index.cbor.gz,
    each season with its episode count "c") and the episodes in 256 small files
    (episodes/<2 chars of the series id>.cbor.gz), fetched when a series is opened.
    CBOR (binary JSON) parses faster than JSON text on slow TVs."""
    index = {k: v for k, v in catalog.items() if k != "series"}
    index["series"] = []
    shards: dict[str, dict] = collections.defaultdict(dict)
    for series in catalog["series"]:
        stub = dict(series)
        stub["seasons"] = [{**{k: v for k, v in se.items() if k != "episodes"}, "c": len(se["episodes"])}
                           for se in series["seasons"]]
        index["series"].append(stub)
        shards[episode_shard(series["id"])][series["id"]] = series["seasons"]
    _write_cbor_gz(out / "catalog-index.cbor.gz", index)
    folder = out / "episodes"
    folder.mkdir(exist_ok=True)
    for old in folder.glob("*.cbor.gz"):
        old.unlink()
    for shard, series in shards.items():
        _write_cbor_gz(folder / f"{shard}.cbor.gz", {"base": catalog["generatedAt"], "series": series})


PEOPLE_INFO = "peopleInfo"
PERSON_INFO_KEYS = ("bio", "born", "died", "country", "nick")


def person_shard(name: str) -> str:
    """Which people file a name is in: the first 2 hex digits of its MD5 (the app does the same)."""
    return hashlib.md5(name.encode("utf-8")).hexdigest()[:2]


def write_people_info(out: Path, info: dict[str, dict]) -> None:
    """About each actor / director (biography, birth, ...) in 256 small files, people/<shard>.cbor.gz,
    fetched when a person's page is opened. Not in the series list: few people are ever opened."""
    shards: dict[str, dict] = collections.defaultdict(dict)
    for name, data in info.items():
        shards[person_shard(name)][name] = data
    folder = out / "people"
    folder.mkdir(exist_ok=True)
    for old in folder.glob("*.cbor.gz"):
        if old.name.removesuffix(".cbor.gz") not in shards:
            old.unlink()
    for shard, people in shards.items():
        _write_cbor_gz(folder / f"{shard}.cbor.gz", {"people": dict(sorted(people.items()))})


def episode_shard(series_id: str) -> str:
    """Which episode file a series is in: "s8b038f5795" -> "8b"."""
    return series_id[1:3]


def _write_cbor_gz(path: Path, data: dict) -> None:
    with gzip.open(path, "wb", compresslevel=9) as fh:
        fh.write(cbor2.dumps(cbor_ready(data)))


_FLOAT_FIELDS = {"rating"}


def cbor_ready(value):
    """Drops empty (None) values, so the app's defaults apply, and writes fields the
    app reads as decimals as floats even when whole (7 -> 7.0): CBOR keeps the
    difference between whole and decimal numbers, JSON doesn't."""
    if isinstance(value, dict):
        return {k: (float(v) if k in _FLOAT_FIELDS and isinstance(v, int) else cbor_ready(v))
                for k, v in value.items() if v is not None}
    if isinstance(value, list):
        return [cbor_ready(v) for v in value]
    return value


def _read_json_gz(path: Path) -> dict | None:
    try:
        with gzip.open(path, "rt", encoding="utf-8") as fh:
            return json.load(fh)
    except (OSError, ValueError):
        return None


def _write_json_gz(path: Path, data: dict) -> None:
    with gzip.open(path, "wt", encoding="utf-8", compresslevel=9) as fh:
        fh.write(json.dumps(data, ensure_ascii=False, separators=(",", ":")))


def _series_id(key: str) -> str:
    return "s" + hashlib.sha1(key.encode()).hexdigest()[:10]


def assemble(state: dict, channel_cfg: dict[str, dict], tmdb: Tmdb | None, today: dt.date,
             report: list[str], blocked_channels: set[str] = frozenset(),
             blocked_playlists: set[str] = frozenset(), tmdb_deadline: float | None = None,
             tmdb_index: TmdbIndex | None = None) -> dict:
    videos = state["videos"]
    pending = set(state.get("discovery", {}).get("pending", []))
    marks = state.get("chapters", {})
    candidates: list[dict] = []
    channel_titles: dict[str, str] = {}
    shared = shared_videos(state["playlists"])
    dramas = drama_keys(state)
    dramas |= _drama_siblings(state["playlists"], channel_cfg, dramas)
    STRAYS.clear()
    FILLED.clear()
    EN_LISTS.clear()
    for pid, pl in state["playlists"].items():
        if pid in blocked_playlists or pid in pending or pl["channelId"] in blocked_channels:
            continue
        cfg = channel_cfg.get(pl["channelId"])
        if cfg is not None:
            countries, curated = list(cfg.get("countries", [])), not cfg.get("auto")
        elif pl.get("origin") in ("config", "discovered"):
            countries, curated = list(pl.get("countries", [])), pl.get("origin") == "config"
        else:
            continue
        if pl.get("channelTitle"):
            channel_titles.setdefault(pl["channelId"], pl["channelTitle"])
        default_kind = (cfg or {}).get("kind") or pl.get("kind") or KIND_SERIES
        for c in season_candidates_from_playlist(pid, pl, videos, default_kind, shared, (cfg or {}).get("lang"), dramas):
            c["countries"], c["curated"] = countries, curated
            candidates.append(c)
    for cid, items in state["uploads"].items():
        if cid in channel_cfg and cid not in blocked_channels and channel_cfg[cid].get("lang") != LANG_EN:
            for c in season_candidates_from_uploads(cid, items, videos, channel_cfg[cid].get("kind") or KIND_SERIES):
                c["countries"] = list(channel_cfg[cid].get("countries", []))
                c["curated"] = not channel_cfg[cid].get("auto")
                candidates.append(c)

    candidates, false_names = false_uploads(candidates, known_works(state), state.get("views", {}))
    if false_names:
        report.append(f"- another series' videos under a false name, left out ({len(false_names)}): {', '.join(false_names)}")

    # Pick the best source for every (series, season): official list first, then most episodes.
    # A dubbed upload is worth a few episodes more than one in the original language.
    def score(c: dict) -> tuple:
        if "dub" not in c:
            c["dub"] = c.get("kind") == KIND_SERIES and audio_of(
                c["texts"][:1], [e.get("title") or "" for e in c["episodes"][:12]]) == DUBBED
        return c["curated"], len(c["episodes"]) * (DUB_WORTH if c["dub"] else 1), c["source"] == "playlist"

    folded = fold_ordinal_titles(candidates)
    if folded:
        report.append(f"- lists named \"X الأول / الثاني …\" taken as seasons of X: {folded}")
    best = merge_counted_seasons(merge_numbered_seasons(pick_sources(candidates, score), score), score)
    if EN_LISTS:
        why = ", ".join(f"{n} {k}" for k, n in EN_LISTS.most_common() if k not in ("read", "accepted"))
        report.append(f"- English cartoon lists: {EN_LISTS['accepted']} of {EN_LISTS['read']} accepted"
                      + (f" (left out: {why})" if why else ""))
    if FILLED:
        report.append(f"- missing episodes filled from other uploads of the same series: {FILLED['episodes']}")
    if STRAYS:
        report.append("- videos left out of seasons: " + ", ".join(f"{n} {why}" for why, n in STRAYS.most_common()))

    by_series: dict[str, list[dict]] = collections.defaultdict(list)
    for (key, _), c in best.items():
        by_series[key].append(c)

    series_out = []
    clues: dict[str, dict] = {}   # what enrich.py reads: names of lists and videos, descriptions...
    people: dict[str, str] = {}
    people_info: dict[str, dict] = {}
    tmdb_cache = state["tmdb"]
    # Wikidata / Arabic Wikipedia fill in what TMDB doesn't know (poster, year, story).
    wiki = wikidata_details(state)
    arwiki = state.get("sources", {}).get("arwiki", {})
    arwiki_search = state.get("sources", {}).get("arwikiSearch", {})
    wanted_search: list[dict] = []
    wanted_missing: list[dict] = []
    wanted_whole: list[dict] = []   # series to look for as a whole: many gaps, no beginning, a season missing
    elcinema = state.get("sources", {}).get("elcinema", {})
    el_episodes = state.get("sources", {}).get("elcinemaEpisodes", {})
    el_people = state.get("sources", {}).get("elcinemaPeople", {})
    wanted_articles: list[str] = []
    wanted_elcinema: list[dict] = []
    wanted_works: list[int] = []
    wanted_people: list[int] = []
    # Most-watched series first: TMDB lookups stop at a deadline, and the lists of what to look
    # up next on elCinema / Wikipedia keep this order, so gaps in popular series fill first.
    programme_texts = state.get("programmeTexts", {})
    wanted_texts: dict[str, list[str]] = {}
    channel_recs = {c["id"]: c for c in state["channels"].values()}
    all_views = state.get("views", {})
    order = sorted(by_series, key=lambda k: -sum(all_views.get(e["v"], 0) for c in by_series[k] for e in c["episodes"]))
    for key in order:
        seasons = by_series[key]
        seasons.sort(key=lambda c: c["season"])
        first = seasons[0]
        kind = _majority([c.get("kind", KIND_SERIES) for c in seasons], 0.5) or first.get("kind", KIND_SERIES)
        channel_countries = list(first["countries"])
        hinted = country_hints(*[t for s in seasons for t in s["texts"][:1]], first["title"])
        # Where a series is from: elCinema, then TMDB, then words in its titles
        # ("المسلسل السوري"), and only then the channel's country (channels upload others' series).
        countries = hinted or channel_countries
        found = state.get("foundEpisodes", {}).get(key)
        if found:   # missing episodes found by searching YouTube
            seasons = [_with_found(s, found.get(str(s["season"])) or {}, videos) for s in seasons]
        all_eps = [e for s in seasons for e in s["episodes"]]
        uploads = sorted(e["p"] for e in all_eps if e["p"])
        first_upload = _date(uploads[0]) if uploads else None
        last_upload = _date(uploads[-1]) if uploads else None

        if normalize(first["title"]) in GENERIC_TITLES or len(match_key(first["title"])) < 2 \
                or is_descriptor_only(first["title"]):
            continue   # a genre word or label, not a series name

        english = first.get("lang") == LANG_EN
        dubbed = kind == KIND_SERIES and looks_dubbed(*[t for s in seasons for t in s["texts"][:1]])
        meta = None
        originals = original_names(first["title"], [t for s in seasons for t in s["texts"][:1]],
                                   [e.get("title") or "" for e in all_eps], dubbed) \
            if kind != KIND_SHOW else []
        # TMDB knows few Arabic programmes: only the most-watched ones are looked up.
        popular = kind == KIND_SHOW and sum(all_views.get(e["v"], 0) for e in all_eps) >= TMDB_PROGRAMME_VIEWS
        if tmdb and (kind != KIND_SHOW or popular):
            cached = tmdb_cache.get(key)
            if cached and cached.get("v") != TMDB_CACHE_VERSION:
                # recorded by older code (worse matching, no actor photos): look it up again
                cached = None
            # Not found before, but TMDB's country list knows this title: look it up again now.
            idx_id = tmdb_index.find(first["title"], countries, first_upload.year if first_upload else None) \
                if tmdb_index and not popular else None
            if cached and not cached.get("data") and idx_id and cached.get("idx") != idx_id:
                cached = None
            if english and cached and cached.get("en") != TMDB_ENGLISH_VERSION:
                cached = None   # found or missed by the older search, which compared Arabic names
            if dubbed and cached and not cached.get("data") and cached.get("dub") != TMDB_DUBBED_VERSION:
                cached = None   # missed by the older search, which only took Arabic originals
            if originals and cached and not cached.get("data") and cached.get("orig") != originals:
                cached = None   # its original name wasn't known (or not this one) at the last search
            ttl = TMDB_FOUND_TTL if cached and cached.get("data") else TMDB_MISSING_TTL
            if cached and (today - dt.date.fromisoformat(cached["at"])).days < ttl:
                meta = cached.get("data")
            elif tmdb_deadline is not None and time.monotonic() > tmdb_deadline:
                meta = cached.get("data") if cached else None   # look it up on the next run
            else:
                try:
                    # The local list first (exact name, right country / year), then a search.
                    meta = tmdb.details(idx_id) if idx_id else None
                    if not meta and english:
                        # by its English name (YouTube's upload year says nothing about an old cartoon)
                        meta = tmdb.find_series(first["title"], [], None, any_language=True, english=True)
                    elif not meta and popular:
                        meta = tmdb.find_programme(first["title"], countries)
                    if not meta and originals:
                        meta = tmdb.find_original(originals, first_upload.year if first_upload else None,
                                                  cartoon=kind == KIND_CARTOON)
                    if not meta and not english and not popular:
                        meta = tmdb.find_series(first["title"], countries,
                                                first_upload.year if first_upload else None,
                                                any_language=kind == KIND_CARTOON or dubbed)
                except Exception as exc:  # network hiccups must not kill the run
                    log.warning("TMDB lookup failed for %s: %s", first["title"], exc)
                    meta = cached.get("data") if cached else None
                tmdb_cache[key] = {"at": today.isoformat(), "data": meta, "v": TMDB_CACHE_VERSION,
                                   **({"idx": idx_id} if idx_id else {}),
                                   **({"en": TMDB_ENGLISH_VERSION} if english else {}),
                                   **({"orig": originals} if originals else {}),
                                   **({"dub": TMDB_DUBBED_VERSION} if dubbed else {})}
        elif tmdb_cache.get(key) and (not english or tmdb_cache[key].get("en") == TMDB_ENGLISH_VERSION):
            meta = tmdb_cache[key].get("data")

        meta = meta or {}
        kids_share = made_for_kids_share(all_eps, state.get("kidsVideos", {}))
        if english and meta.get("tmdbId") and 16 not in meta.get("genreIds", []):
            EN_LISTS["not a cartoon (TMDB)"] += 1
            continue   # TMDB knows it, and it isn't animation: a live-action show
        if kind == KIND_CARTOON and meta.get("tmdbId") and 16 not in meta.get("genreIds", []):
            kind = KIND_SERIES   # TMDB knows it, and it isn't animation: a dubbed drama
        for name, img in (meta.get("profiles") or {}).items():
            people.setdefault(name, img)
        if meta.get("countries"):
            arab = [c for c in meta["countries"] if c in ARAB_COUNTRIES]
            if arab:
                countries = arab
        first_air = None
        if meta.get("firstAirDate"):
            try:
                first_air = dt.date.fromisoformat(meta["firstAirDate"])
            except ValueError:
                pass
        wd = wiki.get(match_key(first["title"])) or {}
        # elCinema for what TMDB doesn't have (looked up on the next full run if new).
        el = (elcinema.get(key) or {}).get("data") or {}
        el_entry = elcinema.get(key)
        retry = el_entry and ((dubbed and not el.get("year") and el_entry.get("foreign") != ELCINEMA_FOREIGN_VERSION)
                              or (not el and el_entry.get("near") != ELCINEMA_NEAR_VERSION))
        if (not el_entry or el_entry.get("v") != ELCINEMA_DATA_VERSION or retry) and kind != KIND_CARTOON \
                and not (meta.get("poster") and meta.get("overview") and first_air):
            # (no YouTube upload year here: old series are often uploaded decades later)
            wanted_elcinema.append({"key": key, "title": first["title"], "countries": countries,
                                    "year": (first_air.year if first_air else None) or wd.get("year"),
                                    "episodes": len(first["episodes"]), **({"foreign": True} if dubbed else {})})
        el_arab = [c for c in el.get("countries") or [] if c in ARAB_COUNTRIES]
        if el_arab:
            countries = el_arab
        channel_rec = channel_recs.get(first["channelId"]) or {}
        if not countries and kind == KIND_SHOW:
            # A programme is made by the channel that shows it: the country the channel gives
            # on YouTube, or the one its name gives away ("تلفزيون قطر").
            c = channel_rec.get("country") or channel_country(channel_rec.get("title") or channel_titles.get(first["channelId"], ""))
            if c in ARAB_COUNTRIES:
                countries = [c]
        page = wd.get("arwiki")
        if not page and kind != KIND_SHOW and not first.get("lang") and not meta.get("overview") and not el.get("overview"):
            # Not linked on Wikidata: search Arabic Wikipedia for the name (next run).
            found = arwiki_search.get(key)
            if found is None:
                wanted_search.append({"key": key, "title": first["title"], "year": first_air.year if first_air else None})
            page = (found or {}).get("page")
        if page and not meta.get("overview") and page not in arwiki:
            wanted_articles.append(page)
        wiki_entry = arwiki.get(page or "") or {}
        wiki_text = wiki_entry.get("text") or None
        year = first_air.year if first_air else (el.get("year") or wd.get("year"))
        texts = [first["title"]] + [t for s in seasons for t in s["texts"]]
        latest_season = seasons[-1]
        span = (_date(max(e["p"] for e in latest_season["episodes"] if e["p"])) -
                _date(min(e["p"] for e in latest_season["episodes"] if e["p"]))).days \
            if any(e["p"] for e in latest_season["episodes"]) else None
        ramadan = detect_ramadan(
            first_air if len(seasons) == 1 else None,
            _date(min((e["p"] for e in latest_season["episodes"] if e["p"]), default=0)),
            span, len(latest_season["episodes"]), *[t for t in latest_season["texts"]],
        )
        numbers = [e["n"] for e in latest_season["episodes"] if e["n"]]
        if year is None:
            # Not known from TMDB / elCinema / Wikidata: the year in the list's name, the Ramadan
            # it aired in, or the upload year when it was uploaded as it aired (an old series
            # uploaded all at once, or years later, says nothing about when it was made).
            year = (year_in_text(*[s["texts"][0] for s in seasons if s["texts"]], today=today) if kind != KIND_SHOW else None) \
                or (ramadan if seasons[0] is latest_season or len(seasons) == 1 else None) \
                or (first_upload.year if first_upload and (kind == KIND_SHOW or uploaded_as_aired(seasons[0]["episodes"])) else None)
        status = detect_status(meta.get("status"), numbers,
                               meta.get("episodeCount") if len(seasons) == 1 else None,
                               last_upload, today)
        # Complete, or which episodes are missing (elCinema / TMDB know how many there are).
        completeness: dict[int, dict] = {}
        if seasons[0]["season"] == 1 and kind != KIND_SHOW:
            expected = el.get("episodes") or (meta.get("episodeCount") if len(seasons) == 1 else None)
            miss = missing_numbers([e["n"] for e in seasons[0]["episodes"]], expected)
            if miss is not None:
                completeness[1] = {"total": expected}
                if not miss:
                    if len(seasons) == 1:
                        status = "complete"
                elif status != "ongoing":
                    completeness[1]["missing"] = ranges(miss)
                    if len(miss) <= MISSING_MAX:
                        wanted_missing.append({"key": key, "title": first["title"], "season": 1, "n": miss})
        # Holes inside a season's numbering (also where the total isn't known, and in later seasons).
        if kind != KIND_SHOW:
            for s in seasons:
                if completeness.get(s["season"], {}).get("missing") is not None:
                    continue
                holes = internal_gaps([e["n"] for e in s["episodes"]])
                if holes:
                    completeness.setdefault(s["season"], {})["missing"] = ranges(holes)
                    if len(holes) <= MISSING_MAX and status != "ongoing":
                        wanted_missing.append({"key": key, "title": first["title"], "season": s["season"], "n": holes})
        starts = _season_starts(seasons) if kind != KIND_SHOW else {}
        if kind != KIND_SHOW and not english:
            lacking = [s["season"] for s in seasons
                       if s["season"] in starts or len(_numbers_in(completeness.get(s["season"], {}).get("missing"))) > WHOLE_FROM]
            have_seasons = {s["season"] for s in seasons}
            lacking += [n for n in range(1, min(max(have_seasons), 12)) if n not in have_seasons]
            wanted_whole += [{"key": key, "title": first["title"], "season": n, "countries": countries}
                             for n in sorted(set(lacking))[:3]]
        cast = meta.get("cast") or el.get("cast") or next((s["starring"] for s in seasons if s["starring"]), [])
        # elCinema: about the cast and directors (photos where TMDB has none), and episode titles / summaries.
        crew = cast + (meta.get("directors") or el.get("directors") or [])
        for name, pid in (el.get("personIds") or {}).items():
            if name not in crew:
                continue
            entry = el_people.get(str(pid))
            if entry is None or entry.get("v") != ELCINEMA_PEOPLE_VERSION:
                wanted_people.append(pid)
            if entry is None:
                continue
            if entry.get("photo") and name not in people:
                people[name] = entry["photo"]
            info = {k: entry[k] for k in PERSON_INFO_KEYS if entry.get(k)}
            if info:
                people_info.setdefault(name, info)
        season_eps: dict[int, dict] = {}
        if el.get("id"):
            for s in seasons:
                wid = (el.get("parts") or {}).get(str(s["season"])) or (el["id"] if s["season"] == 1 else None)
                if wid is None:
                    continue
                entry = el_episodes.get(str(wid))
                if entry is None:
                    wanted_works.append(wid)
                else:
                    season_eps[s["season"]] = entry.get("eps") or {}
        list_titles = [s["texts"][0] for s in seasons if s["texts"]]
        video_titles = [e["title"] for e in all_eps if e.get("title")]
        audio = audio_of(list_titles, video_titles) if kind != KIND_SHOW and not english else None
        rerun = kind == KIND_SERIES and status == "ongoing" and is_rerun(
            year, [s["season"] for s in seasons], [e["p"] for e in latest_season["episodes"] if e["p"]],
            lambda p: _date(p).year)
        thumb_vid = first["episodes"][0]["v"]
        overview = meta.get("overview") or el.get("overview") or wiki_text or next(
            (d for d in (clean_description(t) for s in seasons for t in s["texts"][1:]) if d), None)
        said = programme_texts.get(key) or {}
        if not english and (not overview or (kind != KIND_SHOW and not cast)):
            # What its episodes' descriptions share: the story, and the cast they name.
            overview = overview or said.get("text")
            cast = cast or said.get("starring") or []
            old = said and (today - dt.date.fromisoformat(said["at"])).days > PROGRAMME_TEXT_RETRY_DAYS
            if not said or (old and not overview) or (kind != KIND_SHOW and "starring" not in said):
                newest = sorted(all_eps, key=lambda e: -(e["p"] or 0))[:3]
                if len(newest) >= 2:
                    wanted_texts[key] = [e["v"] for e in newest]
        sid = _series_id(first.get("idKey") or key)
        clues[sid] = {
            "lists": list_titles, "videos": video_titles[:400], "texts": [t for s in seasons for t in s["texts"][1:]],
            "original": originals, "arab": bool(el_arab or hinted or any(c in ARAB_COUNTRIES for c in meta.get("countries") or [])),
            "origin": el.get("countries") or (meta.get("countries") if meta.get("tmdbId") else None) or [],
            "names": [n for n in (el.get("title"), meta.get("name")) if n and has_arabic(n)],
            "year": (first_air.year if first_air else None) or el.get("year") or wd.get("year"),
        }
        series_out.append({
            "id": sid,
            "title": first["title"],
            "titleEn": meta.get("nameEn") or el.get("nameEn"),
            "overview": overview,
            "poster": meta.get("poster") or el.get("poster") or wd.get("image") or wiki_entry.get("image"),
            "backdrop": meta.get("backdrop"),
            "thumb": f"https://i.ytimg.com/vi/{thumb_vid}/hqdefault.jpg",
            "year": year,
            "countries": countries,
            "genres": with_kids_genre(_genres_for(kind, meta, texts + [" ".join(el.get("genres") or []),
                                                                  meta.get("overview") or el.get("overview") or wiki_text or ""]),
                                      kind, kids_share),
            "kind": kind,
            **({"lang": first["lang"]} if first.get("lang") else {}),
            "ramadan": ramadan,
            "status": status,
            "rating": meta.get("rating") or el.get("rating"),
            "cast": cast,
            "directors": meta.get("directors") or el.get("directors", []),
            "channelId": first["channelId"],
            # Programmes without a poster: the channel's picture goes on the one the app draws.
            **({"logo": channel_rec["thumb"]} if kind == KIND_SHOW and channel_rec.get("thumb")
               and not (meta.get("poster") or el.get("poster")) else {}),
            "tmdbId": meta.get("tmdbId"),
            "updatedAt": uploads[-1] if uploads else 0,
            **_popularity(state, key, all_eps, today),
            **({"airs": airs} if not rerun and (airs := airing_schedule(latest_season["episodes"], status, today)) else {}),
            **({"rerun": True} if rerun else {}),
            **({"audio": audio} if audio else {}),
            "seasons": [{
                "n": s["season"],
                "playlistId": s["playlistId"],
                **completeness.get(s["season"], {}),
                **starts.get(s["season"], {}),
                "episodes": [{"v": e["v"], "n": (n := e["n"] if isinstance(e["n"], int) and e["n"] > 0 else i),
                              "d": e["d"] or 0, "p": e["p"] or 0, **({"x": 1} if not e["e"] else {}),
                              **({"a": e["alts"]} if e.get("alts") else {}),
                              **marks.get(e["v"], {}),
                              **_episode_text(season_eps.get(s["season"], {}).get(str(n)))}
                             for i, e in enumerate(s["episodes"], 1)],
            } for s in seasons],
        })
        if tmdb and not meta:
            report.append(f"- no TMDB match: {first['title']}")

    actors = [n for src in (tmdb_cache, elcinema) for x in src.values() for n in ((x.get("data") or {}).get("cast") or [])]
    series_out = enrich(series_out, clues, actors, report)
    series_out = merge_duplicate_titles(series_out, report)
    report.append(f"- spellings of actors' names joined: {one_spelling(series_out, people, people_info)}")
    loose = [s for s in series_out if is_loose_clip(s)]
    if loose:
        report.append(f"- left out, one or two videos nothing is known about: {', '.join(s['title'] for s in loose)}")
        gone = {id(s) for s in loose}
        series_out = [s for s in series_out if id(s) not in gone]
    views = state.get("views", {})
    weak = [s for s in series_out if is_weak_programme(s, views, today)]
    if weak:
        report.append(f"- programmes left out ({len(weak)}): one event's coverage, or a few old videos hardly "
                      f"watched: {', '.join(s['title'] for s in weak)}")
        gone = {id(s) for s in weak}
        series_out = [s for s in series_out if id(s) not in gone]
    for series in series_out:
        trim_programme(series)
        if best := best_episodes(series, views):
            series["best"] = best
    series_out.sort(key=lambda s: -s["updatedAt"])
    state["arwikiWanted"] = list(dict.fromkeys(wanted_articles))
    state["arwikiSearchWanted"] = wanted_search
    views_by = {x["id"]: x.get("views", 0) for x in series_out}
    id_of = {k: _series_id(by_series[k][0].get("idKey") or k) for k in by_series if by_series[k][0].get("idKey")}
    wanted_missing.sort(key=lambda w: -views_by.get(id_of.get(w["key"]) or _series_id(w["key"]), 0))
    wanted_elcinema.sort(key=lambda w: -views_by.get(id_of.get(w["key"]) or _series_id(w["key"]), 0))
    wanted_search.sort(key=lambda w: -views_by.get(id_of.get(w["key"]) or _series_id(w["key"]), 0))
    state["missingWanted"] = wanted_missing
    wanted_whole.sort(key=lambda w: -views_by.get(id_of.get(w["key"]) or _series_id(w["key"]), 0))
    state["wholeWanted"] = wanted_whole[:600]
    state["programmeTextsWanted"] = dict(sorted(wanted_texts.items(), key=lambda kv: -views_by.get(_series_id(kv[0]), 0)))
    # Dramas first: elCinema knows few programmes, and only well-known ones are worth the wait.
    shows = {x["id"]: x["kind"] == KIND_SHOW and x.get("views", 0) < ELCINEMA_PROGRAMME_VIEWS for x in series_out}
    wanted_elcinema.sort(key=lambda w: shows.get(id_of.get(w["key"]) or _series_id(w["key"]), True))
    state["elcinemaWanted"] = wanted_elcinema
    state["lengthsWanted"] = [e["v"] for x in sorted(series_out, key=lambda x: -x.get("views", 0))
                              for se in x["seasons"] for e in se["episodes"] if e["v"] not in videos]
    # Series found on elCinema before its genres were read: most watched first.
    state["elcinemaGenresWanted"] = [
        k for k in sorted(by_series, key=lambda k: -views_by.get(_series_id(k), 0))
        if ((elcinema.get(k) or {}).get("data") or {}).get("id") and "genres" not in elcinema[k]["data"]]
    state["elcinemaWantedWorks"] = list(dict.fromkeys(wanted_works))
    state["elcinemaWantedPeople"] = list(dict.fromkeys(wanted_people))
    channels_out = []
    for cid in sorted({s["channelId"] for s in series_out}):
        cfg = channel_cfg.get(cid, {})
        rec = next((c for c in state["channels"].values() if c["id"] == cid), {})
        title = cfg.get("name") or rec.get("title") or channel_titles.get(cid) or cid
        channels_out.append({"id": cid, "title": title, "thumb": rec.get("thumb"),
                             "countries": cfg.get("countries", [])})
    described = describe(series_out, clues, {c["id"]: c["title"] for c in channels_out})
    report.append(f"- a line of plain facts for {described} titles without a description")
    return {
        "version": CATALOG_VERSION,
        "generatedAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds"),
        "channels": channels_out,
        "people": dict(sorted(people.items())),
        "series": series_out,
        PEOPLE_INFO: people_info,   # taken out before writing: published as people/<shard>.cbor.gz
    }


# ---------------------------------------------------------------------------
def effective_mode(state: dict, ch: dict, cfg: dict) -> str:
    """Channels that put episodes online without series playlists: also group their uploads."""
    mode = cfg.get("mode", "playlists")
    if mode == "playlists" and ch.get("videoCount", 0) >= 30 and \
            state.get("channelYield", {}).get(ch["id"], 99) < LOW_YIELD:
        return "both"
    return mode


def is_resting(state: dict, channel_id: str, today: dt.date) -> bool:
    """Was read, gives the catalog nothing, and was last read less than IDLE_REST_DAYS ago."""
    last = state.get("channelCheckedAt", {}).get(channel_id)
    return bool(last) and state.get("channelYield", {}).get(channel_id) == 0 and \
        (today - dt.date.fromisoformat(last)).days < IDLE_REST_DAYS


def quota_day(now: dt.datetime | None = None) -> str:
    """YouTube's quota resets at midnight Pacific time (07:00-08:00 UTC)."""
    now = now or dt.datetime.now(dt.timezone.utc)
    return (now - dt.timedelta(hours=8)).date().isoformat()


def run_budget(state: dict, wanted: int, day: str) -> int:
    """This run's share of the day's quota, after what earlier runs of the same day used."""
    q = state.get("quota") or {}
    used = q.get("used", 0) if q.get("day") == day else 0
    return max(0, min(wanted, DAILY_QUOTA - used))


QUICK_HOURS_UTC = (13, 17, 21, 2)   # the quick runs in catalog.yml
FULL_DUE_HOUR_UTC = 10              # the full run is scheduled for 09:17


def wants_full_run(state: dict, now: dt.datetime | None = None) -> bool:
    """A quick run that should be the day's full run instead: GitHub sometimes skips or
    delays the 09:17 schedule, and then nothing would fill in episode lengths, look up
    posters or search for new series that day."""
    now = now or dt.datetime.now(dt.timezone.utc)
    return state.get("lastFullDay") != quota_day(now) and now.hour >= FULL_DUE_HOUR_UTC


def quick_budget(state: dict, now: dt.datetime | None = None) -> int:
    """A quick run's share of the day's quota. Once the full run is done, what it left is
    shared by the quick runs still to come (it would be lost at midnight Pacific time)."""
    now = now or dt.datetime.now(dt.timezone.utc)
    day = quota_day(now)
    if state.get("lastFullDay") != day:
        return QUICK_BUDGET
    q = state.get("quota") or {}
    left = DAILY_QUOTA - (q.get("used", 0) if q.get("day") == day else 0)
    pos = (now.hour - 8) % 24
    if in_hourly_window(now.date()):
        # Around Ramadan there is a run every hour: an equal share each, or the afternoon's
        # runs would leave nothing for the evening, when the new episodes come out.
        return max(QUICK_BUDGET // 4, left // (24 - pos))
    slots = max(1, sum(1 for h in QUICK_HOURS_UTC if (h - 8) % 24 >= pos - 1))
    return max(QUICK_BUDGET, left // slots)


def note_quota(state: dict, day: str, used: int) -> None:
    q = state.get("quota") or {}
    if q.get("day") != day:
        q = {"day": day, "used": 0}
    q["used"] = q.get("used", 0) + used
    state["quota"] = q


def fetch_all(fetcher: Fetcher, discovery: Discovery, entries: list[dict], playlists_cfg: list[dict],
              today: dt.date, feeds: Feeds | None = None,
              titles: list[tuple[str, str]] | None = None,
              quick: bool = False) -> tuple[dict[str, dict], list, bool, int]:
    """Spend today's quota where it helps most, cheapest essentials first:

    1. episode lengths / playability of what we already have (1 unit per 50 videos)
    2. playlists waiting to be judged, then re-reading channels whose free RSS feed
       shows new uploads (plus a slow rotation through all channels as a safety net)
    3. searching for new series (100 units each) with what is left
    4. today's view counts of recent series, then re-checking a slice of old videos for deletions.

    A quick run (several times a day) only does the cheap part of 2: channels whose feed
    shows new uploads, and the lengths of those new episodes.

    Running out of quota at any point never drops known channels from the catalog:
    channels resolved earlier are always included (that needs no API call).
    """
    yt = fetcher.yt
    quota_hit = False
    queued = 0

    def left() -> int:
        return getattr(yt, "budget", 10_000) - getattr(yt, "used", 0)

    entries = entries + [c for cid, c in discovery.promoted_channels().items()
                         if cid not in {e.get("id") for e in entries}]
    channel_cfg: dict[str, dict] = {}
    resolved = []
    for c in entries:
        ch = fetcher.resolve_cached(c)
        if ch is None and not quota_hit:
            try:
                ch = fetcher.resolve_channel(c)
            except QuotaExhausted as exc:
                quota_hit = True
                log.warning("quota reached while resolving channels: %s", exc)
        if ch and ch["id"] not in channel_cfg:
            channel_cfg[ch["id"]] = c
            resolved.append((ch, c))

    changed: set[str] = set()
    try:
        # 1. What we have, made complete.
        if not quick:
            fetcher.fetch_details_for(discovery.pending_video_ids())
            fetcher.fetch_missing_details(max_videos=DETAILS_PER_RUN)

        # 2. New episodes: channels with fresh uploads first (free feeds), then rotation.
        if feeds is not None:
            changed = fetcher.channels_with_news(feeds, [ch["id"] for ch, _ in resolved])
            log.info("feeds: %d channels have new uploads (%d feeds read, %d failed)",
                     len(changed), feeds.ok, feeds.failed)

        # Channels whose series all come from others, or that have none: read once in a while only.
        for ch, _ in resolved:
            if is_resting(fetcher.state, ch["id"], today):
                changed.discard(ch["id"])

        def due(ch: dict, c: dict) -> bool:
            if quick:
                return ch["id"] in changed
            if is_resting(fetcher.state, ch["id"], today):
                return False
            last = fetcher.state["channelCheckedAt"].get(ch["id"])
            if last == today.isoformat():
                return False
            if ch["id"] in changed or not last or feeds is None or feeds.ok == 0:
                return True
            # Found channels that rarely give series are read less often.
            slow = c.get("poor") or (c.get("auto") and fetcher.state.get("channelYield", {}).get(ch["id"]) == 0)
            return (today - dt.date.fromisoformat(last)).days >= ROTATE_DAYS * (4 if slow else 1)

        # (channels never read come first: they may bring whole series)
        order = sorted(resolved, key=lambda p: (p[0]["id"] in fetcher.state["channelCheckedAt"],
                                                p[0]["id"] not in changed,
                                                fetcher.state["channelCheckedAt"].get(p[0]["id"], "")))
        started_uploads = 0
        for ch, c in order:
            if not due(ch, c):
                continue
            if left() < (100 if quick else REFRESH_FLOOR):
                log.info("keeping the rest of the quota for searches; other channels wait for the next run")
                break
            mode = effective_mode(fetcher.state, ch, c)
            if mode == "both" and c.get("mode") != "both" and ch["id"] not in fetcher.state["uploads"]:
                # switching a channel to reading its uploads: a few per run
                if started_uploads >= NEW_UPLOAD_CHANNELS_PER_RUN:
                    mode = "playlists"
                else:
                    started_uploads += 1
            log.info("refreshing %s (%s, %s)", ch["title"], ch["id"], mode)
            fetcher.refresh_channel(ch, mode)
            changed.discard(ch["id"])
        if quick:
            if discovery.enabled and fetcher.state.get("lastFullDay") == quota_day() and not in_hourly_window(today):
                # Quota today's full run left over: a few more searches for series with gaps.
                discovery.search_gaps(fetcher.state.get("wholeWanted", []), today,
                                      min(QUICK_GAP_SEARCHES, max(0, left() - 250) // 100))
            # new episodes first, then whatever lengths the rest of this run's share can fetch
            fetcher.fetch_missing_details(max_videos=max(QUICK_DETAILS, (left() - 50) * 50))
            return channel_cfg, resolved, quota_hit, queued
        extra = {p["id"]: {"origin": "config", "countries": p.get("countries", []), "kind": p.get("kind", KIND_SERIES),
                           **({"lang": p["lang"]} if p.get("lang") else {})}
                 for p in playlists_cfg if p.get("id")}
        extra.update({k: v for k, v in discovery.discovered_playlists().items() if k not in extra})
        fetcher.refresh_extra_playlists(extra)
        fetcher.fetch_missing_details(max_videos=DETAILS_PER_RUN)

        # 3. Look for more series with what is left (keeping a reserve for tomorrow's checks).
        # (With little quota left no searches run, but found playlists still get downloaded.)
        # Series that lack many episodes or their beginning, the most watched first.
        if discovery.enabled and left() > 1500:
            discovery.search_gaps(fetcher.state.get("wholeWanted", []), today, GAP_SEARCHES_PER_RUN)
        if discovery.enabled and left() > 600:
            queued = discovery.search(today, titles, max_searches=max(0, (left() - SEARCH_RESERVE) // 100))
            fetcher.fetch_details_for(discovery.pending_video_ids())

        # Episodes missing from series whose full length is known (a few searches a day).
        if left() > 900:
            fetcher.search_missing(fetcher.state.get("missingWanted", []), today,
                                   min(MISSING_SEARCHES_PER_RUN, (left() - 500) // 100))

        # Cheap details: channels' countries, and programme descriptions (1 unit per 50).
        if left() > 400:
            try:
                fetcher.fill_channel_countries()
                wanted = dict(list(fetcher.state.get("programmeTextsWanted", {}).items())[:PROGRAMME_TEXTS_PER_RUN])
                fetcher.fetch_programme_texts(wanted, today)
            except RateLimited:
                pass

        # 4. Today's view counts of recent series (for "most watched this week").
        if left() > 300:
            fetcher.refresh_views(min(VIEWS_PER_RUN, (left() - 200) * 50))

        # 5. Weed out deleted videos.
        if left() > 200:
            fetcher.recheck_videos(min(RECHECK_PER_RUN, (left() - 100) * 50))
    except QuotaExhausted as exc:
        quota_hit = True
        log.warning("stopped fetching: %s", exc)
    finally:
        # Channels with news that couldn't be read this time: flag them again next run.
        for cid in changed:
            fetcher.state.get("feedSeen", {}).pop(cid, None)
    return channel_cfg, resolved, quota_hit, queued


BASE_FILE = "catalog-base.json.gz"
IMAGES_MINUTES = 8
IMAGES_PER_RUN = 6000


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--channels", default="channels.yaml")
    ap.add_argument("--state", default="out/state.json")
    ap.add_argument("--out", default="out")
    ap.add_argument("--quick", action="store_true",
                    help="only fetch new episodes of channels whose feed shows new uploads")
    ap.add_argument("--corrections", default="corrections.yaml", help="fixes by hand (see curation.py)")
    ap.add_argument("--issues", default=None, help="JSON of open catalog-fix issues (the workflow downloads them)")
    ap.add_argument("--print-mode", action="store_true",
                    help="only print whether this run should be 'quick' or 'full', then stop")
    ap.add_argument("--budget", type=int, default=int(os.environ.get("YT_QUOTA_BUDGET", 0)) or None)
    ap.add_argument("--minutes", type=float, default=float(os.environ.get("CATALOG_MINUTES", 40)),
                    help="stop fetching after this many minutes; the next run continues")
    args = ap.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")

    if args.print_mode:
        st = load_state(Path(args.state))
        print("quick" if args.quick and not wants_full_run(st) else "full")
        return 0

    yt_key = os.environ.get("YOUTUBE_API_KEY")
    if not yt_key:
        log.error("YOUTUBE_API_KEY is not set")
        return 2
    tmdb_key = os.environ.get("TMDB_API_KEY")

    cfg = yaml.safe_load(Path(args.channels).read_text(encoding="utf-8"))
    state_path = Path(args.state)
    state = load_state(state_path)
    started = time.monotonic()
    day = quota_day()
    args.budget = run_budget(state, args.budget or (quick_budget(state) if args.quick else FULL_BUDGET), day)
    yt = YouTube(yt_key, budget=args.budget, deadline=started + args.minutes * 0.7 * 60)
    fetcher = Fetcher(yt, state)
    today = _today()

    entries = [c for c in cfg.get("channels") or [] if c.get("enabled", True)]
    blocked_channels = set(cfg.get("blocked_channels") or [])
    blocked_playlists = set(cfg.get("blocked_playlists") or [])
    discovery = Discovery(fetcher, cfg.get("discovery") or {}, blocked_channels, blocked_playlists)
    tmdb = Tmdb(tmdb_key) if tmdb_key else None

    # Outside lists of known series (refreshed weekly; optional, never fatal).
    from_wikidata = 0
    if not args.quick:
        try:
            refresh_tmdb_index(tmdb, state, today)
        except Exception as exc:
            log.warning("TMDB index not refreshed: %s", exc)
        refresh_wikidata(state, today)
        from_wikidata = discovery.enqueue(wikidata_playlists(state))
    tmdb_index = TmdbIndex(state)
    have = {match_key(t) for t in state.get("lastTitles", [])} | \
        {match_key(extract_series_title(pl["title"]) or pl["title"]) for pl in state.get("playlists", {}).values()}
    # Syria / Egypt / Jordan first; Lebanon, the Gulf, Iraq and Morocco as well.
    wanted_countries = ["SY", "EG", "JO", "LB", "KW", "SA", "AE", "IQ", "MA"]
    titles = tmdb_index.wanted_titles(have, wanted_countries, 200) + wikidata_titles(state, have, 200)
    # Syrian titles first (most under-represented), then the rest, alternating sources.
    titles.sort(key=lambda t: t[1] != "SY")

    if not args.quick:
        # elCinema (free, polite) for series TMDB doesn't know: its own time budget,
        # before YouTube, so a long YouTube day can't crowd it out.
        until = time.monotonic() + ELCINEMA_MINUTES * 60
        n = refresh_elcinema(state, state.get("elcinemaWanted", []), today, limit=ELCINEMA_PER_RUN, deadline=until)
        m = refresh_elcinema_extras(state, state.get("elcinemaWantedWorks", []), state.get("elcinemaWantedPeople", []),
                                    today, limit=ELCINEMA_EXTRAS_PER_RUN, deadline=until + ELCINEMA_EXTRAS_MINUTES * 60)
        g = refresh_elcinema_genres(state, state.get("elcinemaGenresWanted", []), limit=ELCINEMA_GENRES_PER_RUN,
                                    deadline=until + ELCINEMA_EXTRAS_MINUTES * 60)
        log.info("elCinema: %d series looked up, %d episode lists / photos, %d genre lists", n, m, g)
    channel_cfg, resolved, quota_hit, queued = fetch_all(fetcher, discovery, entries,
                                                         cfg.get("playlists") or [], today,
                                                         feeds=Feeds(), titles=titles, quick=args.quick)
    note_quota(state, day, yt.used)

    # Judge every waiting playlist whose video lengths are known (the rest wait).
    accepted = [] if args.quick else discovery.validate(
        lambda pid, pl: bool(season_candidates_from_playlist(pid, pl, state["videos"])))

    if not args.quick:
        deadline = started + args.minutes * 0.8 * 60
        found = search_arwiki(state, state.get("arwikiSearchWanted", []), today, limit=ARWIKI_SEARCH_PER_RUN,
                              deadline=deadline)
        pages = [e["page"] for e in state.get("sources", {}).get("arwikiSearch", {}).values() if e.get("page")]
        n = refresh_arwiki_summaries(state, list(dict.fromkeys(state.get("arwikiWanted", []) + pages)), today,
                                     limit=ARWIKI_PER_RUN, deadline=deadline)
        log.info("Arabic Wikipedia: %d searches, %d summaries fetched", found, n)
    report = list(fetcher.report)
    catalog = assemble(state, channel_cfg, tmdb, today, report, blocked_channels, blocked_playlists,
                       tmdb_deadline=started + args.minutes * 60, tmdb_index=tmdb_index)
    people_info = catalog.pop(PEOPLE_INFO, {})
    # Pictures: fetched on full runs (most-watched series first); every run uses what is known,
    # so quick runs' changes don't differ from the full catalog in colours / artwork.
    pics = Pictures(state, deadline=time.monotonic() + IMAGES_MINUTES * 60, limit=0 if args.quick else IMAGES_PER_RUN)
    if not args.quick:
        log.info("pictures: %d fetched", pics.fetch_for(catalog["series"]))
    catalog["series"] = merge_same_uploads(catalog["series"], same_uploads(catalog["series"], pics), report)
    # Fixes by hand: corrections.yaml, and catalog-fix issues approved by a maintainer.
    fixed = apply_corrections(catalog, load_corrections(Path(args.corrections)), report)
    used_issues: list[int] = []
    if args.issues and Path(args.issues).exists():
        try:
            items = json.loads(Path(args.issues).read_text(encoding="utf-8"))
        except ValueError as exc:
            log.warning("could not read the catalog-fix issues: %s", exc)
            items = []
        for item in items:   # one at a time: an issue is closed only when its fix took effect
            issue = item.get("issue") or item
            n = apply_corrections(catalog, parse_issue(issue, item.get("comments")), report)
            if n:
                fixed += n
                used_issues.append(issue.get("number"))
    # (last: these name other titles, and what is known about each)
    linked = link_related(catalog["series"])
    report.append(f"- linked to their other parts or remakes: {linked}")
    painted = pics.apply(catalog["series"])
    # The coming Ramadan: dates and announced series (TMDB, every few days on full runs).
    if not args.quick:
        try:
            refresh_announced(state, tmdb, today)
        except Exception as exc:
            log.warning("Ramadan series not refreshed: %s", exc)
    ramadan = ramadan_info(state, catalog["series"], today)
    if ramadan:
        catalog["ramadan"] = ramadan
    # Remember what we have (for title searches) and how many series each channel gives.
    state["lastTitles"] = [s["title"] for s in catalog["series"]]
    state["lastPlaylists"] = sorted({se["playlistId"] for s in catalog["series"] for se in s["seasons"]
                                     if se.get("playlistId")})
    yields = collections.Counter(s["channelId"] for s in catalog["series"])
    state["channelYield"] = {ch["id"]: yields.get(ch["id"], 0) for ch, _ in resolved}

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    # Never publish a catalog that lost a noticeable part of the series or episodes (an
    # outage, a parsing mistake): keep the published one and say so in the report.
    # The last full catalog: kept with the builder's state (not published: the apps read the
    # series list + episode files). Older runs published it as catalog.json.gz.
    published = _read_json_gz(out / BASE_FILE) or _read_json_gz(out / "catalog.json.gz")
    held = None if os.environ.get("CATALOG_ALLOW_DROP") == "1" else publish_guard(published, catalog)
    if held:
        log.warning("not publishing this catalog: %s", held)
        print(f"::warning::Catalog not published: {held}. The previous catalog stays. "
              "Run the workflow by hand with 'allow drop' if this is expected.")
    # The full catalog changes once a day (full run); quick runs publish only what changed
    # since then, so phones and TVs download a few KB instead of the whole catalog.
    base = published if args.quick else None
    if held and published:
        delta = catalog_delta(published, published)   # nothing changes for the apps
    elif base and base.get("series"):
        delta = catalog_delta(base, catalog)
        log.info("delta against %s: %d changed, %d removed", delta["base"], len(delta["series"]), len(delta["removed"]))
    else:
        _write_json_gz(out / BASE_FILE, catalog)              # whole catalog: the base of the next quick runs
        write_split_catalog(out, catalog)                    # series list + episode files (current app)
        write_people_info(out, people_info)                 # about actors and directors (person pages)
        delta = catalog_delta(catalog, catalog)
    _write_cbor_gz(out / "catalog-delta.cbor.gz", delta)
    if held and published and not (out / BASE_FILE).exists():
        _write_json_gz(out / BASE_FILE, published)
    # Only app versions from before the split catalog read these: no longer published.
    for old in ("catalog.json", "catalog.json.gz", "catalog-delta.json.gz"):
        (out / old).unlink(missing_ok=True)
    if not args.quick:
        state["lastFullDay"] = day
    save_state(state_path, state)
    write_json(out / "issues-applied.json", [] if held else used_issues)

    per_channel = collections.Counter(s["channelId"] for s in catalog["series"])
    lines = [
        f"# Catalog report — {catalog['generatedAt']}" + (" (quick run)" if args.quick else ""), "",
        *([f"> **Not published:** {held}. The apps keep the previous catalog.", ""] if held else []),
        f"* Titles: **{len(catalog['series'])}** — " + ", ".join(
            f"{k}: {n}" for k, n in collections.Counter(x.get("kind", "series") for x in catalog["series"]).most_common()),
        f"* Episodes: **{sum(len(se['episodes']) for s in catalog['series'] for se in s['seasons'])}**",
        f"* YouTube quota used this run: {yt.used} / {args.budget} "
        f"(today so far: {state['quota']['used']} / {DAILY_QUOTA})" + (" (stopped early to stay within the daily limits — continues next run)" if quota_hit else ""),
        f"* TMDB calls: {tmdb.calls if tmdb else 'disabled (no TMDB_API_KEY)'}; "
        f"TMDB list of known series: {len(tmdb_index)} titles",
        f"* With poster: {sum(1 for x in catalog['series'] if x.get('poster'))} "
        f"({sum(1 for x in catalog['series'] if 'wikimedia' in (x.get('poster') or ''))} from Wikidata, "
        f"{sum(1 for x in catalog['series'] if 'elcinema' in (x.get('poster') or ''))} from elCinema), "
        f"elCinema: {sum(1 for v in state.get('sources', {}).get('elcinema', {}).values() if v.get('data'))} found "
        f"/ {len(state.get('sources', {}).get('elcinema', {}))} looked up, "
        f"Arabic Wikipedia stories: {sum(1 for v in state.get('sources', {}).get('arwiki', {}).values() if v.get('text'))}, "
        f"matched on TMDB: {sum(1 for x in catalog['series'] if x.get('tmdbId'))}",
        f"* Pictures: card colour for {painted['colour']}, artwork frame for {painted['art']} series without a poster, "
        f"HD backdrop from YouTube for {painted['backdrop']} ({pics.fetched} pictures fetched this run)",
        f"* Episode lengths still unknown: {len(fetcher.missing_details())}",
        f"* Wikidata: {len((state.get('sources', {}).get('wikidata') or {}).get('items', []))} known series, "
        f"{from_wikidata} new official playlists queued",
        f"* Known titles still to look for on YouTube: {len(titles)}", "",
        "## Channels", "",
        "| Channel | Country | Series |", "|---|---|---|",
    ]
    # A channel's country is where most of its series come from (channels upload others' series).
    from_countries: dict[str, collections.Counter] = collections.defaultdict(collections.Counter)
    for x in catalog["series"]:
        from_countries[x["channelId"]].update(x.get("countries") or [])
    for ch, c in resolved:
        top = [k for k, _ in from_countries[ch["id"]].most_common(2)] or c.get("countries", [])
        lines.append(f"| {c.get('name') or ch['title']} ([{ch['id']}](https://www.youtube.com/channel/{ch['id']})) "
                     f"| {', '.join(top)} | {per_channel.get(ch['id'], 0)} |")
    dst = state.get("discovery", {})
    disc_channels = collections.Counter(dst.get("accepted", {}).values())
    lines += ["", "## Discovery", "",
              f"* New playlists checked this run: {queued}, accepted as series: {len(accepted)}",
              f"* Discovered series playlists in total: {len(dst.get('accepted', {}))}",
              f"* Waiting to be checked: {len(dst.get('pending', []))} downloaded, {len(dst.get('queue', {}))} queued",
              f"* Rejected (not series): {len(dst.get('rejected', []))}", "",
              "Channels found by discovery (add an id to `blocked_channels` in channels.yaml to hide one):", "",
              "| Channel | Series playlists |", "|---|---|"]
    for cid, n in disc_channels.most_common(60):
        title = next((p.get("channelTitle") for p in state["playlists"].values() if p["channelId"] == cid), cid)
        lines.append(f"| {title} ([{cid}](https://www.youtube.com/channel/{cid})) | {n} |")
    with_total = [se for x in catalog["series"] for se in x["seasons"] if se.get("total")]
    lines += ["", "## Completeness", "",
              f"* Seasons whose episode count is known (elCinema / TMDB): {len(with_total)}, complete: "
              f"{sum(1 for se in with_total if not se.get('missing'))}, with missing episodes: "
              f"{sum(1 for se in with_total if se.get('missing'))}",
              f"* Missing episodes found on YouTube so far: "
              f"{sum(len(v) for x in state.get('foundEpisodes', {}).values() for v in x.values())}",
              f"* Corrections applied: {fixed}" + (f" (issues {', '.join(f'#{n}' for n in used_issues)})" if used_issues else "")]
    lines += gap_lines(catalog["series"], state, today, keep=not args.quick)
    if not args.quick:
        idle = [f"- {c.get('name') or ch['title']} (`{ch['id']}`): {idle_reason(ch['id'], state, catalog)}" for ch, c in resolved
                if not c.get("promoted") and per_channel.get(ch["id"], 0) == 0]
        lines += ["", "## Needs attention", "", "### Channels in channels.yaml without any series", ""]
        lines += (idle or ["- none"]) + [""] + needs_attention(catalog, state)
    lines += ["", "## Notes", ""] + (collapse_notes(report) or ["- none"])
    (out / "REPORT.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    log.info("wrote %d series", len(catalog["series"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
