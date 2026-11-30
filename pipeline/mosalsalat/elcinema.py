"""elCinema.com: the largest Arabic film and TV database.

Used for series that TMDB doesn't know (most older Syrian, Egyptian and Jordanian
series): poster, year, English title, rating, story, director and cast. Pages are read
politely (about one request a second, an honest User-Agent, robots.txt allows it) and
the results are kept for weeks, so each series is looked up rarely.
"""
from __future__ import annotations

import datetime as dt
import html
import logging
import re
import time

import requests

from .arabic import normalize

log = logging.getLogger(__name__)

BASE = "https://elcinema.com"
USER_AGENT = "MosalsalatCatalog/1.0 (personal catalog builder)"
FOUND_TTL_DAYS = 90
MISSING_TTL_DAYS = 30
REQUEST_GAP_S = 1.0

_COUNTRY_CODES = {"sy": "SY", "eg": "EG", "jo": "JO", "lb": "LB", "kw": "KW", "sa": "SA", "ae": "AE",
                  "iq": "IQ", "ps": "PS", "ma": "MA", "tn": "TN", "dz": "DZ", "qa": "QA", "bh": "BH", "om": "OM"}


def _text(s: str) -> str:
    return html.unescape(re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", s))).strip()


def base_title(name: str) -> str:
    """"ضيعة ضايعة ج2" / "الهيبة (العودة)" / "باب الحارة الجزء 3" -> the series name."""
    name = re.sub(r"^\s*(?:مسلسل|برنامج)\s+", "", name)
    name = re.sub(r"\([^)]*\)", " ", name)
    name = re.sub(r"\s+(?:ج|الجزء|جزء)\s*\d+\s*$", " ", name)
    name = re.sub(r"\s+\d{1,2}\s*$", " ", name)
    return re.sub(r"\s+", " ", name).strip()


def part_number(name: str) -> int | None:
    m = re.search(r"(?:ج|الجزء|جزء)\s*(\d+)\s*$", name) or re.search(r"\s(\d{1,2})\s*$", name)
    return int(m.group(1)) if m else None


def parse_search(page: str) -> list[tuple[int, str]]:
    """(work id, name) of the works on a search page, in order."""
    out: list[tuple[int, str]] = []
    seen: set[int] = set()
    for wid, name in re.findall(r'href="/work/(\d+)/">([^<]+)</a>', page):
        wid = int(wid)
        name = html.unescape(name).strip()
        if name and wid not in seen:
            seen.add(wid)
            out.append((wid, name))
    return out


def parse_work(page: str) -> dict:
    """The details of a work page."""
    out: dict = {}
    if m := re.search(r'<span class="left notranslate"[^>]*>([^<]+)</span>', page):
        out["title"] = html.unescape(m.group(1)).strip()
    if m := re.search(r'<span class="left">\s*\((\d{4})\)\s*</span>', page):
        out["year"] = int(m.group(1))
    if m := re.search(r'<span class=\s*"right" dir="ltr">([^<]+)</span>', page):
        out["nameEn"] = re.sub(r"\s+\d{1,2}$", "", html.unescape(m.group(1)).strip())   # "Deiaa Dayea 1"
    if m := re.search(r'/index/work/category/(\d+)">([^<]+)<', page):
        out["category"] = html.unescape(m.group(2)).strip()
    out["countries"] = [c for c in (_COUNTRY_CODES.get(x) for x in re.findall(r'/index/work/country/([a-z]{2})"', page)) if c]
    out["countries"] = list(dict.fromkeys(out["countries"]))
    if m := re.search(r'<div class="stars-[a-z]+-\d+"><i[^>]*></i><div>([\d.]+)</div>', page):
        try:
            out["rating"] = float(m.group(1))
        except ValueError:
            pass
    if m := re.search(r'<div class="intro-box">.*?<img src="([^"]+_315x420_[^"]+)"', page, re.S):
        out["poster"] = m.group(1)
    # The short story: the first paragraph of the intro box (its hidden rest included).
    if m := re.search(r'<hr/>.*?<p>(.*?)</p>', page, re.S):
        story = _text(re.sub(r"<a [^>]*id='read-more'[^>]*>.*?</a>", "", m.group(1)))
        if len(story) > 30:
            out["overview"] = story[:1200]

    def people(label: str, role: str | None = None) -> list[str]:
        block = re.search(r"<li>\s*%s:?\s*</li>(.*?)</ul>" % label, page, re.S)
        if not block:
            return []
        names = []
        for li in re.findall(r"<li>(.*?)</li>", block.group(1), re.S):
            a = re.search(r'<a href="/person/\d+/">([^<]+)</a>', li)
            if not a:
                continue
            if role and role not in li:
                continue
            names.append(html.unescape(a.group(1)).strip())
        return names

    out["directors"] = people("ﺇﺧﺮاﺝ", "(مخرج)")
    out["cast"] = people("طاقم العمل")
    if m := re.search(r"\((\d+) حلقة\)", page):
        out["episodes"] = int(m.group(1))
    return out


def is_tv(work: dict) -> bool:
    cat = work.get("category", "")
    return "مسلسل" in cat or "برنامج" in cat


class ElCinema:
    def __init__(self, session: requests.Session | None = None, gap: float = REQUEST_GAP_S):
        self.http = session or requests.Session()
        self.gap = gap
        self.calls = 0
        self._last = 0.0

    def _get(self, path: str, **params) -> str | None:
        wait = self._last + self.gap - time.monotonic()
        if wait > 0:
            time.sleep(wait)
        self._last = time.monotonic()
        self.calls += 1
        r = self.http.get(BASE + path, params=params or None, timeout=25, headers={"User-Agent": USER_AGENT})
        if r.status_code == 404:
            return None
        r.raise_for_status()
        return r.text

    def find(self, title: str, countries: list[str], year: int | None) -> dict | None:
        """The elCinema series for [title], or None if there's no clear match.

        A result counts when its name (without part numbers like "ج2") is the same
        title, it is a TV series or programme, and country / year don't contradict ours.
        The first part is preferred, since it carries the series' poster and story."""
        page = self._get("/search/work/", q=title)
        if not page:
            return None
        key = normalize(base_title(title)).replace(" ", "")
        hits = [(wid, name) for wid, name in parse_search(page)
                if normalize(base_title(name)).replace(" ", "") == key]
        hits.sort(key=lambda h: (part_number(h[1]) or 1, h[0]))
        for wid, _ in hits[:3]:
            work_page = self._get(f"/work/{wid}/")
            if not work_page:
                continue
            work = parse_work(work_page)
            if not is_tv(work):
                continue
            if countries and work.get("countries") and not set(countries) & set(work["countries"]):
                continue
            if year and work.get("year") and abs(work["year"] - year) > 4:
                continue
            work["id"] = wid
            return work
        return None


def refresh_elcinema(state: dict, wanted: list[dict], today: dt.date, limit: int = 250,
                     deadline: float | None = None, client: ElCinema | None = None) -> int:
    """Looks up series in [wanted] ({key, title, countries, year}) that aren't cached
    (or whose entry is old) into state['sources']['elcinema'][key] = {at, data}."""
    cache = state.setdefault("sources", {}).setdefault("elcinema", {})
    el = client or ElCinema()
    done = 0
    for w in wanted:
        if done >= limit or (deadline is not None and time.monotonic() > deadline):
            break
        entry = cache.get(w["key"])
        if entry:
            ttl = FOUND_TTL_DAYS if entry.get("data") else MISSING_TTL_DAYS
            if (today - dt.date.fromisoformat(entry["at"])).days < ttl:
                continue
        try:
            data = el.find(w["title"], w.get("countries") or [], w.get("year"))
        except Exception as exc:   # optional source: never fail the run
            log.warning("elCinema unavailable: %s", exc)
            break
        cache[w["key"]] = {"at": today.isoformat(), "data": data}
        done += 1
    return done
