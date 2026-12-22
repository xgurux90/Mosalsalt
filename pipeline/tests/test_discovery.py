import datetime as dt

from mosalsalat.build import Fetcher, assemble, season_candidates_from_playlist
from mosalsalat.discovery import Discovery

T0 = int(dt.datetime(2023, 7, 1, tzinfo=dt.timezone.utc).timestamp())


def _iso(ts):
    return dt.datetime.fromtimestamp(ts, dt.timezone.utc).isoformat()


class FakeYT:
    used = 0

    # playlist id -> (channelId, channelTitle, playlist title, [(video id, title, duration)])
    PLAYLISTS = {
        **{f"PLs{i}": ("UCa", "قناة دراما", f"مسلسل {name} كامل",
                       [(f"s{i}v{n}", f"مسلسل {name} الحلقة {n}", "PT40M") for n in range(1, 8)])
           for i, name in enumerate(["الخربة", "الندم", "الهيبة"])},
        "PLclips": ("UCb", "مقاطع", "أجمل لقطات", [(f"c{n}", f"لقطة {n}", "PT3M") for n in range(1, 8)]),
        "PLblocked": ("UCbad", "قرصنة", "مسلسل نسخة مقرصنة كامل",
                      [(f"b{n}", f"مسلسل نسخة الحلقة {n}", "PT40M") for n in range(1, 8)]),
        "PLtiny": ("UCa", "قناة دراما", "مسلسل قصير", [("t1", "مسلسل قصير الحلقة 1", "PT40M")]),
    }

    def __init__(self):
        self.searches = []

    def search_playlists(self, q, token=None):
        self.searches.append((q, token))
        if token:
            return {"items": []}
        return {"items": [{"id": {"playlistId": pid}, "snippet": {"channelId": ch, "title": t}}
                          for pid, (ch, _, t, _) in self.PLAYLISTS.items()], "nextPageToken": "p2"}

    def playlists_by_id(self, ids):
        for pid in ids:
            ch, cht, title, items = self.PLAYLISTS[pid]
            yield {"id": pid, "snippet": {"channelId": ch, "channelTitle": cht, "title": title, "description": ""},
                   "contentDetails": {"itemCount": len(items)}}

    def playlist_items(self, pid, stop_at=None, **kw):
        return [{"snippet": {"title": t, "position": n, "description": "", "publishedAt": _iso(T0 + n * 86400)},
                 "contentDetails": {"videoId": v}, "status": {"privacyStatus": "public"}}
                for n, (v, t, _) in enumerate(self.PLAYLISTS[pid][3])]

    def videos(self, ids):
        durations = {v: d for (_, _, _, items) in self.PLAYLISTS.values() for v, _, d in items}
        for v in ids:
            yield {"id": v, "contentDetails": {"duration": durations[v]}, "status": {"embeddable": True},
                   "snippet": {"publishedAt": None}}


def test_discovery_finds_validates_and_promotes():
    yt = FakeYT()
    state: dict = {}
    f = Fetcher(yt, state)
    cfg = {"searches_per_run": 2, "queries": [{"q": "مسلسل سوري كامل", "countries": ["SY"]}]}
    d = Discovery(f, cfg, blocked_channels={"UCbad"}, blocked_playlists=set())
    today = dt.date(2024, 1, 1)

    queued = d.search(today)
    assert queued == 4                      # 3 series + clips; tiny (<5 items) and blocked skipped
    assert yt.searches == [("مسلسل سوري كامل", None), ("مسلسل سوري كامل", "p2")]
    f.fetch_video_details()
    accepted = d.validate(lambda pid, pl: bool(season_candidates_from_playlist(pid, pl, state["videos"])))
    assert sorted(accepted) == ["PLs0", "PLs1", "PLs2"]
    assert "PLclips" in state["discovery"]["rejected"]
    assert "PLclips" not in state["playlists"]

    # Channel with 3 accepted series gets promoted to a full channel scan
    promoted = d.promoted_channels()
    assert list(promoted) == ["UCa"] and promoted["UCa"]["countries"] == ["SY"]

    cat = assemble(state, {}, None, today, [])
    titles = sorted(s["title"] for s in cat["series"])
    assert titles == ["الخربة", "الندم", "الهيبة"]
    assert all(s["countries"] == ["SY"] for s in cat["series"])
    assert cat["channels"] == [{"id": "UCa", "title": "قناة دراما", "thumb": None, "countries": []}]

    # Next run: same results are not queued again; exhausted queries are skipped
    assert d.search(today) == 0


