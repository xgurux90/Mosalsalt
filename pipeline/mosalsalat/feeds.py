"""YouTube's public RSS/Atom feeds: a channel's latest ~15 uploads, free.

The feeds are not part of the Data API, so reading them costs no quota. The
pipeline uses them to see which channels uploaded something new, and only
spends API quota re-reading those channels.
"""
from __future__ import annotations

import logging
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor

import requests

log = logging.getLogger(__name__)
FEED = "https://www.youtube.com/feeds/videos.xml"
NS = {"a": "http://www.w3.org/2005/Atom", "yt": "http://www.youtube.com/xml/schemas/2015"}


def parse_feed(xml_text: str) -> list[tuple[str, str]]:
    """(videoId, title) of each entry, newest first."""
    root = ET.fromstring(xml_text)
    out = []
    for e in root.findall("a:entry", NS):
        vid = e.findtext("yt:videoId", default="", namespaces=NS)
        title = e.findtext("a:title", default="", namespaces=NS)
        if vid:
            out.append((vid, title))
    return out


class Feeds:
    def __init__(self, session: requests.Session | None = None, workers: int = 8):
        self.http = session or requests.Session()
        self.http.headers.setdefault("User-Agent", "Mozilla/5.0 (catalog builder)")
        self.workers = workers
        self.ok = 0
        self.failed = 0

    def channel(self, channel_id: str) -> list[tuple[str, str]] | None:
        """Latest uploads of a channel, or None when the feed couldn't be read."""
        try:
            r = self.http.get(FEED, params={"channel_id": channel_id}, timeout=20)
            if r.status_code != 200:
                return None
            return parse_feed(r.text)
        except (requests.RequestException, ET.ParseError) as exc:
            log.debug("feed %s failed: %s", channel_id, exc)
            return None

    def channels(self, channel_ids: list[str]) -> dict[str, list[tuple[str, str]] | None]:
        """Feeds of many channels, fetched a few at a time."""
        out: dict[str, list[tuple[str, str]] | None] = {}
        with ThreadPoolExecutor(max_workers=self.workers) as pool:
            for cid, feed in zip(channel_ids, pool.map(self.channel, channel_ids)):
                out[cid] = feed
                if feed is None:
                    self.failed += 1
                else:
                    self.ok += 1
        return out
