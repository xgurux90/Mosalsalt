"""Feeds, outside series lists, compressed state and quota priorities."""
import datetime as dt
from pathlib import Path

from mosalsalat.build import Fetcher, effective_mode, load_state, save_state
from mosalsalat.discovery import Discovery
from mosalsalat.feeds import parse_feed
from mosalsalat.sources import TmdbIndex, match_key, wikidata_playlists, wikidata_titles

FEED = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns="http://www.w3.org/2005/Atom">
 <entry><id>yt:video:AAA</id><yt:videoId>AAA</yt:videoId><title>مسلسل الندم الحلقة 13</title></entry>
 <entry><id>yt:video:BBB</id><yt:videoId>BBB</yt:videoId><title>مسلسل الندم الحلقة 12</title></entry>
</feed>"""


def test_parse_feed():
    assert parse_feed(FEED) == [("AAA", "مسلسل الندم الحلقة 13"), ("BBB", "مسلسل الندم الحلقة 12")]


class FakeFeeds:
    ok, failed = 2, 1

    def __init__(self, data):
        self.data = data

    def channels(self, ids):
        return {c: self.data.get(c) for c in ids}


def test_channels_with_news_only_flags_unseen_uploads():
    state = {"playlists": {"PL1": {"items": [["BBB", "t", 0, 0]]}}, "uploads": {}, "videos": {}}
    f = Fetcher(object(), state)
    feeds = FakeFeeds({"UC1": [("AAA", "x"), ("BBB", "y")], "UC2": [("BBB", "y")], "UC3": None})
    assert f.channels_with_news(feeds, ["UC1", "UC2", "UC3"]) == {"UC1"}
    # The same unseen upload doesn't flag the channel again the next day.
    assert f.channels_with_news(feeds, ["UC1", "UC2", "UC3"]) == set()


def test_match_key_ignores_prefix_and_season():
    assert match_key("مسلسل باب الحارة الجزء الثاني") == match_key("باب الحاره")
    assert match_key("الهيبة 2") == match_key("الهيبه")


def test_tmdb_index_prefers_country_and_year():
    state = {"sources": {"tmdb": {"items": [
        [1, "الندم", "الندم", 2016, ["SY"], 5.0],
        [2, "الندم", "الندم", 1990, ["EG"], 1.0],
        [3, "ضيعة ضايعة", "ضيعة ضايعة", 2008, ["SY"], 9.0],
    ]}}}
    idx = TmdbIndex(state)
    assert idx.find("مسلسل الندم", ["SY"], 2016) == 1
    assert idx.find("الندم", ["EG"], 1991) == 2
    assert idx.find("شيء آخر", ["SY"], None) is None
    wanted = idx.wanted_titles({match_key("الندم")}, ["SY"], 10)
    assert wanted == [("ضيعة ضايعة", "SY")]


def test_wikidata_helpers():
    state = {"sources": {"wikidata": {"items": [
        ["الندم", "SY", 2016, ["PLabc"]],
        ["قديم جدا", "EG", 1980, []],
        [None, "JO", None, ["PLxyz", "notaplaylist"]],
    ]}}}
    assert wikidata_playlists(state) == {"PLabc": ["SY"], "PLxyz": ["JO"]}
    assert wikidata_titles(state, {match_key("الندم")}, 5) == [("قديم جدا", "EG")]


def test_state_gzip_round_trip_and_plain_fallback(tmp_path: Path):
    plain = tmp_path / "state.json"
    save_state(plain, {"a": 1, "t": "عربي"})
    # A run that now writes state.json.gz still finds the old plain file.
    assert load_state(tmp_path / "state.json.gz") == {"a": 1, "t": "عربي"}
    save_state(tmp_path / "state.json.gz", {"b": 2})
    assert load_state(tmp_path / "state.json.gz") == {"b": 2}
    assert (tmp_path / "state.json.gz").read_bytes()[:2] == b"\x1f\x8b"


def test_low_yield_channels_also_read_uploads():
    state = {"channelYield": {"UC1": 0, "UC2": 12}}
    assert effective_mode(state, {"id": "UC1", "videoCount": 500}, {}) == "both"
    assert effective_mode(state, {"id": "UC2", "videoCount": 500}, {}) == "playlists"
    assert effective_mode(state, {"id": "UC3", "videoCount": 500}, {}) == "playlists"   # never assembled yet
    assert effective_mode(state, {"id": "UC1", "videoCount": 5}, {}) == "playlists"     # tiny channel


class VideosYT:
    def __init__(self, alive):
        self.alive = alive
        self.asked = []

    def videos(self, ids):
        self.asked.append(list(ids))
        for v in ids:
            if v in self.alive:
                yield {"id": v, "contentDetails": {"duration": "PT40M"}, "status": {"embeddable": True},
                       "snippet": {"publishedAt": None}}


def test_recheck_rotates_and_marks_deleted():
    state = {"videos": {"a": [1, 1, 0], "b": [1, 1, 0], "c": [1, 1, 0], "d": [0, 0, 0]}}
    yt = VideosYT(alive={"a", "c"})
    f = Fetcher(yt, state)
    assert f.recheck_videos(2) == 2
    assert yt.asked[-1] == ["a", "b"]
    assert state["videos"]["b"] == [0, 0, 0]          # deleted: dropped from the catalog
    f.recheck_videos(1)
    assert yt.asked[-1] == ["a"]                       # deleted ones leave the rotation; wraps around


def test_missing_details_newest_series_first():
    state = {"videos": {"x1": [1, 1, 0]}, "uploads": {}, "playlists": {
        "OLD": {"items": [["o1", "t", 0, 100], ["o2", "t", 1, 101]]},
        "NEW": {"items": [["n1", "t", 0, 900], ["x1", "t", 1, 901]]},
    }}
    f = Fetcher(object(), state)
    assert f.missing_details() == ["n1", "o1", "o2"]


class SearchYT:
    used, budget = 0, 10_000

    def __init__(self):
        self.queries = []

    def search_playlists(self, q, token=None):
        self.queries.append(q)
        return {"items": [
            {"id": {"playlistId": "PLgood"}, "snippet": {"title": "مسلسل ضيعة ضايعة الجزء الأول", "channelId": "UCa"}},
            {"id": {"playlistId": "PLother"}, "snippet": {"title": "أغاني منوعة", "channelId": "UCb"}},
        ]}

    def playlists_by_id(self, ids):
        self.fetched = list(ids)
        return iter(())


def test_title_search_keeps_only_matching_playlists_and_searches_once():
    state: dict = {"playlists": {}}
    yt = SearchYT()
    f = Fetcher(yt, state)
    d = Discovery(f, {"queries": ["مسلسل سوري"], "searches_per_run": 1}, set(), set())
    d.search(dt.date(2026, 1, 1), titles=[("ضيعة ضايعة", "SY")])
    assert yt.queries == ["مسلسل ضيعة ضايعة"]
    assert yt.fetched == ["PLgood"]   # the unrelated playlist was ignored
    # Already searched: the next run uses the general query instead.
    d.search(dt.date(2026, 1, 2), titles=[("ضيعة ضايعة", "SY")])
    assert yt.queries[-1] == "مسلسل سوري"


def test_only_our_playlists_spend_quota(monkeypatch):
    import mosalsalat.build as b
    monkeypatch.setattr(b, "_today", lambda: dt.date(2026, 6, 30))
    state = {"videos": {}, "uploads": {}, "lastPlaylists": ["IN"], "discovery": {"pending": ["WAIT"]},
             "playlists": {
                 "IN": {"items": [["a", "t", 0, 5]], "at": "2026-01-01"},
                 "WAIT": {"items": [["b", "t", 0, 4]], "at": "2026-01-01"},
                 "NEW": {"items": [["c", "t", 0, 3]], "at": "2026-06-29"},
                 "OLD": {"items": [["d", "t", 0, 9]], "at": "2026-06-10"},
                 "STALE": {"items": [["e", "t", 0, 1]], "at": "2026-05-01"},
             }}
    f = Fetcher(object(), state)
    assert [p for p, r in state["playlists"].items() if f.wanted_playlist(p, r)] == ["IN", "WAIT", "NEW", "STALE"]
    assert f.missing_details() == ["a", "b", "c", "e"]
