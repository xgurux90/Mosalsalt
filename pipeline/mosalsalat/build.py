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

from .arabic import has_arabic, normalize
from .classify import clean_description, country_hints, detect_ramadan, detect_status, merge_genres
from .discovery import Discovery
from .elcinema import DATA_VERSION as ELCINEMA_DATA_VERSION, refresh_elcinema, refresh_elcinema_extras
from .feeds import Feeds
from .sources import (TmdbIndex, match_key, refresh_arwiki_summaries, refresh_tmdb_index, refresh_wikidata,
                      wikidata_details, wikidata_playlists, wikidata_titles)
from .parsing import (
    KIND_CARTOON,
    KIND_SERIES,
    KIND_SHOW,
    cartoon_key,
    classify_kind,
    clean_cartoon_title,
    clean_show_title,
    is_cartoon,
    show_genre,
    split_trailing_season,
    title_variant,
    extract_series_title,
    looks_like_clip,
    parse_episode_number,
    parse_season_number,
    parse_trailing_number,
    series_key,
)
from .tmdb import Tmdb
from .youtube import QuotaExhausted, YouTube, best_thumb, parse_duration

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
REFRESH_FLOOR = 2_800         # stop re-reading channels below this, so ~13 searches can still run
DAILY_QUOTA = 9_500           # all runs of one quota day together stay under YouTube's 10,000
FULL_BUDGET = 6_800           # the daily full run; the rest is for the quick runs during the day
QUICK_BUDGET = 600            # a quick run: new episodes of channels with fresh uploads only
QUICK_DETAILS = 10_000        # video lookups in a quick run (newest first, ~200 units)
ELCINEMA_PER_RUN = 400          # series looked up on elCinema per day (about 3 pages each, 1 s apart)
ELCINEMA_MINUTES = 12
ELCINEMA_EXTRAS_PER_RUN = 500   # episode lists and actor photos (one page each)
ELCINEMA_EXTRAS_MINUTES = 9
ARWIKI_PER_RUN = 300           # Arabic Wikipedia summaries fetched per day (free, polite)
RECENT_VIEWS_DAYS = 60        # series with an episode in this many days get daily view counts
VIEWS_PER_RUN = 30_000        # at most ~600 units a day for those counts
ROTATE_DAYS = 7               # channels without feed news are still re-read this often
LOW_YIELD = 3                 # fewer playlist series than this: also group the channel's uploads
NEW_UPLOAD_CHANNELS_PER_RUN = 8
UPLOADS_FIRST_PAGES = 60      # 3,000 newest uploads on a channel's first read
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
        for k in ("origin", "countries", "kind"):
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
        for v in self.yt.videos(ids):
            found.add(v["id"])
            self.state["videos"][v["id"]] = [
                parse_duration(v["contentDetails"].get("duration")),
                1 if v.get("status", {}).get("embeddable", True) else 0,
                _epoch(v["snippet"].get("publishedAt")),
            ]
            count = (v.get("statistics") or {}).get("viewCount")
            if count is not None:
                views[v["id"]] = int(count)
        for v in ids:
            if v not in found:  # deleted / private
                self.state["videos"][v] = [0, 0, 0]
                views.pop(v, None)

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
        # series already in the catalog first, newest first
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


def _order_episodes(rows: list[dict]) -> list[dict]:
    numbered = [r for r in rows if r["n"] is not None]
    if len(numbered) >= 0.6 * len(rows):
        top = max((r["n"] for r in numbered if r["n"] > 0), default=0)
        for r in rows:
            if r["n"] == -1:
                r["n"] = top + 1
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
        return ordered + rest
    ordered = sorted(rows, key=lambda r: r["pos"])
    for idx, r in enumerate(ordered, 1):
        r["n"] = idx
    return ordered


