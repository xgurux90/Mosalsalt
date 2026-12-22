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


def test_view_counts_are_stored_with_details():
    class YT:
        def videos(self, ids):
            for v in ids:
                yield {"id": v, "contentDetails": {"duration": "PT40M"}, "status": {"embeddable": True},
                       "snippet": {"publishedAt": None}, "statistics": {"viewCount": "1234"}}
    state = {"videos": {}}
    Fetcher(YT(), state).fetch_details_for(["a"])
    assert state["views"] == {"a": 1234}


def test_popularity_tracks_weekly_gain():
    from mosalsalat.build import _popularity
    state = {"views": {"a": 100, "b": 50}}
    eps = [{"v": "a"}, {"v": "b"}]
    assert _popularity(state, "k", eps, dt.date(2026, 1, 1)) == {"views": 150}
    state["views"]["a"] = 400
    assert _popularity(state, "k", eps, dt.date(2026, 1, 8)) == {"views": 450, "weekViews": 300}
    assert _popularity({"views": {}}, "k", eps, dt.date(2026, 1, 8)) == {}


def _ts(day: dt.date, hour: int) -> int:
    return int(dt.datetime(day.year, day.month, day.day, hour, 0, tzinfo=dt.timezone.utc).timestamp())


def test_airing_schedule_weekly_and_daily():
    from mosalsalat.build import airing_schedule
    start = dt.date(2026, 1, 5)   # a Monday
    weekly = [{"p": _ts(start + dt.timedelta(days=7 * w + d), 18)} for w in range(3) for d in (0, 3)]
    today = start + dt.timedelta(days=20)
    assert airing_schedule(weekly, "ongoing", today) == {"days": [0, 3], "h": 18, "m": 0}
    daily = [{"p": _ts(start + dt.timedelta(days=d), 20)} for d in range(10)]
    assert airing_schedule(daily, "ongoing", start + dt.timedelta(days=10))["days"] == list(range(7))
    assert airing_schedule(daily, "ended", start + dt.timedelta(days=10)) is None
    assert airing_schedule(daily, "ongoing", start + dt.timedelta(days=60)) is None   # stopped airing


def test_daily_quota_is_shared_between_runs():
    from mosalsalat.build import DAILY_QUOTA, note_quota, quota_day, run_budget
    day = quota_day(dt.datetime(2026, 1, 2, 7, 30, tzinfo=dt.timezone.utc))
    assert day == "2026-01-01"          # before the Pacific midnight reset
    state: dict = {}
    assert run_budget(state, 6_800, day) == 6_800
    note_quota(state, day, 9_200)
    assert run_budget(state, 600, day) == DAILY_QUOTA - 9_200
    assert run_budget(state, 600, "2026-01-02") == 600   # a new quota day


def test_quick_run_only_reads_channels_with_news():
    from mosalsalat.build import fetch_all

    class YT:
        used, budget = 0, 600

        def channel_playlists(self, cid):
            self.read = getattr(self, "read", []) + [cid]
            return iter(())

        def videos(self, ids):
            return iter(())

    class D:
        enabled = True

        def promoted_channels(self):
            return {}

    state = {"playlists": {}, "uploads": {}, "videos": {}, "channelCheckedAt": {"UC1": "2026-01-01"},
             "channels": {}}
    f = Fetcher(YT(), state)
    f.resolve_cached = lambda c: {"id": c["id"], "title": c["id"], "uploads": "UU"}
    feeds = FakeFeeds({"UC1": [("NEW", "x")], "UC2": [("OLD", "y")]})
    state["feedSeen"] = {"UC2": ["OLD"]}
    fetch_all(f, D(), [{"id": "UC1"}, {"id": "UC2"}], [], dt.date(2026, 1, 1), feeds=feeds, quick=True)
    assert f.yt.read == ["UC1"]    # even though UC1 was already read today


def test_view_counts_refresh_recent_series_first():
    import time as t
    now = int(t.time())
    state = {"lastPlaylists": ["NEW", "OLD", "MID"], "videos": {"n1": [1, 1, 0], "m1": [1, 1, 0], "o1": [1, 1, 0], "gone": [0, 0, 0]},
             "playlists": {
                 "NEW": {"items": [["n1", "t", 0, now - 86_400], ["gone", "t", 1, now]]},
                 "MID": {"items": [["m1", "t", 0, now - 20 * 86_400]]},
                 "OLD": {"items": [["o1", "t", 0, now - 400 * 86_400]]},
             }}
    f = Fetcher(object(), state)
    assert f.recent_catalog_videos() == ["n1", "m1"]   # newest first; old series and deleted videos skipped


