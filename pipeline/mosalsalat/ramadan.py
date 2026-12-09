"""The coming (or current) Ramadan season: its dates and the series announced for it.

The app shows a countdown before Ramadan, "tonight's episodes" during it, and a page with
the season's series. Series announced on TMDB but not on YouTube yet are listed as "coming"
(not playable); once a playlist appears, the series is in the catalog like any other."""
from __future__ import annotations

import datetime as dt
import logging

from .classify import ramadan_windows
from .tmdb import ARAB_COUNTRIES, IMG

log = logging.getLogger(__name__)

LEAD_DAYS = 75        # the season shows in the app this long before the first day
AFTER_DAYS = 10       # ... and until this long after Eid
REFRESH_DAYS = 2      # how often the announced list is asked again (full runs)
MAX_UPCOMING = 60
OVERVIEW_CHARS = 280


def season(today: dt.date, lead_days: int = LEAD_DAYS, after_days: int = AFTER_DAYS) -> tuple[int, dt.date, dt.date] | None:
    """(year, first day, last day) of the Ramadan the app should show around [today]: from
    [lead_days] before it starts until [after_days] after it ends. None in between seasons."""
    for year, start, end in ramadan_windows():
        if start - dt.timedelta(days=lead_days) <= today <= end + dt.timedelta(days=after_days):
            return year, start, end
    return None


def in_hourly_window(today: dt.date) -> bool:
    """Days the catalog checks for new episodes every hour: the last week before Ramadan
    (first episodes are uploaded the night before) until two days after it."""
    return season(today, lead_days=7, after_days=2) is not None


def _pick(result: dict) -> dict | None:
    origin = [c for c in (result.get("origin_country") or []) if c in ARAB_COUNTRIES]
    title = (result.get("name") or result.get("original_name") or "").strip()
    if not origin or not title:
        return None
    item = {"tmdbId": result["id"], "title": title, "countries": origin,
            "date": result.get("first_air_date") or None}
    if result.get("poster_path"):
        item["poster"] = IMG + "w342" + result["poster_path"]
    overview = (result.get("overview") or "").strip()
    if overview:
        item["overview"] = overview[:OVERVIEW_CHARS].rsplit(" ", 1)[0] + "…" if len(overview) > OVERVIEW_CHARS else overview
    return item


def refresh_announced(state: dict, tmdb, today: dt.date, pages: int = 3) -> int:
    """Asks TMDB which Arabic series start during the season (full runs, every few days).
    Kept in state["ramadanAnnounced"]; returns how many were found (0 if not asked)."""
    s = season(today)
    if not s or tmdb is None:
        return 0
    year, start, end = s
    memo = state.get("ramadanAnnounced") or {}
    if memo.get("year") == year and memo.get("asked") and \
            (today - dt.date.fromisoformat(memo["asked"])).days < REFRESH_DAYS:
        return 0
    found: dict[int, dict] = {}
    for page in range(1, pages + 1):
        data = tmdb._get("discover/tv", language="ar", with_original_language="ar", page=page,
                         sort_by="popularity.desc", include_null_first_air_dates="false",
                         **{"first_air_date.gte": (start - dt.timedelta(days=7)).isoformat(),
                            "first_air_date.lte": end.isoformat()})
        if not data:
            break
        for r in data.get("results") or []:
            item = _pick(r)
            if item:
                found.setdefault(item["tmdbId"], item)
        if page >= (data.get("total_pages") or 1):
            break
    state["ramadanAnnounced"] = {"year": year, "asked": today.isoformat(), "series": list(found.values())[:MAX_UPCOMING]}
    log.info("Ramadan %d: %d series announced on TMDB", year, len(found))
    return len(found)


def ramadan_info(state: dict, series: list[dict], today: dt.date) -> dict | None:
    """What the app needs for the season: its dates and the announced series that aren't
    in the catalog yet (matched by TMDB id)."""
    s = season(today)
    if not s:
        return None
    year, start, end = s
    have = {x.get("tmdbId") for x in series if x.get("tmdbId")}
    memo = state.get("ramadanAnnounced") or {}
    coming = [x for x in memo.get("series", []) if memo.get("year") == year and x["tmdbId"] not in have]
    return {"year": year, "start": start.isoformat(), "end": end.isoformat(), "coming": coming}