def season_candidates_from_playlist(pid: str, pl: dict, videos: dict, default_kind: str = KIND_SERIES) -> list[dict]:
    trusted = pl.get("origin") == "config"
    default_kind = pl.get("kind") or default_kind
    kind0 = classify_kind(extract_series_title(pl["title"]) or pl["title"], pl["title"], default=default_kind)
    if kind0 != KIND_CARTOON and is_cartoon(*[i[1] for i in pl["items"][:5]]):
        kind0 = KIND_CARTOON
    if kind0 is None:
        if not trusted:
            return []
        kind0 = default_kind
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
        rows.append({
            "v": vid, "title": title, "pos": pos, "d": dur, "e": embeddable,
            "p": vpub or published, "n": parse_episode_number(title),
            "s": parse_season_number(title), "t": extract_series_title(title),
        })
    if len(rows) < MIN_EPISODES:
        return []
    durations = [r["d"] for r in rows if r["d"]]
    if durations and statistics.median(durations) < min_median:
        return []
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
    if not display or not has_arabic(display):
        display = extract_series_title(pl["title"]) or display
    if not display:
        return []
    display, trailing_season = split_trailing_season(display)
    if trailing_season and len(groups) == 1 and None in groups:
        groups = {trailing_season: groups[None]}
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

    out = []
    for season, srows in groups.items():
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
        n = parse_episode_number(title)
        if n is None or looks_like_clip(title):
            continue
        dur, embeddable, vpub = videos.get(vid, [0, 1, 0])
        name = extract_series_title(title)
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
    """Two uploads of one series, or two different series sharing a name?"""
    va, vb = normalize(a.get("variant", "")), normalize(b.get("variant", ""))
    if va and vb and va != vb and va not in vb and vb not in va:
        return False
    return True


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


def with_alternates(top: dict, others: list[dict]) -> dict:
    """Other uploads of the same episodes (other channels), by episode number, so the app
    can play one of them when the chosen video is removed or blocked. Embeddable ones only."""
    alts: dict[int, list[str]] = collections.defaultdict(list)
    for o in others:
        for e in o.get("episodes", []):
            n = e.get("n")
            if isinstance(n, int) and n > 0 and e.get("e", 1) and e.get("v"):
                alts[n].append(e["v"])
    if not alts:
        return top
    episodes = []
    for e in top.get("episodes", []):
        found = [v for v in alts.get(e.get("n"), []) if v != e.get("v")][:MAX_ALTERNATES]
        episodes.append({**e, "alts": found} if found else e)
    return {**top, "episodes": episodes}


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
        if not m or c.get("kind") == KIND_SHOW:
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
    }


