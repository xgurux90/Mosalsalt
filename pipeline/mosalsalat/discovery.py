"""Automatic discovery of series on YouTube.

Every run spends a limited number of YouTube searches (100 quota units each) on
the configured queries, walking through their result pages over successive
days. Each playlist found is downloaded and kept only if it really looks like a
series (see ``season_candidates_from_playlist``). Channels that yield several
real series are promoted so all their playlists get scanned too.
"""
from __future__ import annotations

import collections
import datetime as dt
import logging

from .parsing import looks_like_clip
from .youtube import RateLimited

log = logging.getLogger(__name__)

END = "END"
RESET_DAYS = 14
PROMOTE_AFTER = 3          # accepted series from one channel before its whole channel is scanned
MIN_ITEMS = 5


def _queries(cfg: dict) -> list[dict]:
    out = []
    for q in cfg.get("queries", []):
        out.append({"q": q, "countries": []} if isinstance(q, str) else q)
    return out


class Discovery:
    def __init__(self, fetcher, cfg: dict, blocked_channels: set[str], blocked_playlists: set[str]):
        self.f = fetcher
        self.yt = fetcher.yt
        self.cfg = cfg or {}
        self.blocked_channels = blocked_channels
        self.blocked_playlists = blocked_playlists
        st = fetcher.state.setdefault("discovery", {})
        st.setdefault("next", 0)
        st.setdefault("tokens", {})
        st.setdefault("resetAt", dt.date.today().isoformat())
        st.setdefault("pending", [])
        st.setdefault("accepted", {})     # playlistId -> channelId
        st.setdefault("rejected", [])
        self.st = st

    @property
    def enabled(self) -> bool:
        return bool(self.cfg.get("enabled", True)) and bool(_queries(self.cfg))

    def search(self, today: dt.date) -> int:
        """Run up to ``searches_per_run`` searches; returns how many playlists were queued."""
        queries = _queries(self.cfg)
        if not queries:
            return 0
        tokens = self.st["tokens"]
        if (today - dt.date.fromisoformat(self.st["resetAt"])).days >= RESET_DAYS or \
                all(tokens.get(q["q"]) == END for q in queries):
            tokens.clear()
            self.st["resetAt"] = today.isoformat()

        known = set(self.f.state["playlists"]) | set(self.st["rejected"]) | set(self.st["pending"]) | \
            self.blocked_playlists
        found: dict[str, dict] = {}
        searches = int(self.cfg.get("searches_per_run", 20))
        i = self.st["next"]
        done = 0
        tries = 0
        while done < searches and tries < len(queries) * 2:
            q = queries[i % len(queries)]
            i += 1
            tries += 1
            token = tokens.get(q["q"])
            if token == END:
                continue
            try:
                data = self.yt.search_playlists(q["q"], token)
            except RateLimited:
                log.info("discovery: daily search limit reached")
                i -= 1  # retry this query next run
                break
            done += 1
            tokens[q["q"]] = data.get("nextPageToken") or END
            for item in data.get("items", []):
                pid = item.get("id", {}).get("playlistId")
                sn = item.get("snippet", {})
                if not pid or pid in known or pid in found:
                    continue
                if sn.get("channelId") in self.blocked_channels or looks_like_clip(sn.get("title", "")):
                    continue
                found[pid] = {"countries": list(q.get("countries", [])), "kind": q.get("kind") or "series"}
        self.st["next"] = i % len(queries)

        # Download the candidates (playlists.list is 1 unit per 50).
        queued = 0
        for pl in self.yt.playlists_by_id(sorted(found)):
            pid = pl["id"]
            if pl["contentDetails"]["itemCount"] < MIN_ITEMS:
                self.st["rejected"].append(pid)
                continue
            self.f.store_playlist(pl, origin="discovered", countries=found[pid]["countries"], kind=found[pid]["kind"])
            self.st["pending"].append(pid)
            queued += 1
        log.info("discovery: %d searches, %d new playlists queued", done, queued)
        return queued

    def validate(self, is_series) -> list[str]:
        """Keep pending playlists that look like series; drop the rest. Returns accepted ids."""
        accepted = []
        playlists = self.f.state["playlists"]
        for pid in self.st["pending"]:
            pl = playlists.get(pid)
            if pl is None:
                continue
            if is_series(pid, pl):
                self.st["accepted"][pid] = pl["channelId"]
                accepted.append(pid)
            else:
                self.st["rejected"].append(pid)
                playlists.pop(pid, None)
        self.st["pending"] = []
        # keep the rejected list bounded
        self.st["rejected"] = self.st["rejected"][-20000:]
        return accepted

    def promoted_channels(self) -> dict[str, dict]:
        """Channels with several accepted series, as channel config entries."""
        per_channel = collections.Counter(self.st["accepted"].values())
        playlists = self.f.state["playlists"]
        out = {}
        for cid, n in per_channel.items():
            if n < PROMOTE_AFTER or not cid or cid in self.blocked_channels:
                continue
            countries = collections.Counter(
                c for pid, ch in self.st["accepted"].items() if ch == cid
                for c in playlists.get(pid, {}).get("countries", []))
            title = next((p.get("channelTitle") for p in playlists.values() if p["channelId"] == cid), cid)
            kinds = collections.Counter(playlists.get(pid, {}).get("kind", "series")
                                        for pid, ch in self.st["accepted"].items() if ch == cid)
            out[cid] = {"id": cid, "name": title, "countries": [c for c, _ in countries.most_common(2)],
                        "mode": "playlists", "auto": True, "kind": kinds.most_common(1)[0][0]}
        return out

    def discovered_playlists(self) -> dict[str, dict]:
        playlists = self.f.state["playlists"]
        return {pid: {"origin": "discovered", "countries": playlists[pid].get("countries", []),
                      "kind": playlists[pid].get("kind", "series")}
                for pid in self.st["accepted"] if pid in playlists}