def test_numbered_titles_become_seasons():
    from mosalsalat.build import merge_numbered_seasons
    def c(title, season=1, eps=10, key=None):
        from mosalsalat.parsing import series_key
        return {"key": key or series_key(title), "title": title, "season": season, "episodes": [0] * eps,
                "curated": True, "source": "playlist", "kind": "series"}
    best = {}
    for x in [c("صرخة روح"), c("صرخة روح 2"), c("صرخة روح 3"),     # base + numbered parts
              c("ولادة من الخاصرة 1"), c("ولادة من الخاصرة 2"),      # numbered parts only
              c("مرايا 97"), c("مرايا"),                              # a year, not a season
              c("القضية 6008"),                                       # a big number
              c("صبايا", season=2, eps=30), c("صبايا 2", eps=20)]:   # season 2 twice: keep the bigger
        best[(x["key"], x["season"])] = x
    score = lambda x: (x["curated"], len(x["episodes"]), True)
    out = merge_numbered_seasons(best, score)
    from mosalsalat.parsing import series_key
    assert {k: v["title"] for k, v in out.items() if k[0] == series_key("صرخة روح")} == {
        (series_key("صرخة روح"), 1): "صرخة روح", (series_key("صرخة روح"), 2): "صرخة روح", (series_key("صرخة روح"), 3): "صرخة روح"}
    assert (series_key("ولادة من الخاصرة"), 2) in out
    assert (series_key("مرايا 97"), 1) in out and (series_key("القضية 6008"), 1) in out
    assert len(out[(series_key("صبايا"), 2)]["episodes"]) == 30
    assert (series_key("صبايا 2"), 1) not in out


def test_wikidata_details_and_arabic_wikipedia():
    from mosalsalat.sources import commons_image, refresh_arwiki_summaries, wikidata_details
    assert commons_image("http://commons.wikimedia.org/wiki/Special:FilePath/Al%20Nadam.jpg") == \
        "https://commons.wikimedia.org/wiki/Special:FilePath/Al%20Nadam.jpg?width=500"
    state = {"sources": {"wikidata": {"items": [
        ["الندم", "SY", 2016, [], "https://img/nadam.jpg", "الندم (مسلسل)"],
        ["قيامة", "EG", 2001, [], None, None],
        ["قيامة", "SY", 2010, [], None, None],          # two items, same name: ambiguous
    ]}}}
    d = wikidata_details(state)
    assert d[match_key("مسلسل الندم")] == {"year": 2016, "image": "https://img/nadam.jpg", "arwiki": "الندم (مسلسل)"}
    assert match_key("قيامة") not in d

    class Resp:
        status_code = 200
        def json(self):
            return {"extract": "الندم مسلسل سوري من إخراج الليث حجو."}

    class Session:
        def __init__(self):
            self.urls = []
        def get(self, url, **kw):
            self.urls.append(url)
            return Resp()

    sess = Session()
    today = dt.date(2026, 1, 1)
    assert refresh_arwiki_summaries(state, ["الندم (مسلسل)"], today, session=sess) == 1
    assert state["sources"]["arwiki"]["الندم (مسلسل)"]["text"].startswith("الندم مسلسل سوري")
    assert sess.urls[0].endswith("%D8%A7%D9%84%D9%86%D8%AF%D9%85_%28%D9%85%D8%B3%D9%84%D8%B3%D9%84%29")
    assert refresh_arwiki_summaries(state, ["الندم (مسلسل)"], today, session=sess) == 0   # cached


def test_catalog_delta():
    from mosalsalat.build import catalog_delta
    base = {"generatedAt": "T1", "people": {"a": "1"}, "channels": [],
            "series": [{"id": "s1", "t": 1}, {"id": "s2", "t": 1}, {"id": "s3", "t": 1}]}
    now = {"generatedAt": "T2", "people": {"a": "1", "b": "2"}, "channels": [{"id": "c"}],
           "series": [{"id": "s1", "t": 1}, {"id": "s2", "t": 2}, {"id": "s4", "t": 1}]}
    d = catalog_delta(base, now)
    assert d["base"] == "T1" and d["generatedAt"] == "T2"
    assert [x["id"] for x in d["series"]] == ["s2", "s4"]
    assert d["removed"] == ["s3"] and d["people"] == {"b": "2"} and d["channels"] == [{"id": "c"}]
    assert catalog_delta(now, now)["series"] == []


