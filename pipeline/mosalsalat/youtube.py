"""Minimal YouTube Data API v3 client with quota accounting."""
from __future__ import annotations

import logging
import re
import time
from typing import Iterator

import requests

log = logging.getLogger(__name__)
API = "https://www.googleapis.com/youtube/v3/"


class QuotaExhausted(RuntimeError):
    pass


class RateLimited(QuotaExhausted):
    """A per-feature daily limit (e.g. search queries); other calls may still work."""


class Unavailable(QuotaExhausted):
    """YouTube kept timing out: stop fetching for this run (everything so far is kept)."""


class YouTube:
    def __init__(self, api_key: str, budget: int = 9000, session: requests.Session | None = None,
                 deadline: float | None = None):
        self.key = api_key
        self.budget = budget
        self.deadline = deadline  # time.monotonic() value after which no more requests are made
        self.used = 0
        self.http = session or requests.Session()

    # list calls cost 1 unit, search costs 100.
    def _get(self, endpoint: str, cost: int = 1, **params) -> dict:
        if self.used + cost > self.budget:
            raise QuotaExhausted(f"quota budget {self.budget} reached")
        if self.deadline is not None and time.monotonic() > self.deadline:
            raise QuotaExhausted("time limit for this run reached")
        params["key"] = self.key
        for attempt in range(4):
            self.used += cost
            try:
                r = self.http.get(API + endpoint, params=params, timeout=30)
            except requests.RequestException as exc:
                # A timeout or dropped connection must not crash the whole run.
                log.warning("YouTube %s network error (try %d): %s", endpoint, attempt + 1, exc)
                if attempt == 3:
                    raise Unavailable(f"network error: {exc}") from exc
                time.sleep(3 * (attempt + 1))
                continue
            if r.status_code == 200:
                return r.json()
            if r.status_code == 403 and "quota" in r.text.lower():
                raise QuotaExhausted(r.text[:300])
            if r.status_code == 429:
                raise RateLimited(r.text[:300])
            if r.status_code == 404:
                return {"items": []}
            if r.status_code >= 500:
                if attempt == 3:
                    raise Unavailable(f"YouTube error {r.status_code}")
                time.sleep(2 ** attempt)
                continue
            log.warning("YouTube %s %s -> %s %s", endpoint, params.get("id") or params.get("playlistId"),
                        r.status_code, r.text[:200])
            return {"items": []}
        return {"items": []}

    # -- channels -----------------------------------------------------------
    def channel_by(self, *, id: str | None = None, handle: str | None = None,
                   username: str | None = None) -> dict | None:
        params = {"part": "snippet,contentDetails,statistics"}
        if id:
            params["id"] = id
        elif handle:
            params["forHandle"] = handle if handle.startswith("@") else "@" + handle
        elif username:
            params["forUsername"] = username
        else:
            return None
        items = self._get("channels", **params).get("items", [])
        return items[0] if items else None

    def channels(self, ids: list[str]) -> Iterator[dict]:
        """Channel details (snippet: title, country, pictures), 1 unit per 50 channels."""
        for i in range(0, len(ids), 50):
            yield from self._get("channels", part="snippet", id=",".join(ids[i:i + 50]), maxResults=50).get("items", [])

    def channel_playlists(self, channel_id: str) -> Iterator[dict]:
        token = None
        while True:
            params = {"part": "snippet,contentDetails", "channelId": channel_id, "maxResults": 50}
            if token:
                params["pageToken"] = token
            data = self._get("playlists", **params)
            yield from data.get("items", [])
            token = data.get("nextPageToken")
            if not token:
                return

    def playlist_items(self, playlist_id: str, stop_at: set[str] | None = None,
                       max_pages: int = 200) -> list[dict]:
        """All items of a playlist. Stops early once a page contains a known video id
        (used for the newest-first uploads playlist)."""
        out: list[dict] = []
        token = None
        for _ in range(max_pages):
            params = {"part": "snippet,contentDetails,status", "playlistId": playlist_id, "maxResults": 50}
            if token:
                params["pageToken"] = token
            data = self._get("playlistItems", **params)
            items = data.get("items", [])
            out.extend(items)
            if stop_at and any(i["contentDetails"]["videoId"] in stop_at for i in items):
                break
            token = data.get("nextPageToken")
            if not token:
                break
        return out

    def playlists_by_id(self, ids: list[str]) -> Iterator[dict]:
        for i in range(0, len(ids), 50):
            data = self._get("playlists", part="snippet,contentDetails", id=",".join(ids[i:i + 50]), maxResults=50)
            yield from data.get("items", [])

    def search_playlists(self, query: str, page_token: str | None = None) -> dict:
        """One page (up to 50) of playlists matching ``query``. Costs 100 units."""
        params = {"part": "snippet", "q": query, "type": "playlist", "maxResults": 50,
                  "relevanceLanguage": "ar"}
        if page_token:
            params["pageToken"] = page_token
        return self._get("search", cost=100, **params)

    def search_videos(self, query: str, channel_id: str | None = None) -> dict:
        """One page (up to 50) of videos matching ``query``. Costs 100 units."""
        params = {"part": "snippet", "q": query, "type": "video", "maxResults": 50, "relevanceLanguage": "ar"}
        if channel_id:
            params["channelId"] = channel_id
        return self._get("search", cost=100, **params)

    def videos(self, ids: list[str]) -> Iterator[dict]:
        for i in range(0, len(ids), 50):
            chunk = ids[i:i + 50]
            # statistics (view counts) cost nothing extra: same 1 unit per 50 videos
            data = self._get("videos", part="contentDetails,status,snippet,statistics", id=",".join(chunk),
                             maxResults=50)
            yield from data.get("items", [])


_DURATION = re.compile(r"P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?")


def parse_duration(iso: str | None) -> int:
    if not iso:
        return 0
    m = _DURATION.fullmatch(iso)
    if not m:
        return 0
    d, h, mi, s = (int(x or 0) for x in m.groups())
    return d * 86400 + h * 3600 + mi * 60 + s


def best_thumb(thumbnails: dict | None) -> str | None:
    if not thumbnails:
        return None
    for k in ("maxres", "standard", "high", "medium", "default"):
        if k in thumbnails:
            return thumbnails[k]["url"]
    return None