PROGRAMME_EPISODES = 300   # newest episodes kept per TV programme (series keep all of theirs)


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
    candidates: list[dict] = []
    channel_titles: dict[str, str] = {}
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
        for c in season_candidates_from_playlist(pid, pl, videos, default_kind):
            c["countries"], c["curated"] = countries, curated
            candidates.append(c)
    for cid, items in state["uploads"].items():
        if cid in channel_cfg and cid not in blocked_channels:
            for c in season_candidates_from_uploads(cid, items, videos, channel_cfg[cid].get("kind") or KIND_SERIES):
                c["countries"] = list(channel_cfg[cid].get("countries", []))
                c["curated"] = not channel_cfg[cid].get("auto")
                candidates.append(c)

    # Pick the best source for every (series, season): official list first, then most episodes.
    def score(c: dict) -> tuple:
        return c["curated"], len(c["episodes"]), c["source"] == "playlist"

    best = merge_numbered_seasons(pick_sources(candidates, score), score)

    by_series: dict[str, list[dict]] = collections.defaultdict(list)
    for (key, _), c in best.items():
        by_series[key].append(c)

    series_out = []
    people: dict[str, str] = {}
    tmdb_cache = state["tmdb"]
    # Wikidata / Arabic Wikipedia fill in what TMDB doesn't know (poster, year, story).
    wiki = wikidata_details(state)
    arwiki = state.get("sources", {}).get("arwiki", {})
    elcinema = state.get("sources", {}).get("elcinema", {})
    el_episodes = state.get("sources", {}).get("elcinemaEpisodes", {})
    el_people = state.get("sources", {}).get("elcinemaPeople", {})
    wanted_articles: list[str] = []
    wanted_elcinema: list[dict] = []
    wanted_works: list[int] = []
    wanted_people: list[int] = []
    for key, seasons in by_series.items():
        seasons.sort(key=lambda c: c["season"])
        first = seasons[0]
        kind = _majority([c.get("kind", KIND_SERIES) for c in seasons], 0.5) or first.get("kind", KIND_SERIES)
        countries = list(first["countries"])
        hinted = country_hints(*[t for s in seasons for t in s["texts"][:1]], first["title"])
        if hinted:
            countries = hinted
        all_eps = [e for s in seasons for e in s["episodes"]]
        uploads = sorted(e["p"] for e in all_eps if e["p"])
        first_upload = _date(uploads[0]) if uploads else None
        last_upload = _date(uploads[-1]) if uploads else None

        if normalize(first["title"]) in GENERIC_TITLES or len(match_key(first["title"])) < 2:
            continue   # a genre word or label, not a series name

        meta = None
        if tmdb and kind != KIND_SHOW:   # TMDB rarely knows Arabic TV programmes
            cached = tmdb_cache.get(key)
            if cached and cached.get("v") != TMDB_CACHE_VERSION:
                # recorded by older code (worse matching, no actor photos): look it up again
                cached = None
            # Not found before, but TMDB's country list knows this title: look it up again now.
            idx_id = tmdb_index.find(first["title"], countries, first_upload.year if first_upload else None) \
                if tmdb_index else None
            if cached and not cached.get("data") and idx_id and cached.get("idx") != idx_id:
                cached = None
            ttl = TMDB_FOUND_TTL if cached and cached.get("data") else TMDB_MISSING_TTL
            if cached and (today - dt.date.fromisoformat(cached["at"])).days < ttl:
                meta = cached.get("data")
            elif tmdb_deadline is not None and time.monotonic() > tmdb_deadline:
                meta = cached.get("data") if cached else None   # look it up on the next run
            else:
                try:
                    # The local list first (exact name, right country / year), then a search.
                    meta = tmdb.details(idx_id) if idx_id else None
                    if not meta:
                        meta = tmdb.find_series(first["title"], countries,
                                                first_upload.year if first_upload else None,
                                                any_language=kind == KIND_CARTOON)
                except Exception as exc:  # network hiccups must not kill the run
                    log.warning("TMDB lookup failed for %s: %s", first["title"], exc)
                    meta = cached.get("data") if cached else None
                tmdb_cache[key] = {"at": today.isoformat(), "data": meta, "v": TMDB_CACHE_VERSION,
                                   **({"idx": idx_id} if idx_id else {})}
        elif tmdb_cache.get(key):
            meta = tmdb_cache[key].get("data")

        meta = meta or {}
        if kind == KIND_CARTOON and meta.get("tmdbId") and 16 not in meta.get("genreIds", []):
            kind = KIND_SERIES   # TMDB knows it, and it isn't animation: a dubbed drama
        for name, img in (meta.get("profiles") or {}).items():
            people.setdefault(name, img)
        if meta.get("countries"):
            arab = [c for c in meta["countries"] if c in {"SY", "EG", "JO", "LB", "PS", "IQ", "SA",
                                                           "KW", "AE", "QA", "BH", "OM", "MA", "TN", "DZ"}]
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
        if (not el_entry or el_entry.get("v") != ELCINEMA_DATA_VERSION) and kind != KIND_CARTOON \
                and not (meta.get("poster") and meta.get("overview")):
            # (no YouTube upload year here: old series are often uploaded decades later)
            wanted_elcinema.append({"key": key, "title": first["title"], "countries": countries,
                                    "year": (first_air.year if first_air else None) or wd.get("year"),
                                    "episodes": len(first["episodes"])})
        if not meta.get("countries") and el.get("countries"):
            countries = el["countries"]
        if wd.get("arwiki") and not meta.get("overview") and wd["arwiki"] not in arwiki:
            wanted_articles.append(wd["arwiki"])
        wiki_text = (arwiki.get(wd.get("arwiki") or "") or {}).get("text") or None
        year = first_air.year if first_air else (
            el.get("year") or wd.get("year") or (first_upload.year if first_upload else None))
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
        status = detect_status(meta.get("status"), numbers,
                               meta.get("episodeCount") if len(seasons) == 1 else None,
                               last_upload, today)
        cast = meta.get("cast") or el.get("cast") or next((s["starring"] for s in seasons if s["starring"]), [])
        # elCinema: photos of the cast TMDB has no picture of, and episode titles / summaries.
        for name, pid in (el.get("personIds") or {}).items():
            if name in people or name not in cast + (meta.get("directors") or el.get("directors") or []):
                continue
            entry = el_people.get(str(pid))
            if entry is None:
                wanted_people.append(pid)
            elif entry.get("photo"):
                people[name] = entry["photo"]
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
        thumb_vid = first["episodes"][0]["v"]
        series_out.append({
            "id": _series_id(key),
            "title": first["title"],
            "titleEn": meta.get("nameEn") or el.get("nameEn"),
            "overview": meta.get("overview") or el.get("overview") or wiki_text or next(
                (d for d in (clean_description(t) for s in seasons for t in s["texts"][1:]) if d), None),
            "poster": meta.get("poster") or el.get("poster") or wd.get("image"),
            "backdrop": meta.get("backdrop"),
            "thumb": f"https://i.ytimg.com/vi/{thumb_vid}/hqdefault.jpg",
            "year": year,
            "countries": countries,
            "genres": _genres_for(kind, meta, texts),
            "kind": kind,
            "ramadan": ramadan,
            "status": status,
            "rating": meta.get("rating") or el.get("rating"),
            "cast": cast,
            "directors": meta.get("directors") or el.get("directors", []),
            "channelId": first["channelId"],
            "tmdbId": meta.get("tmdbId"),
            "updatedAt": uploads[-1] if uploads else 0,
            **_popularity(state, key, all_eps, today),
            **({"airs": airs} if (airs := airing_schedule(latest_season["episodes"], status, today)) else {}),
            "seasons": [{
                "n": s["season"],
                "playlistId": s["playlistId"],
                "episodes": [{"v": e["v"], "n": (n := e["n"] if isinstance(e["n"], int) and e["n"] > 0 else i),
                              "d": e["d"] or 0, "p": e["p"] or 0, **({"x": 1} if not e["e"] else {}),
                              **({"a": e["alts"]} if e.get("alts") else {}),
                              **_episode_text(season_eps.get(s["season"], {}).get(str(n)))}
                             for i, e in enumerate(s["episodes"], 1)],
            } for s in seasons],
        })
        if tmdb and not meta:
            report.append(f"- no TMDB match: {first['title']}")

    for series in series_out:
        trim_programme(series)
    series_out.sort(key=lambda s: -s["updatedAt"])
    state["arwikiWanted"] = wanted_articles
    state["elcinemaWanted"] = wanted_elcinema
    state["elcinemaWantedWorks"] = list(dict.fromkeys(wanted_works))
    state["elcinemaWantedPeople"] = list(dict.fromkeys(wanted_people))
    channels_out = []
    for cid in sorted({s["channelId"] for s in series_out}):
        cfg = channel_cfg.get(cid, {})
        rec = next((c for c in state["channels"].values() if c["id"] == cid), {})
        title = cfg.get("name") or rec.get("title") or channel_titles.get(cid) or cid
        channels_out.append({"id": cid, "title": title, "thumb": rec.get("thumb"),
                             "countries": cfg.get("countries", [])})
    return {
        "version": CATALOG_VERSION,
        "generatedAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds"),
        "channels": channels_out,
        "people": dict(sorted(people.items())),
        "series": series_out,
    }