ELCINEMA_WORK = """
<h1>
 <span class="left notranslate" dir="rtl">ضيعة ضايعة ج1</span>
 <span class="left">
 (2008)
 </span>
 <span class= "right" dir="ltr">Deiaa Dayea 1</span>
</h1>
<div class="intro-box"><div class="row">
 <li><a href="/work/1400743/gallery/1/"><img src="https://media0110.elcinema.com/uploads/_315x420_abc.jpg" alt="" /></a></li>
 <a title="x" href="/work/1400743/stats"><div class="stars-orange-60"><i class="fa fa-star fa-1x "></i><div>8.8</div></div></a>
 <ul class="list-separator"><li><a href="/index/work/category/3">مسلسل</a></li><li><a href="/index/work/country/sy">سوريا</a></li></ul>
 <li><a href="/index/work/genre/5">كوميدي</a></li><li><a href="/index/work/genre/8">دراما</a></li>
 <hr/>
 <p>يعرض المسلسل تفاصيل حياة البسطاء في قرية صغيرة<a href='#' id='read-more'>...اقرأ المزيد</a><span class='hide'> منسية في الجبال السورية.</span></p>
 <ul class="list-separator list-title">
 <li>ﺇﺧﺮاﺝ:</li>
 <li><a href="/person/1/">الليث حجو</a> <span class="subheader">(مخرج)</span></li>
 <li><a href="/person/2/">مساعد</a> <span class="subheader">(مخرج منفذ)</span></li>
 </ul>
 <ul class="list-separator list-title">
 <li>طاقم العمل:</li>
 <li><a href="/person/3/">نضال سيجري</a> </li>
 <li><a href="/person/4/">باسم ياخور</a> </li>
 <li><a href="/work/1400743/cast">(المزيد)</a></li>
 </ul>
</div></div>
<h3 class="section-title"><a href="/work/1400743/episodes">حلقات المسلسل</a> (27 حلقة)</h3>
"""


def test_elcinema_parsing_and_matching():
    from mosalsalat.elcinema import ElCinema, base_title, parse_search, parse_work, refresh_elcinema
    w = parse_work(ELCINEMA_WORK)
    assert w["genres"] == ["كوميدي", "دراما"]
    assert w["year"] == 2008 and w["nameEn"] == "Deiaa Dayea" and w["countries"] == ["SY"] and w["rating"] == 8.8
    assert w["poster"].endswith("_315x420_abc.jpg") and w["episodes"] == 27
    assert w["overview"] == "يعرض المسلسل تفاصيل حياة البسطاء في قرية صغيرة منسية في الجبال السورية."
    assert w["directors"] == ["الليث حجو"] and w["cast"] == ["نضال سيجري", "باسم ياخور"]
    assert base_title("ضيعة ضايعة ج2") == "ضيعة ضايعة" and base_title("الهيبة (العودة)") == "الهيبة"
    search = '<a href="/work/9/">ضيعة ضايعة ج2</a><a href="/work/1400743/">ضيعة ضايعة ج1</a><a href="/work/5/">الضايعة</a>'
    assert parse_search(search) == [(9, "ضيعة ضايعة ج2"), (1400743, "ضيعة ضايعة ج1"), (5, "الضايعة")]

    class Fake(ElCinema):
        def __init__(self):
            super().__init__(gap=0)
            self.paths = []
        def _get(self, path, **params):
            self.paths.append(path)
            return search if path.startswith("/search") else ELCINEMA_WORK

    el = Fake()
    found = el.find("مسلسل ضيعة ضايعة", ["SY"], 2009)
    assert found["id"] == 1400743 and el.paths[1] == "/work/1400743/"    # the first part first
    assert Fake().find("ضيعة ضايعة", ["EG"], None) is None                # wrong country
    assert Fake().find("ضيعة ضايعة", ["SY"], 2020) is None                # far from the year

    state: dict = {}
    today = dt.date(2026, 1, 1)
    wanted = [{"key": "k", "title": "ضيعة ضايعة", "countries": ["SY"], "year": 2008}]
    assert refresh_elcinema(state, wanted, today, client=Fake()) == 1
    assert state["sources"]["elcinema"]["k"]["data"]["id"] == 1400743
    assert refresh_elcinema(state, wanted, today, client=Fake()) == 0   # cached


