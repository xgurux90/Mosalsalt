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

import yaml

from .arabic import has_arabic, normalize
from .classify import clean_description, country_hints, detect_ramadan, detect_status, merge_genres
from .discovery import Discovery
from .parsing import (
    KIND_CARTOON,
    KIND_SERIES,
    KIND_SHOW,
    cartoon_key,
    classify_kind,
    clean_cartoon_title,
    clean_show_title,
    is_cartoon,
    is_non_series,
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
                self.store_playlist(pl, channelId=cid, channelTitle=ch["title"])
        if mode in ("uploads", "both"):
            known = self.state["uploads"].get(cid, [])
            known_ids = {i[0] for i in known}
            items = self.yt.playlist_items(ch["uploads"], stop_at=known_ids or None)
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
        rec.update(extra)
        self.state["playlists"][pid] = rec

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
        found = set()
        for v in self.yt.videos(missing):
            found.add(v["id"])
            self.state["videos"][v["id"]] = [
                parse_duration(v["contentDetails"].get("duration")),
                1 if v.get("status", {}).get("embeddable", True) else 0,
                _epoch(v["snippet"].get("publishedAt")),
            ]
        for v in missing:
            if v not in found:
                self.state["videos"][v] = [0, 0, 0]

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
        found = set()
        for v in self.yt.videos(missing):
            found.add(v["id"])
            self.state["videos"][v["id"]] = [
                parse_duration(v["contentDetails"].get("duration")),
                1 if v.get("status", {}).get("embeddable", True) else 0,
                _epoch(v["snippet"].get("publishedAt")),
            ]
        for v in missing:
            if v not in found:  # deleted / private
                self.state["videos"][v] = [0, 0, 0]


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
            if i == 0:
                best[(key, season)] = top
                continue
            label = top.get("variant") or str(i + 1)
            variant = dict(top, key=f"{key}#{normalize(label)}", title=f"{top['title']} ({label})")
            best[(variant["key"], season)] = variant
    return best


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


def _series_id(key: str) -> str:
    return "s" + hashlib.sha1(key.encode()).hexdigest()[:10]


def assemble(state: dict, channel_cfg: dict[str, dict], tmdb: Tmdb | None, today: dt.date,
             report: list[str], blocked_channels: set[str] = frozenset(),
             blocked_playlists: set[str] = frozenset(), tmdb_deadline: float | None = None) -> dict:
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

    best = pick_sources(candidates, score)

    by_series: dict[str, list[dict]] = collections.defaultdict(list)
    for (key, _), c in best.items():
        by_series[key].append(c)

    series_out = []
    people: dict[str, str] = {}
    tmdb_cache = state["tmdb"]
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

        meta = None
        if tmdb and kind != KIND_SHOW:   # TMDB rarely knows Arabic TV programmes
            cached = tmdb_cache.get(key)
            if cached and cached.get("v") != TMDB_CACHE_VERSION:
                # recorded by older code (worse matching, no actor photos): look it up again
                cached = None
            ttl = TMDB_FOUND_TTL if cached and cached.get("data") else TMDB_MISSING_TTL
            if cached and (today - dt.date.fromisoformat(cached["at"])).days < ttl:
                meta = cached.get("data")
            elif tmdb_deadline is not None and time.monotonic() > tmdb_deadline:
                meta = cached.get("data") if cached else None   # look it up on the next run
            else:
                try:
                    meta = tmdb.find_series(first["title"], countries,
                                            first_upload.year if first_upload else None,
                                            any_language=kind == KIND_CARTOON)
                except Exception as exc:  # network hiccups must not kill the run
                    log.warning("TMDB lookup failed for %s: %s", first["title"], exc)
                    meta = cached.get("data") if cached else None
                tmdb_cache[key] = {"at": today.isoformat(), "data": meta, "v": TMDB_CACHE_VERSION}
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
        year = first_air.year if first_air else (first_upload.year if first_upload else None)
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
        cast = meta.get("cast") or next((s["starring"] for s in seasons if s["starring"]), [])
        thumb_vid = first["episodes"][0]["v"]
        series_out.append({
            "id": _series_id(key),
            "title": first["title"],
            "titleEn": meta.get("nameEn"),
            "overview": meta.get("overview") or next(
                (d for d in (clean_description(t) for s in seasons for t in s["texts"][1:]) if d), None),
            "poster": meta.get("poster"),
            "backdrop": meta.get("backdrop"),
            "thumb": f"https://i.ytimg.com/vi/{thumb_vid}/hqdefault.jpg",
            "year": year,
            "countries": countries,
            "genres": _genres_for(kind, meta, texts),
            "kind": kind,
            "ramadan": ramadan,
            "status": status,
            "rating": meta.get("rating"),
            "cast": cast,
            "directors": meta.get("directors", []),
            "channelId": first["channelId"],
            "tmdbId": meta.get("tmdbId"),
            "updatedAt": uploads[-1] if uploads else 0,
            "seasons": [{
                "n": s["season"],
                "playlistId": s["playlistId"],
                "episodes": [{"v": e["v"], "n": e["n"] if isinstance(e["n"], int) and e["n"] > 0 else i,
                              "d": e["d"] or 0, "p": e["p"] or 0, **({"x": 1} if not e["e"] else {})}
                             for i, e in enumerate(s["episodes"], 1)],
            } for s in seasons],
        })
        if tmdb and not meta:
            report.append(f"- no TMDB match: {first['title']}")

    series_out.sort(key=lambda s: -s["updatedAt"])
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
def fetch_all(fetcher: Fetcher, discovery: Discovery, entries: list[dict], playlists_cfg: list[dict],
              today: dt.date) -> tuple[dict[str, dict], list, bool, int]:
    """Spend today's quota on discovery and refreshing. Running out of quota at any
    point must never drop known channels from the catalog, so channels already
    resolved earlier are always included (that needs no API call)."""
    quota_hit = False
    queued = 0
    # 1. Finish judging playlists found earlier: their video lengths come first.
    try:
        fetcher.fetch_details_for(discovery.pending_video_ids())
    except QuotaExhausted as exc:
        quota_hit = True
        log.warning("quota reached while checking queued playlists: %s", exc)
    # 2. Look for more (paced: skipped while many playlists are still waiting).
    if discovery.enabled and not quota_hit:
        try:
            queued = discovery.search(today)
            fetcher.fetch_details_for(discovery.pending_video_ids())
        except QuotaExhausted as exc:
            quota_hit = True
            log.warning("quota reached during discovery: %s", exc)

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

    if not quota_hit:
        try:
            # least recently refreshed first, so an exhausted budget rotates fairly
            for ch, c in sorted(resolved, key=lambda p: fetcher.state["channelCheckedAt"].get(p[0]["id"], "")):
                if fetcher.state["channelCheckedAt"].get(ch["id"]) == today.isoformat():
                    continue
                log.info("refreshing %s (%s)", ch["title"], ch["id"])
                fetcher.refresh_channel(ch, c.get("mode", "playlists"))
            extra = {p["id"]: {"origin": "config", "countries": p.get("countries", []), "kind": p.get("kind", KIND_SERIES)}
                     for p in playlists_cfg if p.get("id")}
            extra.update({k: v for k, v in discovery.discovered_playlists().items() if k not in extra})
            fetcher.refresh_extra_playlists(extra)
            fetcher.fetch_video_details()
        except QuotaExhausted as exc:
            quota_hit = True
            log.warning("quota budget reached: %s", exc)
    return channel_cfg, resolved, quota_hit, queued


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--channels", default="channels.yaml")
    ap.add_argument("--state", default="out/state.json")
    ap.add_argument("--out", default="out")
    ap.add_argument("--budget", type=int, default=int(os.environ.get("YT_QUOTA_BUDGET", 9000)))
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
    state = json.loads(state_path.read_text(encoding="utf-8")) if state_path.exists() else {}
    started = time.monotonic()
    yt = YouTube(yt_key, budget=args.budget, deadline=started + args.minutes * 0.7 * 60)
    fetcher = Fetcher(yt, state)
    today = _today()

    entries = [c for c in cfg.get("channels") or [] if c.get("enabled", True)]
    blocked_channels = set(cfg.get("blocked_channels") or [])
    blocked_playlists = set(cfg.get("blocked_playlists") or [])
    discovery = Discovery(fetcher, cfg.get("discovery") or {}, blocked_channels, blocked_playlists)
    channel_cfg, resolved, quota_hit, queued = fetch_all(fetcher, discovery, entries,
                                                         cfg.get("playlists") or [], today)

    # Judge every waiting playlist whose video lengths are known (the rest wait).
    accepted = discovery.validate(
        lambda pid, pl: bool(season_candidates_from_playlist(pid, pl, state["videos"])))

    tmdb = Tmdb(tmdb_key) if tmdb_key else None
    report = list(fetcher.report)
    catalog = assemble(state, channel_cfg, tmdb, today, report, blocked_channels, blocked_playlists,
                       tmdb_deadline=started + args.minutes * 60)

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    (out / "catalog.json").write_text(json.dumps(catalog, ensure_ascii=False, separators=(",", ":")),
                                      encoding="utf-8")
    state_path.parent.mkdir(parents=True, exist_ok=True)
    state_path.write_text(json.dumps(state, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")

    per_channel = collections.Counter(s["channelId"] for s in catalog["series"])
    lines = [
        f"# Catalog report — {catalog['generatedAt']}", "",
        f"* Titles: **{len(catalog['series'])}** — " + ", ".join(
            f"{k}: {n}" for k, n in collections.Counter(x.get("kind", "series") for x in catalog["series"]).most_common()),
        f"* Episodes: **{sum(len(se['episodes']) for s in catalog['series'] for se in s['seasons'])}**",
        f"* YouTube quota used this run: {yt.used} / {args.budget}" + (" (stopped early to stay within the daily limits — continues next run)" if quota_hit else ""),
        f"* TMDB calls: {tmdb.calls if tmdb else 'disabled (no TMDB_API_KEY)'}", "",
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