# ---------------------------------------------------------------------------
def effective_mode(state: dict, ch: dict, cfg: dict) -> str:
    """Channels that put episodes online without series playlists: also group their uploads."""
    mode = cfg.get("mode", "playlists")
    if mode == "playlists" and ch.get("videoCount", 0) >= 30 and \
            state.get("channelYield", {}).get(ch["id"], 99) < LOW_YIELD:
        return "both"
    return mode


def quota_day(now: dt.datetime | None = None) -> str:
    """YouTube's quota resets at midnight Pacific time (07:00-08:00 UTC)."""
    now = now or dt.datetime.now(dt.timezone.utc)
    return (now - dt.timedelta(hours=8)).date().isoformat()


def run_budget(state: dict, wanted: int, day: str) -> int:
    """This run's share of the day's quota, after what earlier runs of the same day used."""
    q = state.get("quota") or {}
    used = q.get("used", 0) if q.get("day") == day else 0
    return max(0, min(wanted, DAILY_QUOTA - used))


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

        def due(ch: dict) -> bool:
            if quick:
                return ch["id"] in changed
            last = fetcher.state["channelCheckedAt"].get(ch["id"])
            if last == today.isoformat():
                return False
            if ch["id"] in changed or not last or feeds is None or feeds.ok == 0:
                return True
            return (today - dt.date.fromisoformat(last)).days >= ROTATE_DAYS

        order = sorted(resolved, key=lambda p: (p[0]["id"] not in changed,
                                                fetcher.state["channelCheckedAt"].get(p[0]["id"], "")))
        started_uploads = 0
        for ch, c in order:
            if not due(ch):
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
            fetcher.fetch_missing_details(max_videos=QUICK_DETAILS)
            return channel_cfg, resolved, quota_hit, queued
        extra = {p["id"]: {"origin": "config", "countries": p.get("countries", []), "kind": p.get("kind", KIND_SERIES)}
                 for p in playlists_cfg if p.get("id")}
        extra.update({k: v for k, v in discovery.discovered_playlists().items() if k not in extra})
        fetcher.refresh_extra_playlists(extra)
        fetcher.fetch_missing_details(max_videos=DETAILS_PER_RUN)

        # 3. Look for more series with what is left (keeping a reserve for tomorrow's checks).
        # (With little quota left no searches run, but found playlists still get downloaded.)
        if discovery.enabled and left() > 600:
            queued = discovery.search(today, titles, max_searches=max(0, (left() - SEARCH_RESERVE) // 100))
            fetcher.fetch_details_for(discovery.pending_video_ids())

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


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--channels", default="channels.yaml")
    ap.add_argument("--state", default="out/state.json")
    ap.add_argument("--out", default="out")
    ap.add_argument("--quick", action="store_true",
                    help="only fetch new episodes of channels whose feed shows new uploads")
    ap.add_argument("--budget", type=int, default=int(os.environ.get("YT_QUOTA_BUDGET", 0)) or None)
    ap.add_argument("--minutes", type=float, default=float(os.environ.get("CATALOG_MINUTES", 40)),
                    help="stop fetching after this many minutes; the next run continues")
    args = ap.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")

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
    args.budget = run_budget(state, args.budget or (QUICK_BUDGET if args.quick else FULL_BUDGET), day)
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
        log.info("elCinema: %d series looked up, %d episode lists / photos", n, m)
    channel_cfg, resolved, quota_hit, queued = fetch_all(fetcher, discovery, entries,
                                                         cfg.get("playlists") or [], today,
                                                         feeds=Feeds(), titles=titles, quick=args.quick)
    note_quota(state, day, yt.used)

    # Judge every waiting playlist whose video lengths are known (the rest wait).
    accepted = [] if args.quick else discovery.validate(
        lambda pid, pl: bool(season_candidates_from_playlist(pid, pl, state["videos"])))

    if not args.quick:
        n = refresh_arwiki_summaries(state, state.get("arwikiWanted", []), today, limit=ARWIKI_PER_RUN,
                                     deadline=started + args.minutes * 0.8 * 60)
        log.info("Arabic Wikipedia: %d summaries fetched", n)
    report = list(fetcher.report)
    catalog = assemble(state, channel_cfg, tmdb, today, report, blocked_channels, blocked_playlists,
                       tmdb_deadline=started + args.minutes * 60, tmdb_index=tmdb_index)
    # Remember what we have (for title searches) and how many series each channel gives.
    state["lastTitles"] = [s["title"] for s in catalog["series"]]
    state["lastPlaylists"] = sorted({se["playlistId"] for s in catalog["series"] for se in s["seasons"]
                                     if se.get("playlistId")})
    yields = collections.Counter(s["channelId"] for s in catalog["series"])
    state["channelYield"] = {ch["id"]: yields.get(ch["id"], 0) for ch, _ in resolved}

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    # The full catalog changes once a day (full run); quick runs publish only what changed
    # since then, so phones and TVs download a few KB instead of the whole catalog.
    base = _read_json_gz(out / "catalog.json.gz") if args.quick else None
    if base and base.get("series"):
        delta = catalog_delta(base, catalog)
        log.info("delta against %s: %d changed, %d removed", delta["base"], len(delta["series"]), len(delta["removed"]))
    else:
        _write_json_gz(out / "catalog.json.gz", catalog)      # whole catalog: older app versions, APK snapshot
        write_split_catalog(out, catalog)                    # series list + episode files (current app)
        delta = catalog_delta(catalog, catalog)
    _write_json_gz(out / "catalog-delta.json.gz", delta)
    _write_cbor_gz(out / "catalog-delta.cbor.gz", delta)
    (out / "catalog.json").unlink(missing_ok=True)
    save_state(state_path, state)

    per_channel = collections.Counter(s["channelId"] for s in catalog["series"])
    lines = [
        f"# Catalog report — {catalog['generatedAt']}" + (" (quick run)" if args.quick else ""), "",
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
        f"* Episode lengths still unknown: {len(fetcher.missing_details())}",
        f"* Wikidata: {len((state.get('sources', {}).get('wikidata') or {}).get('items', []))} known series, "
        f"{from_wikidata} new official playlists queued",
        f"* Known titles still to look for on YouTube: {len(titles)}", "",
        "## Channels", "",
        "| Channel | Country | Series |", "|---|---|---|",
    ]
    for ch, c in resolved:
        lines.append(f"| {c.get('name') or ch['title']} ([{ch['id']}](https://www.youtube.com/channel/{ch['id']})) "
                     f"| {', '.join(c.get('countries', []))} | {per_channel.get(ch['id'], 0)} |")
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
    lines += ["", "## Notes", ""] + (report or ["- none"])
    (out / "REPORT.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    log.info("wrote %d series", len(catalog["series"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