def test_elcinema_number_of_episodes_proves_another_spelling_or_country():
    from mosalsalat.elcinema import NEAR_VERSION, ElCinema, refresh_elcinema
    searches = {
        "ضيعة ضايعة": '<a href="/work/1/">ضيعة ضايعة</a>',
        "ضيعة ضايعه جدا": '<a href="/work/2/">ضيعة ضايعة جد</a>',
        "ضيعة": '<a href="/work/3/">ضيعة ضايعة</a>',
    }

    class Fake(ElCinema):
        def __init__(self):
            super().__init__(gap=0)
        def _get(self, path, **params):
            return searches[params["q"]] if path.startswith("/search") else ELCINEMA_WORK   # Syrian, 27 episodes, 2008

    # On an Egyptian channel, but exactly as long: the same series.
    assert Fake().find("ضيعة ضايعة", ["EG"], None, 27)["year"] == 2008
    assert Fake().find("ضيعة ضايعة", ["EG"], None, 15) is None
    assert Fake().find("ضيعة ضايعة", ["EG"], None) is None
    # Another spelling needs the same length and the same country.
    assert Fake().find("ضيعة ضايعه جدا", ["SY"], None, 26)["year"] == 2008
    assert Fake().find("ضيعة ضايعه جدا", ["SY"], None, 20) is None
    assert Fake().find("ضيعة ضايعه جدا", ["EG"], None, 27) is None
    assert Fake().find("ضيعة", ["SY"], None, 27) is None   # only part of the name

    # Not found by the older search: looked up again, once.
    today = dt.date(2026, 1, 1)
    state = {"sources": {"elcinema": {"k": {"at": "2025-12-30", "data": None, "v": 3}}}}
    wanted = [{"key": "k", "title": "ضيعة ضايعة", "countries": ["EG"], "year": None, "episodes": 27}]
    assert refresh_elcinema(state, wanted, today, client=Fake()) == 1
    assert state["sources"]["elcinema"]["k"]["near"] == NEAR_VERSION
    assert refresh_elcinema(state, wanted, today, client=Fake()) == 0


def test_one_or_two_unknown_videos_are_left_out():
    from mosalsalat.build import is_loose_clip
    def s(n, **kw):
        return {"title": "x", "kind": "series", "status": "complete", "seasons": [{"n": 1, "episodes": [{}] * n}], **kw}
    assert is_loose_clip(s(1)) and is_loose_clip(s(2, kind="cartoon", overview="نص"))
    assert not is_loose_clip(s(3))
    for known in ({"tmdbId": 5}, {"poster": "p"}, {"cast": ["ممثل"]}, {"status": "ongoing"}, {"kind": "show"}):
        assert not is_loose_clip(s(1, **known))


def test_elcinema_episode_counts_pick_the_right_version():
    from mosalsalat.elcinema import _episode_gap
    assert _episode_gap(30, 30) == 0 and _episode_gap(28, 30) == 2
    assert _episode_gap(30, 15) == 500 > _episode_gap(None, 15) == 100   # a different-length remake ranks last


def test_programmes_keep_their_newest_episodes_series_keep_all():
    from mosalsalat.build import trim_programme
    show = {"kind": "show", "seasons": [{"n": 1, "episodes": [{"v": f"v{i}", "p": i} for i in range(10)]}]}
    trim_programme(show, keep=3)
    assert [e["v"] for e in show["seasons"][0]["episodes"]] == ["v7", "v8", "v9"] and show["older"] == 7
    series = {"kind": "series", "seasons": [{"n": 1, "episodes": [{"v": f"v{i}", "p": i} for i in range(10)]}]}
    trim_programme(series, keep=3)
    assert len(series["seasons"][0]["episodes"]) == 10 and "older" not in series


