"""elCinema.com: the largest Arabic film and TV database.

Used for series that TMDB doesn't know (most older Syrian, Egyptian and Jordanian
series): poster, year, English title, rating, story, director and cast. Pages are read
politely (about one request a second, an honest User-Agent, robots.txt allows it) and
the results are kept for weeks, so each series is looked up rarely.
"""
from __future__ import annotations

import datetime as dt
import difflib
import html
import logging
import re
import time

import requests

from .arabic import has_arabic, normalize

log = logging.getLogger(__name__)

BASE = "https://elcinema.com"
USER_AGENT = "MosalsalatCatalog/1.0 (personal catalog builder)"
FOUND_TTL_DAYS = 90
MISSING_TTL_DAYS = 30
REQUEST_GAP_S = 1.0
FOREIGN_VERSION = 1       # dubbed series looked up among foreign works too
NEAR_VERSION = 1          # other spellings and countries, when the number of episodes agrees
NEAR_RATIO = 0.88
NEAR_MIN_EPISODES = 10    # fewer episodes than this prove nothing
DATA_VERSION = 3          # bump to look series up again after parsing changes
SUMMARY_CHARS = 240
BIO_CHARS = 1200
PEOPLE_VERSION = 2        # bump to read person pages again after parsing changes

_COUNTRY_CODES = {"sy": "SY", "eg": "EG", "jo": "JO", "lb": "LB", "kw": "KW", "sa": "SA", "ae": "AE",
                  "iq": "IQ", "ps": "PS", "ma": "MA", "tn": "TN", "dz": "DZ", "qa": "QA", "bh": "BH", "om": "OM",
                  "ly": "LY", "sd": "SD", "ye": "YE",
                  # where dubbed series come from
                  "tr": "TR", "in": "IN", "kr": "KR", "ir": "IR", "pk": "PK", "mx": "MX", "br": "BR",
                  "us": "US", "gb": "GB", "jp": "JP", "cn": "CN", "es": "ES", "co": "CO", "ar": "AR"}
_ARAB = {"SY", "EG", "JO", "LB", "KW", "SA", "AE", "IQ", "PS", "MA", "TN", "DZ", "QA", "BH", "OM", "LY", "SD", "YE"}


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
    # An Arabic work: <span class="left notranslate">الاسم</span> <span class="left">(2007)</span>
    # <span class="right" dir="ltr">English</span>. A foreign one: the English name (and the
    # original one) on the right, then the year, then the Arabic name: <span class="left" dir="rtl">.
    if m := re.search(r'<span class="left notranslate"[^>]*>([^<]+)</span>', page) \
            or re.search(r'<span class="left" dir="rtl">([^<]+)</span>', page):
        out["title"] = html.unescape(m.group(1)).strip()
    if m := re.search(r'<span class="(?:left|right)">\s*\((\d{4})\)\s*</span>', page):
        out["year"] = int(m.group(1))
    if m := re.search(r'<span class=\s*"right" dir="ltr">([^<]+)<', page):
        out["nameEn"] = re.sub(r"\s+(?:S?\d{1,2})$", "", html.unescape(m.group(1)).strip())   # "Deiaa Dayea 1"
    if m := re.search(r'/index/work/category/(\d+)">([^<]+)<', page):
        out["category"] = html.unescape(m.group(2)).strip()
    out["genres"] = list(dict.fromkeys(html.unescape(g).strip() for g in re.findall(r'/index/work/genre/\d+/?">([^<]+)<', page)))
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

    person_ids: dict[str, int] = {}

    def people(label: str, role: str | None = None) -> list[str]:
        block = re.search(r"<li>\s*%s:?\s*</li>(.*?)</ul>" % label, page, re.S)
        if not block:
            return []
        names = []
        for li in re.findall(r"<li>(.*?)</li>", block.group(1), re.S):
            a = re.search(r'<a href="/person/(\d+)/">([^<]+)</a>', li)
            if not a:
                continue
            if role and role not in li:
                continue
            name = html.unescape(a.group(2)).strip()
            names.append(name)
            person_ids[name] = int(a.group(1))
        return names

    out["directors"] = people("ﺇﺧﺮاﺝ", "(مخرج)")
    out["cast"] = people("طاقم العمل")
    out["personIds"] = person_ids
    # Other parts (seasons) of the series: part number -> work id.
    block = re.search(r"<li>\s*أجزاء أخرى:?\s*</li>(.*?)</ul>", page, re.S)
    parts: dict[str, int] = {}
    for wid, name in re.findall(r'<a href="/work/(\d+)/">([^<]+)</a>', block.group(1) if block else ""):
        n = part_number(html.unescape(name).strip())
        if n:
            parts[str(n)] = int(wid)
    out["parts"] = parts
    if m := re.search(r"\((\d+) حلقة\)", page):
        out["episodes"] = int(m.group(1))
    return out


