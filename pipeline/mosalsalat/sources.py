"""Lists of known Arabic series from outside YouTube.

* TMDB "discover": every series TMDB knows per country (Syria, Egypt, Jordan...),
  fetched page by page about once a week. Used to match our titles locally (far
  more matches, far fewer calls than one search per title) and to look on
  YouTube for well-known series we don't have yet.
* Wikidata (free, CC0): Syrian / Egyptian / Jordanian TV series with their Arabic
  names and, when someone linked it, the official YouTube playlist.
"""
from __future__ import annotations

from urllib.parse import quote
import time
import collections
import datetime as dt
import logging
import re

import requests

from .arabic import normalize

log = logging.getLogger(__name__)

INDEX_COUNTRIES = ["SY", "EG", "JO", "LB", "KW", "SA", "AE", "IQ", "PS", "MA", "QA", "BH", "OM", "TN", "DZ"]
REFRESH_DAYS = 7
MAX_PAGES = 120          # TMDB stops at 500; 120 pages x 20 = 2400 per country is plenty
WIKIDATA = "https://query.wikidata.org/sparql"
WIKIDATA_COUNTRIES = {"Q858": "SY", "Q79": "EG", "Q810": "JO", "Q822": "LB", "Q817": "KW", "Q851": "SA",
                      "Q878": "AE", "Q796": "IQ", "Q1028": "MA", "Q846": "QA", "Q398": "BH", "Q842": "OM"}

_PREFIX = re.compile(r"^(?:مسلسل|المسلسل)\s+")
_SEASON = re.compile(r"\s+(?:الجزء|الموسم)\s+\S+$")


def match_key(title: str) -> str:
    """Comparable form of a series title: normalized, without 'مسلسل' and season words."""
    t = normalize(title or "")
    t = _PREFIX.sub("", t)
    t = _SEASON.sub("", t)
    t = re.sub(r"\s+\d+$", "", t)
    return t.replace(" ", "")


def _stale(entry: dict | None, today: dt.date) -> bool:
    if not entry or not entry.get("at"):
        return True
    return (today - dt.date.fromisoformat(entry["at"])).days >= REFRESH_DAYS


# ---------------------------------------------------------------------------
# TMDB index
# ---------------------------------------------------------------------------
def refresh_tmdb_index(tmdb, state: dict, today: dt.date) -> None:
    """Keeps state['sources']['tmdb'] = {at, items: [[id, name, original, year, countries, popularity]]}."""
    src = state.setdefault("sources", {})
    if tmdb is None or not _stale(src.get("tmdb"), today):
        return
    items: dict[int, list] = {}
    for country in INDEX_COUNTRIES:
        page, pages = 1, 1
        while page <= min(pages, MAX_PAGES):
            data = tmdb._get("discover/tv", with_origin_country=country, language="ar",
                             sort_by="popularity.desc", include_null_first_air_dates="false", page=page)
            if not data:
                break
            pages = int(data.get("total_pages") or 1)
            for r in data.get("results", []):
                year = (r.get("first_air_date") or "")[:4]
                items[r["id"]] = [r["id"], r.get("name") or "", r.get("original_name") or "",
                                  int(year) if year.isdigit() else None,
                                  r.get("origin_country") or [country], round(r.get("popularity") or 0, 1)]
            page += 1
        log.info("TMDB index: %s -> %d series so far", country, len(items))
    if items:
        src["tmdb"] = {"at": today.isoformat(), "items": list(items.values())}


class TmdbIndex:
    """Local lookup of TMDB series by title."""

    def __init__(self, state: dict):
        self.by_key: dict[str, list[list]] = {}
        for it in (state.get("sources", {}).get("tmdb") or {}).get("items", []):
            for name in {it[1], it[2]}:
                k = match_key(name)
                if len(k) >= 2:
                    self.by_key.setdefault(k, []).append(it)

    def __len__(self) -> int:
        return len(self.by_key)

    def find(self, title: str, countries: list[str], year_hint: int | None) -> int | None:
        """TMDB id of the best match, or None. Exact (normalized) title match only."""
        cands = self.by_key.get(match_key(title))
        if not cands:
            return None

        def score(it: list) -> float:
            s = 0.0
            if countries and set(it[4]) & set(countries):
                s += 2
            if year_hint and it[3]:
                gap = abs(it[3] - year_hint)
                s += 2 if gap <= 1 else (1 if gap <= 4 else -1)
            return s + min(it[5], 50) / 100

        best = max(cands, key=score)
        # Several different series share a short title: only accept a clear winner.
        if len(cands) > 1 and countries and not set(best[4]) & set(countries):
            return None
        return best[0]

    def wanted_titles(self, have: set[str], countries: list[str], limit: int) -> list[tuple[str, str]]:
        """Popular series we don't have yet: (title, country), most popular first."""
        seen: set[str] = set()
        out: list[tuple[float, str, str]] = []
        for cands in self.by_key.values():
            for it in cands:
                k = match_key(it[1])
                if k in have or k in seen or not it[1]:
                    continue
                c = next((c for c in it[4] if c in countries), None)
                if not c:
                    continue
                seen.add(k)
                out.append((it[5], it[1], c))
        out.sort(reverse=True)
        return [(t, c) for _, t, c in out[:limit]]


