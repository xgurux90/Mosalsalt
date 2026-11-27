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


class YouTube:
    def __init__(self, api_key: str, budget: int = 9000, session: requests.Session | None = None):
        self.key = api_key
        self.budget = budget
        self.used = 0
        self.http = session or requests.Session()

    # Every list call we use costs 1 unit.
    def _get(self, endpoint: str, **params) -> dict:
        if self.used + 1 > self.budget:
            raise QuotaExhausted(f"quota budget {self.budget} reached")
        params["key"] = self.key
        for attempt in range(4):
            self.used += 1
            r = self.http.get(API + endpoint, params=params, timeout=30)
            if r.status_code == 200:
                return r.json()
            if r.status_code == 403 and "quota" in r.text.lower():
                raise QuotaExhausted(r.text[:300])
            if r.status_code == 404:
                return {"items": []}
            if r.status_code >= 500:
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

    def videos(self, ids: list[str]) -> Iterator[dict]:
        for i in range(0, len(ids), 50):
            chunk = ids[i:i + 50]
            data = self._get("videos", part="contentDetails,status,snippet", id=",".join(chunk),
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