def test_split_catalog(tmp_path):
    import cbor2
    import gzip as gz
    from mosalsalat.build import episode_shard, write_split_catalog
    catalog = {"generatedAt": "T1", "channels": [], "people": {}, "series": [
        {"id": "s8b038f5795", "title": "a", "seasons": [{"n": 1, "playlistId": "PL1", "episodes": [{"v": "x", "n": 1}]}]},
        {"id": "s8b11111111", "title": "b", "seasons": [{"n": 1, "episodes": [{"v": "y", "n": 1}, {"v": "z", "n": 2}]}]},
    ]}
    write_split_catalog(tmp_path, catalog)
    index = cbor2.loads(gz.open(tmp_path / "catalog-index.cbor.gz").read())
    assert index["series"][0]["seasons"] == [{"n": 1, "playlistId": "PL1", "c": 1}]
    assert index["series"][1]["seasons"][0]["c"] == 2 and index["generatedAt"] == "T1"
    shard = cbor2.loads(gz.open(tmp_path / "episodes" / f"{episode_shard('s8b038f5795')}.cbor.gz").read())
    assert shard["base"] == "T1" and set(shard["series"]) == {"s8b038f5795", "s8b11111111"}
    assert shard["series"]["s8b11111111"][0]["episodes"][1]["v"] == "z"


def test_cbor_ready():
    from mosalsalat.build import cbor_ready
    assert cbor_ready({"rating": 7, "titleEn": None, "seasons": [{"playlistId": None, "n": 1}]}) == \
        {"rating": 7.0, "seasons": [{"n": 1}]}


PERSON_PAGE = """<meta property="og:image" content="https://media.elcinema.com/uploads/_320x_abc.jpg">
<h3>السيرة الذاتية</h3>
  <p class="no-margin">ممثل مصري. ولد في الزقازيق.<a href='#' id='read-more'>...اقرأ المزيد</a><span class='hide'> درس المسرح.

شارك في عشرات الأفلام.</span></p>
<ul class="unstyled">
  <li><ul class="list-separator list-title"><li>الموطن:</li>
    <li><a href="/index/person/nationality/eg">مصر</a></li></ul></li>
  <li><ul class="list-separator list-title"><li>تاريخ الميلاد:</li>
    <li><a href="/index/person/birth_day/11-18/">18 نوفمبر</a> <a href="/index/person/birth_year/1946/">1946</a></li></ul></li>
  <li><ul class="list-separator list-title"><li>تاريخ الوفاة:</li>
    <li><a href="/index/person/death_year/2005/">2005</a></li></ul></li>
</ul>
<ul class="list-separator list-title">
  <li>اسم الشهرة:</li>
  <li>الإمبراطور </li>
</ul>"""


def test_parse_person():
    from mosalsalat.elcinema import parse_person
    p = parse_person(PERSON_PAGE)
    assert p["photo"].endswith("_abc.jpg")
    assert p["bio"] == "ممثل مصري. ولد في الزقازيق. درس المسرح.\n\nشارك في عشرات الأفلام."
    assert p["born"] == "1946-11-18" and p["died"] == "2005"
    assert p["country"] == "EG" and p["nick"] == "الإمبراطور"
    assert parse_person("<html></html>") == {}


def test_people_info_files(tmp_path):
    import gzip
    import cbor2
    from mosalsalat.build import person_shard, write_people_info
    write_people_info(tmp_path, {"عادل إمام": {"born": "1940-05-17"}})
    shard = person_shard("عادل إمام")
    assert len(shard) == 2
    data = cbor2.loads(gzip.decompress((tmp_path / "people" / f"{shard}.cbor.gz").read_bytes()))
    assert data == {"people": {"عادل إمام": {"born": "1940-05-17"}}}


def test_genres_read_for_older_elcinema_entries():
    from mosalsalat.elcinema import refresh_elcinema_genres

    class Fake:
        def work(self, wid):
            return {"genres": ["تاريخي"]}
    state = {"sources": {"elcinema": {"a": {"data": {"id": 5}}, "b": {"data": {"id": 6, "genres": []}}, "c": {"data": None}}}}
    assert refresh_elcinema_genres(state, ["a", "b", "c"], client=Fake()) == 1
    assert state["sources"]["elcinema"]["a"]["data"]["genres"] == ["تاريخي"]


def test_channel_countries_and_programme_texts():
    import datetime as dt

    class YT:
        def channels(self, ids):
            return iter([{"id": "UC1", "snippet": {"country": "EG"}}])

        def videos(self, ids):
            text = "ضيف الحلقة {}\nبرنامج حواري أسبوعي يستضيف نجوم الفن والثقافة في مصر والعالم العربي"
            return iter([{"id": v, "snippet": {"description": text.format(v)}} for v in ids])
    state = {"playlists": {}, "uploads": {}, "videos": {},
             "channels": {"UC1": {"id": "UC1"}, "UC2": {"id": "UC2"}, "UC3": {"id": "UC3", "country": "SY"}}}
    f = Fetcher(YT(), state)
    assert f.fill_channel_countries() == 2
    assert state["channels"]["UC1"]["country"] == "EG" and state["channels"]["UC2"]["country"] == ""
    f.fetch_programme_texts({"show": ["v1", "v2"]}, dt.date(2026, 1, 1))
    assert state["programmeTexts"]["show"]["text"].startswith("برنامج حواري أسبوعي")


