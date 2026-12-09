import datetime as dt

from mosalsalat.build import catalog_delta
from mosalsalat.ramadan import in_hourly_window, ramadan_info, refresh_announced, season


class FakeTmdb:
    def __init__(self, results):
        self.results, self.asked = results, []

    def _get(self, path, **params):
        self.asked.append((path, params))
        return {"results": self.results, "total_pages": 1}


def test_season_shown_ahead_and_hourly_only_close_to_it():
    year, start, end = season(dt.date(2026, 12, 9))
    assert year == 2027 and start.month == 2 and end.month == 3
    assert season(dt.date(2026, 9, 1)) is None
    assert not in_hourly_window(dt.date(2026, 12, 9))
    assert in_hourly_window(start - dt.timedelta(days=3)) and in_hourly_window(end)
    assert not in_hourly_window(end + dt.timedelta(days=5))


def test_announced_series_listed_until_they_are_in_the_catalog():
    tmdb = FakeTmdb([
        {"id": 1, "name": "مسلسل أ", "origin_country": ["SY"], "first_air_date": "2027-02-08", "poster_path": "/a.jpg",
         "overview": "قصة " * 200},
        {"id": 2, "name": "Foreign", "origin_country": ["TR"]},
        {"id": 3, "name": "مسلسل ب", "origin_country": ["EG"]},
    ])
    state, today = {}, dt.date(2026, 12, 9)
    assert refresh_announced(state, tmdb, today) == 2
    assert refresh_announced(state, tmdb, today) == 0          # asked again only after a few days
    params = tmdb.asked[0][1]
    assert params["first_air_date.lte"] == "2027-03-08" and params["with_original_language"] == "ar"
    info = ramadan_info(state, [{"id": "x", "tmdbId": 3}], today)
    assert info["year"] == 2027 and info["start"] == "2027-02-08"
    assert [c["tmdbId"] for c in info["coming"]] == [1]
    assert info["coming"][0]["poster"].endswith("/w342/a.jpg") and len(info["coming"][0]["overview"]) <= 281
    assert ramadan_info(state, [], dt.date(2026, 9, 1)) is None


def test_delta_carries_the_season():
    base = {"generatedAt": "a", "series": []}
    now = {"generatedAt": "b", "series": [], "ramadan": {"year": 2027}}
    assert catalog_delta(base, now)["ramadan"] == {"year": 2027}
    assert "ramadan" not in catalog_delta(base, base)
