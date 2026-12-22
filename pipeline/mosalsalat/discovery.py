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

from .classify import channel_country
from .parsing import looks_like_clip
from .sources import match_key
from .youtube import RateLimited

log = logging.getLogger(__name__)

END = "END"
RESET_DAYS = 14
PROMOTE_AFTER = 3          # accepted series from one channel before its whole channel is scanned
MIN_ITEMS = 5
MAX_NEW_PER_RUN = 300      # new playlists downloaded per run; the rest wait in a queue
SEARCH_WHEN_PENDING_BELOW = 400   # don't search for more while plenty is still waiting to be checked
DETAILS_SHARE = 0.9        # share of a playlist's videos whose length must be known to judge it
GAP_RETRY_DAYS = 60        # a series' whole-series search is repeated after this long
HOME_COUNTRIES = {"MA", "TN", "DZ", "YE", "LY", "BH", "OM", "IQ", "KW", "QA"}   # channels there show their own series
#   (channels in the Emirates, Saudi Arabia, Egypt or abroad upload everybody's)
REGULAR_AFTER = 5          # accepted series (and at least REGULAR_SHARE of those judged): a regular channel
REGULAR_SHARE = 0.6
POOR_AFTER = 8             # judged playlists before a channel can count as a poor source
POOR_SHARE = 0.2           # accepted share below this: its playlists are skipped in general searches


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
        st.setdefault("queue", {})        # found but not downloaded yet: playlistId -> {countries, kind}
        st.setdefault("accepted", {})     # playlistId -> channelId
        st.setdefault("rejected", [])
        judged = st.setdefault("channelJudged", {})   # channelId -> [accepted, rejected]
        if not judged:
            for cid in st["accepted"].values():
                judged.setdefault(cid, [0, 0])[0] += 1
        self.st = st

    @property
    def enabled(self) -> bool:
        return bool(self.cfg.get("enabled", True)) and bool(_queries(self.cfg))

    def search(self, today: dt.date, titles: list[tuple[str, str]] | None = None,
               max_searches: int | None = None) -> int:
        """Run up to ``searches_per_run`` searches; returns how many playlists were queued.

        ``titles`` are known series we don't have yet ((title, country), most wanted
        first): a share of the searches looks for them by name, which finds far more
        per search than the general queries.
        """
        queries = _queries(self.cfg)
        if not queries:
            return 0
        tokens = self.st["tokens"]
        if (today - dt.date.fromisoformat(self.st["resetAt"])).days >= RESET_DAYS or \
                all(tokens.get(q["q"]) == END for q in queries):
            tokens.clear()
            self.st["resetAt"] = today.isoformat()

        known = set(self.f.state["playlists"]) | set(self.st["rejected"]) | set(self.st["pending"]) | \
            set(self.st["queue"]) | self.blocked_playlists
        found: dict[str, dict] = {}
        searches = int(self.cfg.get("searches_per_run", 20))
        if max_searches is not None:
            searches = min(searches, max_searches)
        if len(self.st["pending"]) + len(self.st["queue"]) >= SEARCH_WHEN_PENDING_BELOW:
            searches = 0   # check what we already found before looking for more
            log.info("discovery: %d playlists waiting, not searching this run",
                     len(self.st["pending"]) + len(self.st["queue"]))
        done = 0
        # Known titles first (each searched once), then the general queries.
        searched = self.st.setdefault("titlesSearched", [])
        searched_set = set(searched)
        title_budget = min(searches, int(self.cfg.get("title_searches_per_run", 20)))
        for title, country in titles or []:
            if done >= title_budget:
                break
            key = match_key(title)
            if not key or key in searched_set:
                continue
            try:
                data = self.yt.search_playlists(f"مسلسل {title}")
            except RateLimited:
                log.info("discovery: daily search limit reached")
                searches = done
                break
            done += 1
            searched.append(key)
            searched_set.add(key)
            for item in data.get("items", []):
                pid = item.get("id", {}).get("playlistId")
                sn = item.get("snippet", {})
                if not pid or pid in known or pid in found:
                    continue
                if sn.get("channelId") in self.blocked_channels or looks_like_clip(sn.get("title", "")):
                    continue
                if key not in match_key(sn.get("title", "")):
                    continue   # unrelated result
                found[pid] = {"countries": [country] if country else [], "kind": "series"}
        self.st["titlesSearched"] = searched[-30000:]

        i = self.st["next"]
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
                if self.is_poor(sn.get("channelId")):
                    continue   # this channel's playlists are rarely series
                found[pid] = {"countries": list(q.get("countries", [])), "kind": q.get("kind") or "series",
                              **({"lang": q["lang"]} if q.get("lang") else {})}
        self.st["next"] = i % len(queries)

        # Queue what was found; download at most MAX_NEW_PER_RUN this run.
        self.st["queue"].update(found)
        take = sorted(self.st["queue"])[:MAX_NEW_PER_RUN]
        found = {pid: self.st["queue"].pop(pid) for pid in take}
        queued = 0
        for pl in self.yt.playlists_by_id(sorted(found)):
            pid = pl["id"]
            if pl["contentDetails"]["itemCount"] < MIN_ITEMS:
                self.st["rejected"].append(pid)
                continue
            self.f.store_playlist(pl, origin="discovered", countries=found[pid]["countries"], kind=found[pid]["kind"],
                                  **({"lang": found[pid]["lang"]} if found[pid].get("lang") else {}))
            self.st["pending"].append(pid)
            queued += 1
        log.info("discovery: %d searches, %d new playlists queued", done, queued)
        return queued

    def search_gaps(self, wanted: list[dict], today: dt.date, max_searches: int) -> int:
        """Whole uploads of series that lack many episodes, their beginning or a season: one search
        for a playlist can bring all of them, where search_missing brings one episode at a time.
        [wanted]: {"key", "title", "season"}, most watched first. What is found is judged and used
        like any discovered playlist: it fills the gaps when it is the same production."""
        done_at = self.st.setdefault("gapsSearched", {})
        known = set(self.f.state["playlists"]) | set(self.st["rejected"]) | set(self.st["pending"]) | \
            set(self.st["queue"]) | self.blocked_playlists
        done = found = 0
        for w in wanted:
            if done >= max_searches:
                break
            slot = f"{w['key']}|{w['season']}"
            last = done_at.get(slot)
            if last and (today - dt.date.fromisoformat(last)).days < GAP_RETRY_DAYS:
                continue
            part = f" الجزء {w['season']}" if w["season"] > 1 else ""
            try:
                data = self.yt.search_playlists(f"مسلسل {w['title']}{part} كامل")
            except RateLimited:
                break
            done += 1
            done_at[slot] = today.isoformat()
            key = match_key(w["title"])
            for item in data.get("items", []):
                pid = item.get("id", {}).get("playlistId")
                sn = item.get("snippet", {})
                if not pid or pid in known or sn.get("channelId") in self.blocked_channels:
                    continue
                if looks_like_clip(sn.get("title", "")) or not key or key not in match_key(sn.get("title", "")):
                    continue
                known.add(pid)
                self.st["queue"][pid] = {"countries": w.get("countries") or [], "kind": "series"}
                found += 1
        log.info("gaps: %d searches for whole series, %d playlists found", done, found)
        return done

    def enqueue(self, playlists: dict[str, list[str]]) -> int:
        """Queue playlists found elsewhere (e.g. linked on Wikidata) for checking."""
        known = set(self.f.state["playlists"]) | set(self.st["rejected"]) | set(self.st["pending"]) | \
            set(self.st["queue"]) | self.blocked_playlists
        n = 0
        for pid, countries in playlists.items():
            if pid not in known:
                self.st["queue"][pid] = {"countries": countries, "kind": "series"}
                n += 1
        return n

    def pending_video_ids(self) -> list[str]:
        """Videos of waiting playlists whose length is still unknown (to look up first)."""
        videos = self.f.state["videos"]
        playlists = self.f.state["playlists"]
        out: list[str] = []
        for pid in self.st["pending"]:
            out.extend(i[0] for i in playlists.get(pid, {}).get("items", []) if i[0] not in videos)
        return out

    def validate(self, is_series) -> list[str]:
        """Judge waiting playlists whose video lengths are known: keep real series, drop
        the rest. Playlists still missing details stay waiting. Returns accepted ids."""
        accepted = []
        playlists = self.f.state["playlists"]
        videos = self.f.state["videos"]
        still: list[str] = []
        for pid in self.st["pending"]:
            pl = playlists.get(pid)
            if pl is None:
                continue
            items = pl.get("items", [])
            known = sum(1 for i in items if i[0] in videos)
            if items and known / len(items) < DETAILS_SHARE:
                still.append(pid)
                continue
            counts = self.st["channelJudged"].setdefault(pl["channelId"], [0, 0])
            if is_series(pid, pl):
                self.st["accepted"][pid] = pl["channelId"]
                accepted.append(pid)
                counts[0] += 1
            else:
                self.st["rejected"].append(pid)
                playlists.pop(pid, None)
                counts[1] += 1
        self.st["pending"] = still
        # keep the rejected list bounded
        self.st["rejected"] = self.st["rejected"][-20000:]
        return accepted

    def acceptance(self, cid: str | None) -> tuple[int, int]:
        acc, rej = self.st.get("channelJudged", {}).get(cid or "", [0, 0])
        return acc, rej

    def is_poor(self, cid: str | None) -> bool:
        acc, rej = self.acceptance(cid)
        return acc + rej >= POOR_AFTER and acc / (acc + rej) < POOR_SHARE

    def is_regular(self, cid: str | None) -> bool:
        acc, rej = self.acceptance(cid)
        return acc >= REGULAR_AFTER and acc / (acc + rej) >= REGULAR_SHARE

    def promoted_channels(self) -> dict[str, dict]:
        """Channels with several accepted series, as channel config entries. Channels most
        of whose playlists turned out to be series become regular channels (their series
        rank like those of configured channels); the others stay "auto"."""
        per_channel = collections.Counter(self.st["accepted"].values())
        playlists = self.f.state["playlists"]
        countries_on_youtube = {c["id"]: c.get("country") for c in self.f.state.get("channels", {}).values()}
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
            langs = collections.Counter(playlists.get(pid, {}).get("lang")
                                        for pid, ch in self.st["accepted"].items() if ch == cid)
            # The channel's own name ("تلفزيون قطر") says more than the searches that found it.
            named = channel_country(title)
            home = countries_on_youtube.get(cid)
            if not named and home in HOME_COUNTRIES:
                named = home
            out[cid] = {"id": cid, "name": title,
                        "countries": [named] if named else [c for c, _ in countries.most_common(2)],
                        "mode": "playlists", "auto": not self.is_regular(cid), "kind": kinds.most_common(1)[0][0],
                        "promoted": True, **({"poor": True} if self.is_poor(cid) else {}),
                        **({"lang": lang} if (lang := langs.most_common(1)[0][0]) else {})}
        return out

    def discovered_playlists(self) -> dict[str, dict]:
        playlists = self.f.state["playlists"]
        return {pid: {"origin": "discovered", "countries": playlists[pid].get("countries", []),
                      "kind": playlists[pid].get("kind", "series"),
                      **({"lang": playlists[pid]["lang"]} if playlists[pid].get("lang") else {})}
                for pid in self.st["accepted"] if pid in playlists}
