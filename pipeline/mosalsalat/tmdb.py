"""TMDB lookups: posters, overview, genres, cast."""
from __future__ import annotations

import logging
import time

import requests

from .arabic import has_arabic, normalize
from .names import latin_key
from .parsing import english_key

log = logging.getLogger(__name__)
API = "https://api.themoviedb.org/3/"
IMG = "https://image.tmdb.org/t/p/"

ARAB_COUNTRIES = {"SY", "EG", "JO", "LB", "PS", "IQ", "SA", "KW", "AE", "QA", "BH", "OM", "YE",
                  "MA", "DZ", "TN", "LY", "SD"}

PROGRAMME_GENRES = {10767, 10764, 10763, 99, 10762, 10751, 35}   # talk, reality, news, documentary, kids, family, comedy


class Tmdb:
    def __init__(self, key: str, session: requests.Session | None = None):
        self.http = session or requests.Session()
        self.params: dict = {}
        self.headers: dict = {}
        # v4 read tokens are long JWTs; v3 keys are 32 hex chars.
        if len(key) > 40:
            self.headers["Authorization"] = f"Bearer {key}"
        else:
            self.params["api_key"] = key
        self.calls = 0

    def _get(self, path: str, **params) -> dict | None:
        params.update(self.params)
        for attempt in range(4):
            self.calls += 1
            try:
                r = self.http.get(API + path, params=params, headers=self.headers, timeout=30)
            except requests.RequestException as exc:
                log.warning("TMDB %s network error (try %d): %s", path, attempt + 1, exc)
                time.sleep(2 * (attempt + 1))
                continue
            if r.status_code == 200:
                return r.json()
            if r.status_code == 429 or r.status_code >= 500:
                time.sleep(1 + 2 ** attempt)
                continue
            if r.status_code != 404:
                log.warning("TMDB %s -> %s %s", path, r.status_code, r.text[:200])
            return None
        return None

    def find_series(self, title: str, countries: list[str], year_hint: int | None,
                    any_language: bool = False, english: bool = False) -> dict | None:
        """Best TMDB match. Arabic originals only, unless [any_language] (dubbed cartoons).
        [english]: an English show, searched and compared by its English name ("Oggy and the
        Cockroaches" is "Oggy et les Cafards" originally and "أوغي والصراصير" in Arabic)."""
        data = self._get("search/tv", query=title, language="en" if english else "ar", include_adult="false")
        if not data:
            return None
        key = english_key if english else (lambda t: normalize(t).replace(" ", ""))
        want = key(title)
        best, best_score = None, 0.0
        for r in data.get("results", [])[:10]:
            if r.get("original_language") != "ar" and not any_language:
                continue
            names = {key(r.get("name", "")), key(r.get("original_name", ""))}
            if want in names:
                score = 1.0
            elif any(want and n and (want in n or n in want) for n in names):
                score = 0.6
            else:
                continue
            origin = set(r.get("origin_country") or [])
            if any_language:
                if 16 in (r.get("genre_ids") or []):
                    score += 0.3   # animation
            elif countries and origin & set(countries):
                score += 0.3
            elif origin and not origin & ARAB_COUNTRIES:
                score -= 0.5
            year = (r.get("first_air_date") or "")[:4]
            if year_hint and year.isdigit() and abs(int(year) - year_hint) <= 1:
                score += 0.2
            if english and 16 not in (r.get("genre_ids") or []):
                # A live-action show only counts when nothing animated matches, and only by its
                # exact name ("Mr Bean" lists are the cartoon, unless no cartoon is found).
                if score < 1.0:
                    continue
                score -= 0.15
            if score > best_score:
                best, best_score = r, score
        if not best or best_score < 0.8:
            return None
        return self.details(best["id"])

    def find_original(self, names: list[str], year_hint: int | None, cartoon: bool = False) -> dict | None:
        """A dubbed series by its original name ("Kızılcık Şerbeti"): the name has to be exactly
        that (accents aside). Among namesakes an animated one is taken for a [cartoon] (and the
        other way round), then the one from about [year_hint], then the best known."""
        for name in names:
            data = self._get("search/tv", query=name, language="en", include_adult="false")
            want, hits = latin_key(name), []
            for r in (data or {}).get("results", [])[:10]:
                if want not in (latin_key(r.get("name", "")), latin_key(r.get("original_name", ""))):
                    continue
                if r.get("original_language") == "ar":
                    continue
                same_kind = cartoon == (16 in (r.get("genre_ids") or []))
                year = (r.get("first_air_date") or "")[:4]
                near = bool(year_hint and year.isdigit() and abs(int(year) - year_hint) <= 1)
                hits.append((same_kind, near, r.get("vote_count") or 0, r.get("popularity") or 0, r["id"]))
            if hits:
                return self.details(max(hits)[4])
        return None

    def find_programme(self, title: str, countries: list[str]) -> dict | None:
        """An Arabic TV programme by its exact name. TMDB must file it as a programme (talk,
        reality, documentary, news, kids, comedy...), so a drama of the same name isn't taken."""
        data = self._get("search/tv", query=title, language="ar", include_adult="false")
        want = normalize(title).replace(" ", "")
        for r in (data or {}).get("results", [])[:10]:
            genres = set(r.get("genre_ids") or [])
            origin = set(r.get("origin_country") or [])
            if r.get("original_language") == "ar" and genres & PROGRAMME_GENRES and not genres & {18, 16, 80, 9648} \
                    and (not origin or not countries or origin & set(countries)) \
                    and want in {normalize(n).replace(" ", "") for n in (r.get("name", ""), r.get("original_name", ""))}:
                return self.details(r["id"])
        return None

    def details(self, tv_id: int) -> dict | None:
        d = self._get(f"tv/{tv_id}", language="ar", append_to_response="aggregate_credits,translations")
        if not d:
            return None
        en_name = None
        for tr in (d.get("translations") or {}).get("translations", []):
            if tr.get("iso_639_1") == "en":
                en_name = (tr.get("data") or {}).get("name") or None
        overview = d.get("overview") or ""
        if not overview:
            for tr in (d.get("translations") or {}).get("translations", []):
                if tr.get("iso_639_1") == "en":
                    overview = (tr.get("data") or {}).get("overview") or ""
        credits = d.get("aggregate_credits") or {}
        cast = []
        profiles = {}
        for c in sorted(credits.get("cast", []), key=lambda c: c.get("order", 999))[:15]:
            name = c.get("original_name") if has_arabic(c.get("original_name", "")) else c.get("name")
            if name:
                cast.append(name)
                if c.get("profile_path"):
                    profiles[name] = IMG + "w185" + c["profile_path"]
        directors = []
        for c in credits.get("crew", []):
            jobs = {j.get("job") for j in c.get("jobs", [])}
            if "Director" in jobs:
                name = c.get("original_name") if has_arabic(c.get("original_name", "")) else c.get("name")
                if name and name not in directors:
                    directors.append(name)
                    if c.get("profile_path"):
                        profiles[name] = IMG + "w185" + c["profile_path"]
        if not en_name and not has_arabic(d.get("original_name", "")):
            en_name = d.get("original_name")
        return {
            "tmdbId": d["id"],
            "name": d.get("name"),
            "nameEn": en_name,
            "overview": overview,
            "poster": IMG + "w342" + d["poster_path"] if d.get("poster_path") else None,
            "backdrop": IMG + "w780" + d["backdrop_path"] if d.get("backdrop_path") else None,
            "firstAirDate": d.get("first_air_date") or None,
            "genreIds": [g["id"] for g in d.get("genres", [])],
            "countries": d.get("origin_country") or [],
            "rating": round(d.get("vote_average") or 0, 1) or None,
            "status": d.get("status"),
            "episodeCount": d.get("number_of_episodes"),
            "cast": cast,
            "directors": directors[:3],
            "profiles": profiles,
        }