# ---------------------------------------------------------------------------
# Wikidata
# ---------------------------------------------------------------------------
_SPARQL = """
SELECT ?s ?country ?ar ?pl ?year ?img ?arwiki WHERE {
  VALUES ?country { %s }
  ?s wdt:P31/wdt:P279* wd:Q5398426 ; wdt:P495 ?country .
  OPTIONAL { ?s rdfs:label ?ar FILTER(LANG(?ar) = "ar") }
  OPTIONAL { ?s wdt:P4300 ?pl }
  OPTIONAL { ?s wdt:P580 ?start }
  OPTIONAL { ?s wdt:P18 ?img }
  OPTIONAL { ?art schema:about ?s ; schema:isPartOf <https://ar.wikipedia.org/> ; schema:name ?arwiki }
  BIND(YEAR(?start) AS ?year)
}
"""


def refresh_wikidata(state: dict, today: dt.date, session: requests.Session | None = None) -> None:
    """Keeps state['sources']['wikidata'] = {at, items: [[title, country, year, [playlistIds],
    image, arabicWikipediaTitle]]}."""
    src = state.setdefault("sources", {})
    old = src.get("wikidata") or {}
    if not _stale(old, today) and all(len(it) >= 6 for it in old.get("items", [])[:1]):
        return
    http = session or requests.Session()
    query = _SPARQL % " ".join(f"wd:{q}" for q in WIKIDATA_COUNTRIES)
    try:
        r = http.get(WIKIDATA, params={"query": query, "format": "json"}, timeout=90,
                     headers={"User-Agent": "MosalsalatCatalog/1.0 (personal catalog builder)",
                              "Accept": "application/sparql-results+json"})
        r.raise_for_status()
        rows = r.json()["results"]["bindings"]
    except Exception as exc:   # optional source: never fail the run
        log.warning("Wikidata unavailable: %s", exc)
        return
    items: dict[str, list] = {}
    for b in rows:
        sid = b["s"]["value"]
        country = WIKIDATA_COUNTRIES.get(b["country"]["value"].rsplit("/", 1)[-1])
        it = items.setdefault(sid, [None, country, None, [], None, None])
        if "ar" in b and not it[0]:
            it[0] = b["ar"]["value"]
        if "year" in b and b["year"]["value"].isdigit():
            it[2] = int(b["year"]["value"])
        if "pl" in b and b["pl"]["value"] not in it[3]:
            it[3].append(b["pl"]["value"])
        if "img" in b and not it[4]:
            it[4] = commons_image(b["img"]["value"])
        if "arwiki" in b and not it[5]:
            it[5] = b["arwiki"]["value"]
    kept = [it for it in items.values() if it[0] or it[3]]
    log.info("Wikidata: %d series (%d with a YouTube playlist)", len(kept), sum(1 for it in kept if it[3]))
    src["wikidata"] = {"at": today.isoformat(), "items": kept}


def wikidata_playlists(state: dict) -> dict[str, list[str]]:
    """Official YouTube playlists linked on Wikidata: playlistId -> [country]."""
    out = {}
    for it in (state.get("sources", {}).get("wikidata") or {}).get("items", []):
        country, pls = it[1], it[3]
        for pid in pls:
            if pid.startswith("PL") or pid.startswith("OL"):
                out[pid] = [country] if country else []
    return out


def wikidata_titles(state: dict, have: set[str], limit: int) -> list[tuple[str, str]]:
    """Known series (Arabic name) we don't have yet: (title, country), newest first."""
    rows = [(it[2] or 0, it[0], it[1]) for it in (state.get("sources", {}).get("wikidata") or {}).get("items", [])
            if it[0] and match_key(it[0]) not in have]
    rows.sort(reverse=True)
    seen: set[str] = set()
    out = []
    for _, title, country in rows:
        k = match_key(title)
        if k in seen:
            continue
        seen.add(k)
        out.append((title, country or ""))
        if len(out) >= limit:
            break
    return out


def commons_image(value: str, width: int = 500) -> str:
    """A Wikimedia Commons file (as Wikidata gives it) as a resized https image URL."""
    name = value.rsplit("/", 1)[-1]
    return f"https://commons.wikimedia.org/wiki/Special:FilePath/{name}?width={width}"


