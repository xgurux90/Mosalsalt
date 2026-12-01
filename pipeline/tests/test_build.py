import datetime as dt

from mosalsalat.build import Fetcher, assemble, extract_starring
from mosalsalat.classify import ramadan_season_for, merge_genres

T0 = int(dt.datetime(2024, 3, 11, tzinfo=dt.timezone.utc).timestamp())  # 1 Ramadan 1445
DAY = 86400


class FakeYT:
    """Stands in for the YouTube client with a tiny channel."""

    used = 0

    def channel_by(self, **kw):
        return {"id": "UC1", "snippet": {"title": "Drama SY", "thumbnails": {}},
                "contentDetails": {"relatedPlaylists": {"uploads": "UU1"}}, "statistics": {"videoCount": "40"}}

    def channel_playlists(self, cid):
        yield {"id": "PL1", "snippet": {"title": "مسلسل الندم كامل HD", "description": "دراما اجتماعية"},
               "contentDetails": {"itemCount": 12}}
        yield {"id": "PL2", "snippet": {"title": "برومو المسلسلات", "description": ""},
               "contentDetails": {"itemCount": 9}}

    def playlist_items(self, pid, stop_at=None, **kw):
        if pid == "PL1":
            # deliberately out of order + a promo
            order = [3, 1, 2, 5, 4] + list(range(6, 13))
            items = [self._it(f"v{n}", f"مسلسل الندم الحلقة {n}", pos, T0 + n * DAY)
                     for pos, n in enumerate(order)]
            items.append(self._it("promo", "برومو مسلسل الندم", 9, T0))
            items[1]["snippet"]["description"] = "بطولة: سلوم حداد، باسم ياخور، دانا مارديني"
            return items
        # uploads: series without playlist
        return [self._it(f"u{n}", f"مسلسل ضيعة ضايعة ج2 ح{n}", n, T0 - 400 * DAY + n * DAY) for n in range(1, 5)]

    def videos(self, ids):
        for v in ids:
            yield {"id": v, "contentDetails": {"duration": "PT2M" if v == "promo" else "PT45M10S"},
                   "status": {"embeddable": v != "v5"}, "snippet": {"publishedAt": None}}

    @staticmethod
    def _it(vid, title, pos, ts):
        return {"snippet": {"title": title, "position": pos, "description": "",
                            "publishedAt": dt.datetime.fromtimestamp(ts, dt.timezone.utc).isoformat()},
                "contentDetails": {"videoId": vid}, "status": {"privacyStatus": "public"}}


def test_end_to_end_catalog():
    state: dict = {}
    f = Fetcher(FakeYT(), state)
    cfg = {"name": "Drama SY", "handle": "@x", "countries": ["SY"], "mode": "both"}
    ch = f.resolve_channel(cfg)
    f.refresh_channel(ch, "both")
    f.fetch_video_details()
    today = dt.date(2024, 6, 1)
    cat = assemble(state, {"UC1": cfg}, None, today, [])

    by_title = {s["title"]: s for s in cat["series"]}
    assert set(by_title) == {"الندم", "ضيعة ضايعة"}

    nadam = by_title["الندم"]
    eps = nadam["seasons"][0]["episodes"]
    assert [e["n"] for e in eps] == list(range(1, 13))
    assert [e["v"] for e in eps][:5] == ["v1", "v2", "v3", "v4", "v5"]
    assert eps[4].get("x") == 1          # not embeddable
    assert nadam["seasons"][0]["playlistId"] == "PL1"
    assert nadam["countries"] == ["SY"]
    assert "social" in nadam["genres"]
    assert nadam["ramadan"] == 2024
    assert nadam["cast"] == ["سلوم حداد", "باسم ياخور", "دانا مارديني"]
    assert nadam["status"] == "complete"

    day3 = by_title["ضيعة ضايعة"]
    assert day3["seasons"][0]["n"] == 2
    assert day3["seasons"][0]["playlistId"] is None
    assert [e["n"] for e in day3["seasons"][0]["episodes"]] == [1, 2, 3, 4]


def test_ramadan_windows():
    assert ramadan_season_for(dt.date(2025, 3, 10)) == 2025
    assert ramadan_season_for(dt.date(2025, 7, 10)) is None
    assert ramadan_season_for(dt.date(1999, 12, 20)) == 1999


def test_merge_genres():
    assert merge_genres([35, 10766], "مسلسل كوميدي") == ["comedy"]
    assert merge_genres([], "") == ["drama"]
    assert "bedouin" in merge_genres([18], "مسلسل بدوي")


def test_extract_starring():
    assert extract_starring("قصة..\nبطولة : عادل إمام - يسرا و محمود حميدة") == ["عادل إمام", "يسرا", "محمود حميدة"]


def test_unnumbered_episode_gets_a_number():
    from mosalsalat.build import _order_episodes
    rows = [{"n": 2, "pos": 1}, {"n": None, "pos": 3}, {"n": 1, "pos": 0}, {"n": 3, "pos": 2}]
    out = _order_episodes(rows)
    assert [r["n"] for r in out] == [1, 2, 3, 4]


def test_quota_exhausted_keeps_known_channels():
    """Regression: running out of quota on the first request must not drop
    series from channels that were fetched on earlier runs."""
    from mosalsalat.build import fetch_all
    from mosalsalat.discovery import Discovery
    from mosalsalat.youtube import QuotaExhausted

    # Day 1: normal run fills the state.
    state: dict = {}
    f = Fetcher(FakeYT(), state)
    cfg = {"name": "Drama SY", "handle": "@x", "countries": ["SY"], "mode": "both"}
    disc = Discovery(f, {"queries": []}, set(), set())
    channel_cfg, _, quota_hit, _ = fetch_all(f, disc, [cfg], [], dt.date(2024, 6, 1))
    assert not quota_hit
    day1 = assemble(state, channel_cfg, None, dt.date(2024, 6, 1), [])

    # Day 2: every API call fails with "quota exceeded".
    class NoQuota(FakeYT):
        def _fail(self, *a, **k):
            raise QuotaExhausted("quota")
        channel_by = channel_playlists = playlist_items = videos = search_playlists = playlists_by_id = _fail

    f2 = Fetcher(NoQuota(), state)
    disc2 = Discovery(f2, {"queries": ["مسلسل سوري كامل"]}, set(), set())
    channel_cfg2, _, quota_hit2, _ = fetch_all(f2, disc2, [cfg], [], dt.date(2024, 6, 2))
    assert quota_hit2
    day2 = assemble(state, channel_cfg2, None, dt.date(2024, 6, 2), [])
    assert sorted(s["title"] for s in day2["series"]) == sorted(s["title"] for s in day1["series"])
    assert len(day2["series"]) == 2


def test_alternates_from_other_uploads():
    from mosalsalat.build import with_alternates
    top = {"episodes": [{"v": "a1", "n": 1, "e": 1}, {"v": "a2", "n": 2, "e": 1}, {"v": "a3", "n": 3, "e": 1}]}
    other = {"episodes": [{"v": "b1", "n": 1, "e": 1}, {"v": "b2", "n": 2, "e": 0}]}
    third = {"episodes": [{"v": "c1", "n": 1, "e": 1}, {"v": "c3", "n": 3, "e": 1}]}
    out = with_alternates(top, [other, third])
    assert [e.get("alts") for e in out["episodes"]] == [["b1", "c1"], None, ["c3"]]
    assert "alts" not in top["episodes"][0]   # the original is left alone