def parse_episodes(page: str) -> dict[str, list[str]]:
    """Episode number -> [title, summary] from a work's episodes page."""
    out: dict[str, list[str]] = {}
    for m in re.finditer(r'<li>\s*حلقة #(\d+)\s*</li>\s*</ul>(.*?)<a class="button', page, re.S):
        n, body = m.group(1), m.group(2)
        title = re.search(r"<h6[^>]*>(.*?)</h6>", body, re.S)
        summary = re.search(r"<p>(.*?)</p>", body, re.S)
        t = _text(title.group(1)) if title else ""
        sm = _text(summary.group(1))[:SUMMARY_CHARS] if summary else ""
        if t or sm:
            out[n] = [t, sm]
    return out


def parse_person_photo(page: str) -> str | None:
    """A person's photo, if the page has one of its own (not a placeholder)."""
    m = re.search(r'<meta property="og:image" content="([^"]+)"', page)
    if m and "/uploads/" in m.group(1):
        return m.group(1)
    return None


_PERSON_FIELD = r'<li>{label}:</li>\s*<li>(.*?)</li>'


def parse_person(page: str) -> dict:
    """What a person's page says about them: photo, a short biography, birth / death date
    ("1940-05-17", or just the year), country (code) and nickname. Only the keys found."""
    out: dict = {}
    if photo := parse_person_photo(page):
        out["photo"] = photo
    m = re.search(r"<h3>السيرة الذاتية</h3>\s*<p[^>]*>(.*?)</p>", page, re.S)
    if m:
        body = re.sub(r"<a [^>]*id=.read-more.[^>]*>.*?</a>", "", m.group(1), flags=re.S)
        paragraphs = [_text(p) for p in re.split(r"\n\s*\n", html.unescape(body))]
        bio = "\n\n".join(p for p in paragraphs if p)
        if len(bio) > BIO_CHARS:   # cut at the end of a sentence
            cut = bio[:BIO_CHARS]
            end = max(cut.rfind("."), cut.rfind("،"), cut.rfind("\n"))
            bio = (cut[:end + 1] if end > BIO_CHARS // 2 else cut).rstrip("،, \n") + "…"
        if len(bio) >= 20:
            out["bio"] = bio
    for key, kind in (("born", "birth"), ("died", "death")):
        year = re.search(rf"/index/person/{kind}_year/(\d{{4}})/", page)
        if not year:
            continue
        day = re.search(rf"/index/person/{kind}_day/(\d{{2}})-(\d{{2}})/", page)
        out[key] = f"{year.group(1)}-{day.group(1)}-{day.group(2)}" if day else year.group(1)
    country = re.search(r"/index/person/nationality/([a-z]{2})", page)
    if country and country.group(1) in _COUNTRY_CODES:
        out["country"] = _COUNTRY_CODES[country.group(1)]
    nick = re.search(_PERSON_FIELD.format(label="اسم الشهرة"), page, re.S)
    if nick and (n := _text(nick.group(1))):
        out["nick"] = n
    return out


def _episode_gap(theirs: int | None, ours: int | None) -> int:
    """How well episode counts agree: small gap = same series; a clearly different
    count ranks below an unknown one (a remake with another length)."""
    if not theirs or not ours:
        return 100
    gap = abs(theirs - ours)
    return gap if gap <= max(3, ours // 4) else 500


def _same_but_for_spelling(name: str, title: str) -> bool:
    a, b = (re.sub(r"\bال", "", normalize(base_title(t))).replace(" ", "") for t in (name, title))
    return min(len(a), len(b)) >= 5 and difflib.SequenceMatcher(None, a, b).ratio() >= NEAR_RATIO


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

    def find(self, title: str, countries: list[str], year: int | None, episodes: int | None = None,
             foreign: bool = False) -> dict | None:
        """The elCinema series for [title], or None if there's no clear match.

        A result counts when its name (without part markers like "ج2") is the same
        title, it is a TV series or programme, and its country doesn't contradict ours.
        [year] must be reliable (TMDB / Wikidata, not the YouTube upload year): it rules
        out works more than 3 years away. Among several matches, the one whose episode
        count is closest to ours wins, then the closest year, then the first part.
        [foreign]: a dubbed or subtitled series ("تركي مدبلج"). Foreign works are listed by
        their English name, so the first few are opened to read their Arabic one, and their
        country (Turkey) doesn't have to be ours (the channel's)."""
        page = self._get("/search/work/", q=title)
        if not page:
            return None
        key = normalize(base_title(title)).replace(" ", "")
        found = parse_search(page)
        hits = [(wid, name) for wid, name in found if normalize(base_title(name)).replace(" ", "") == key]
        hits.sort(key=lambda h: (part_number(h[1]) or 1, h[0]))
        if foreign and len(hits) < 4:
            hits += [(wid, name) for wid, name in found[:6] if not has_arabic(name)][:4 - len(hits)]
        hits = hits[:4]
        exact = {wid for wid, _ in hits}
        if episodes and episodes >= NEAR_MIN_EPISODES:
            # Spelled a little differently ("الراية البيضاء" / "الراية البيضا"): only with proof, below.
            near = [(wid, name) for wid, name in found if wid not in exact and _same_but_for_spelling(name, title)]
            hits += near[:2]
        candidates, proven = [], []
        for wid, name in hits:
            work_page = self._get(f"/work/{wid}/")
            if not work_page:
                continue
            work = parse_work(work_page)
            if not is_tv(work):
                continue
            outside = work.get("countries") and not set(work["countries"]) & _ARAB
            same_length = bool(episodes and episodes >= NEAR_MIN_EPISODES and work.get("episodes")
                               and abs(work["episodes"] - episodes) <= 1)
            if not has_arabic(name):   # a foreign work: its Arabic name is on its page
                arabic = work.get("title") or ""
                if normalize(base_title(arabic)).replace(" ", "") != key:
                    continue
                name = arabic
            if year and work.get("year") and abs(work["year"] - year) > 3:
                continue
            work["id"] = wid
            elsewhere = countries and work.get("countries") and not set(countries) & set(work["countries"]) \
                and not (foreign and outside)
            if elsewhere or wid not in exact:
                # Another country than ours (often only the channel's: an Egyptian channel showing a
                # Tunisian series), or another spelling: taken when it is as long as ours, and the
                # only one that is.
                if same_length and work.get("year") and not (elsewhere and wid not in exact):
                    proven.append(work)
                continue
            candidates.append((
                _episode_gap(work.get("episodes"), episodes),
                abs(work["year"] - year) if year and work.get("year") else 99,
                part_number(name) or 1,
                work,
            ))
        if not candidates:
            return proven[0] if len(proven) == 1 else None
        return min(candidates, key=lambda c: c[:3])[3]

    def work(self, wid: int) -> dict | None:
        page = self._get(f"/work/{wid}/")
        return parse_work(page) if page else None

    def episodes(self, wid: int) -> dict[str, list[str]]:
        page = self._get(f"/work/{wid}/episodes")
        return parse_episodes(page) if page else {}

    def person(self, pid: int) -> dict:
        page = self._get(f"/person/{pid}/")
        return parse_person(page) if page else {}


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
        retry = entry and not entry.get("data") and (
            entry.get("near") != NEAR_VERSION or (w.get("foreign") and entry.get("foreign") != FOREIGN_VERSION))
        if entry and entry.get("v") == DATA_VERSION and not retry:
            ttl = FOUND_TTL_DAYS if entry.get("data") else MISSING_TTL_DAYS
            if (today - dt.date.fromisoformat(entry["at"])).days < ttl:
                continue
        try:
            data = el.find(w["title"], w.get("countries") or [], w.get("year"), w.get("episodes"),
                           foreign=bool(w.get("foreign")))
        except Exception as exc:   # optional source: never fail the run
            log.warning("elCinema unavailable: %s", exc)
            break
        cache[w["key"]] = {"at": today.isoformat(), "data": data, "v": DATA_VERSION, "near": NEAR_VERSION,
                           **({"foreign": FOREIGN_VERSION} if w.get("foreign") else {})}
        done += 1
    return done


def refresh_elcinema_genres(state: dict, keys: list[str], limit: int = 300, deadline: float | None = None,
                            client: ElCinema | None = None) -> int:
    """Genres of series found before they were read ("تاريخي", "كوميدي"): one work page each,
    for the cached entries in [keys] (most watched first) that don't have them yet."""
    cache = state.get("sources", {}).get("elcinema", {})
    el = client or ElCinema()
    done = 0
    for key in keys:
        if done >= limit or (deadline is not None and time.monotonic() > deadline):
            break
        data = (cache.get(key) or {}).get("data")
        if not data or not data.get("id") or "genres" in data:
            continue
        try:
            work = el.work(int(data["id"]))
        except Exception as exc:   # optional source: never fail the run
            log.warning("elCinema unavailable: %s", exc)
            break
        data["genres"] = (work or {}).get("genres", [])
        done += 1
    return done


def refresh_elcinema_extras(state: dict, works: list[int], people: list[int], today: dt.date,
                            limit: int = 300, deadline: float | None = None, client: ElCinema | None = None) -> int:
    """Episode titles / summaries of [works] and photos / biographies of [people] (one
    page each), into state['sources']['elcinemaEpisodes'][workId] and
    ['elcinemaPeople'][personId] ({at, v, photo?, bio?, born?, died?, country?, nick?})."""
    src = state.setdefault("sources", {})
    eps_cache = src.setdefault("elcinemaEpisodes", {})
    people_cache = src.setdefault("elcinemaPeople", {})
    el = client or ElCinema()
    done = 0
    jobs = [("w", w) for w in works] + [("p", p) for p in people]
    for kind, ident in jobs:
        if done >= limit or (deadline is not None and time.monotonic() > deadline):
            break
        cache = eps_cache if kind == "w" else people_cache
        entry = cache.get(str(ident))
        if entry and (kind == "w" or entry.get("v") == PEOPLE_VERSION) and \
                (today - dt.date.fromisoformat(entry["at"])).days < FOUND_TTL_DAYS:
            continue
        try:
            if kind == "w":
                cache[str(ident)] = {"at": today.isoformat(), "eps": el.episodes(ident)}
            else:
                cache[str(ident)] = {"at": today.isoformat(), "v": PEOPLE_VERSION, **el.person(ident)}
        except Exception as exc:   # optional source: never fail the run
            log.warning("elCinema unavailable: %s", exc)
            break
        done += 1
    return done