def wikidata_details(state: dict) -> dict[str, dict]:
    """match_key(title) -> {"year", "image", "arwiki"} from Wikidata, for series that
    TMDB doesn't know. Titles shared by several Wikidata items are left out (ambiguous)."""
    out: dict[str, dict] = {}
    seen: collections.Counter = collections.Counter()
    for it in (state.get("sources", {}).get("wikidata") or {}).get("items", []):
        if not it[0]:
            continue
        k = match_key(it[0])
        seen[k] += 1
        out[k] = {"year": it[2], "image": it[4] if len(it) > 4 else None, "arwiki": it[5] if len(it) > 5 else None}
    return {k: v for k, v in out.items() if seen[k] == 1}


ARWIKI_SUMMARY = "https://ar.wikipedia.org/api/rest_v1/page/summary/"
ARWIKI_TTL_DAYS = 120


def refresh_arwiki_summaries(state: dict, titles: list[str], today: dt.date, limit: int = 300,
                             session: requests.Session | None = None, deadline: float | None = None) -> int:
    """Fetches the opening paragraph of Arabic Wikipedia articles (free, no key) into
    state['sources']['arwiki'][title] = {at, text}. Returns how many were fetched."""
    cache = state.setdefault("sources", {}).setdefault("arwiki", {})
    http = session or requests.Session()
    fetched = 0
    for title in titles:
        if fetched >= limit or (deadline is not None and time.monotonic() > deadline):
            break
        entry = cache.get(title)
        if entry and (today - dt.date.fromisoformat(entry["at"])).days < ARWIKI_TTL_DAYS:
            continue
        try:
            r = http.get(ARWIKI_SUMMARY + quote(title.replace(" ", "_"), safe=""), timeout=20,
                         headers={"User-Agent": "MosalsalatCatalog/1.0 (personal catalog builder)"})
            text = r.json().get("extract", "") if r.status_code == 200 else ""
        except Exception as exc:   # optional source: never fail the run
            log.warning("Arabic Wikipedia unavailable: %s", exc)
            break
        cache[title] = {"at": today.isoformat(), "text": (text or "").strip()[:1200],
                        **({"image": image} if (image := _summary_image(r)) else {})}
        fetched += 1
    return fetched


def _summary_image(r) -> str | None:
    try:
        data = r.json() if r.status_code == 200 else {}
    except ValueError:
        return None
    img = (data.get("thumbnail") or data.get("originalimage") or {}).get("source")
    return img if img and img.startswith("https://") else None


ARWIKI_API = "https://ar.wikipedia.org/w/api.php"
ARWIKI_SEARCH_TTL_DAYS = 60
_DISAMBIG = re.compile(r"\s*\((?:[^)]*)\)\s*$")
_SERIES_WORDS = re.compile(r"مسلسل|دراما|تلفزيوني|حلق")


def search_arwiki(state: dict, wanted: list[dict], today: dt.date, limit: int = 200,
                  session: requests.Session | None = None, deadline: float | None = None) -> int:
    """Finds the Arabic Wikipedia article of series Wikidata doesn't link, by searching
    the name: state['sources']['arwikiSearch'][key] = {at, page}. An article counts when
    its title (without "(مسلسل)" and the like) is the series' name and it is about a TV
    series. Returns how many searches ran."""
    cache = state.setdefault("sources", {}).setdefault("arwikiSearch", {})
    http = session or requests.Session()
    done = 0
    for w in wanted:
        if done >= limit or (deadline is not None and time.monotonic() > deadline):
            break
        entry = cache.get(w["key"])
        if entry and (today - dt.date.fromisoformat(entry["at"])).days < ARWIKI_SEARCH_TTL_DAYS:
            continue
        try:
            r = http.get(ARWIKI_API, timeout=20, params={
                "action": "query", "list": "search", "srsearch": f"{w['title']} مسلسل", "srlimit": 5,
                "srnamespace": 0, "format": "json"},
                headers={"User-Agent": "MosalsalatCatalog/1.0 (personal catalog builder)"})
            hits = r.json().get("query", {}).get("search", []) if r.status_code == 200 else []
        except Exception as exc:   # optional source: never fail the run
            log.warning("Arabic Wikipedia search unavailable: %s", exc)
            break
        cache[w["key"]] = {"at": today.isoformat(), "page": pick_article(w["title"], hits, w.get("year"))}
        done += 1
    return done


def pick_article(title: str, hits: list[dict], year: int | None = None) -> str | None:
    want = match_key(title)
    for h in hits:
        name = h.get("title") or ""
        if match_key(_DISAMBIG.sub("", name)) != want:
            continue
        snippet = re.sub(r"<[^>]+>", "", h.get("snippet") or "")
        if not (_SERIES_WORDS.search(name) or _SERIES_WORDS.search(snippet)):
            continue   # a book, a place or a person with the same name
        if year and re.search(r"\b(19|20)\d{2}\b", name) and str(year) not in name:
            continue   # "(مسلسل 1995)" when ours is another year
        return name
    return None