def test_programmes_and_cartoons_are_kept_with_their_kind():
    """A talk show (no episode numbers) and a dubbed cartoon (short episodes)."""
    from mosalsalat.build import season_candidates_from_playlist
    ts = lambda n: T0 + n * 86400
    show = {"channelId": "UCs", "title": "برنامج مع ليلى عز العرب", "description": "", "origin": "discovered", "kind": "show",
            "items": [[f"t{n}", f"مع ليلى عز العرب | حلقة {d} مايو", n, ts(10 - n)] for n, d in enumerate(range(1, 8))]}
    cartoon = {"channelId": "UCc", "title": "كابتن ماجد مدبلج", "description": "", "origin": "discovered", "kind": "cartoon",
               "items": [[f"c{n}", f"كابتن ماجد الحلقة {n}", n, ts(n)] for n in range(1, 8)]}
    videos = {**{f"t{n}": [40 * 60, 1, ts(10 - n)] for n in range(7)}, **{f"c{n}": [9 * 60, 1, ts(n)] for n in range(1, 8)}}
    s = season_candidates_from_playlist("PLshow", show, videos)
    assert s and s[0]["kind"] == "show"
    # dated programme: numbered by air date, oldest first
    assert [e["v"] for e in s[0]["episodes"]][:2] == ["t6", "t5"]
    c = season_candidates_from_playlist("PLcar", cartoon, videos)
    assert c and c[0]["kind"] == "cartoon" and c[0]["title"] == "كابتن ماجد" and len(c[0]["episodes"]) == 7


def test_compilation_playlist_is_split_per_cartoon():
    from mosalsalat.build import season_candidates_from_playlist
    names = ["كابتن ماجد", "عدنان ولينا", "الكابتن رابح"]
    items = [[f"v{k}{n}", f"{name} الحلقة {n}", k * 10 + n, T0 + k * 1000 + n]
             for k, name in enumerate(names) for n in range(1, 6)]
    pl = {"channelId": "UCx", "title": "روائع الكرتون القديم وذكريات الطفولة", "description": "",
          "origin": "discovered", "kind": "cartoon", "items": items}
    videos = {i[0]: [20 * 60, 1, i[3]] for i in items}
    out = season_candidates_from_playlist("PLmix", pl, videos)
    assert sorted(c["title"] for c in out) == sorted(names)
    assert all(c["kind"] == "cartoon" and len(c["episodes"]) == 5 for c in out)


def test_song_playlists_are_skipped():
    from mosalsalat.parsing import looks_like_clip
    assert looks_like_clip("اغاني كرتون زمان")
    assert looks_like_clip("شارات سبيستون")


class GapFetcher:
    def __init__(self, yt):
        self.yt, self.state = yt, {"playlists": {}}


def test_search_gaps_queues_whole_uploads_of_the_series():
    yt = FakeYT()
    d = Discovery(GapFetcher(yt), {}, {"UCbad"}, set())
    today = dt.date(2026, 1, 1)
    wanted = [{"key": "k", "title": "الندم", "season": 2, "countries": ["SY"]}, {"key": "z", "title": "الهيبة", "season": 1}]
    assert d.search_gaps(wanted, today, 1) == 1
    assert yt.searches[0][0] == "مسلسل الندم الجزء 2 كامل"
    assert d.st["queue"] == {"PLs1": {"countries": ["SY"], "kind": "series"}}   # only lists named after it
    # The next run goes on with the next series, and neither is searched again for a while
    assert d.search_gaps(wanted, today, 5) == 1
    assert d.search_gaps(wanted, today + dt.timedelta(days=30), 5) == 0
    assert d.search_gaps(wanted, today + dt.timedelta(days=61), 5) == 2