ELCINEMA_FOREIGN_WORK = """
<h1>
      <span class="right" dir="ltr">
        Resurrection: Ertugrul S1
          <span class="original_title notranslate">(Diriliş: Ertuğrul S1)</span>
      </span>
    <span class="right">
       (2015)
    </span>
      <span class="left" dir="rtl">قيامة أرطغرل ج1</span>
  </h1>
<ul class="list-separator">
  <li><a href="/index/work/category/3">مسلسل</a></li>
  <li><a href="/index/work/country/tr">تركيا</a></li>
</ul>
"""


def test_elcinema_dubbed_series_found_among_foreign_works():
    from mosalsalat.elcinema import ElCinema, parse_work, refresh_elcinema
    w = parse_work(ELCINEMA_FOREIGN_WORK)
    assert w["title"] == "قيامة أرطغرل ج1" and w["year"] == 2015 and w["countries"] == ["TR"]
    assert w["nameEn"] == "Resurrection: Ertugrul"
    search = '<a href="/work/2046110/">Resurrection: Ertugrul S1</a><a href="/work/7/">Other Show</a>'

    class Fake(ElCinema):
        def __init__(self):
            super().__init__(gap=0)
        def _get(self, path, **params):
            if path.startswith("/search"):
                return search
            return ELCINEMA_FOREIGN_WORK if path == "/work/2046110/" else "<h1></h1>"

    # listed by its English name: only looked into for a dubbed series, whose channel's country isn't Turkey
    assert Fake().find("قيامة أرطغرل", ["EG"], None) is None
    assert Fake().find("قيامة أرطغرل", ["EG"], None, foreign=True)["year"] == 2015
    assert Fake().find("وادي الذئاب", ["EG"], None, foreign=True) is None   # its Arabic name differs

    # missed before, as an Arabic series: looked up again once as a dubbed one, then cached
    today = dt.date(2026, 1, 1)
    state = {"sources": {"elcinema": {"k": {"at": "2025-12-30", "data": None, "v": 3}}}}
    wanted = [{"key": "k", "title": "قيامة أرطغرل", "countries": ["EG"], "year": None, "foreign": True}]
    assert refresh_elcinema(state, wanted, today, client=Fake()) == 1
    assert state["sources"]["elcinema"]["k"]["data"]["year"] == 2015
    assert refresh_elcinema(state, wanted, today, client=Fake()) == 0


def test_tmdb_english_show_found_by_english_name():
    from mosalsalat.tmdb import Tmdb

    class Fake(Tmdb):
        def __init__(self, results):
            self.results, self.asked = results, []
        def _get(self, path, **params):
            self.asked.append(params.get("language"))
            return {"results": self.results}
        def details(self, tv_id):
            return {"tmdbId": tv_id}

    oggy = {"id": 1, "name": "Oggy and the Cockroaches", "original_name": "Oggy et les Cafards",
            "original_language": "fr", "genre_ids": [16, 35]}
    t = Fake([oggy])
    assert t.find_series("Oggy & the Cockroaches", [], None, any_language=True, english=True) == {"tmdbId": 1}
    assert t.asked == ["en"]
    # the cartoon wins over a live-action show with the same name
    live = {"id": 2, "name": "Mr. Bean", "original_language": "en", "genre_ids": [35]}
    cartoon = {"id": 3, "name": "Mr. Bean: The Animated Series", "original_language": "en", "genre_ids": [16]}
    assert Fake([live, cartoon]).find_series("Mr Bean", [], None, any_language=True, english=True) == {"tmdbId": 3}
    # only the live-action one: found (and then left out of the cartoons)
    assert Fake([live]).find_series("Mr Bean", [], None, any_language=True, english=True) == {"tmdbId": 2}
    assert Fake([dict(live, name="Mr. Bean Live")]).find_series("Mr Bean", [], None, any_language=True,
                                                                  english=True) is None
