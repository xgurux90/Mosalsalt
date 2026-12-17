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


def _row(vid, title, n, d=2700, t=None):
    from mosalsalat.parsing import extract_series_title
    return {"v": vid, "title": title, "pos": 0, "d": d, "e": 1, "p": 0, "n": n, "s": None,
            "t": t if t is not None else extract_series_title(title)}


def test_strays_left_out_of_a_season():
    from mosalsalat.build import drop_strays
    rows = [_row(f"v{n}", f"مسلسل الندم الحلقة {n}", n) for n in range(1, 11)]
    rows += [
        _row("clip", "مسلسل الندم - الحلقة 4 - أقوى مشهد", 4, d=500),
        _row("two", "مسلسل الندم الحلقة 5 و 6", 5, d=5400),
        _row("long", "مسلسل الندم الحلقات من 1 الى 10", None, d=27000),
        _row("short", "مسلسل الندم الحلقة 7", 7, d=400),
        _row("other", "مسلسل باب الحارة الحلقة 3", 3),
        _row("lang", "Tom & Jerry em Português | Um Pouco de Ar Fresco", None, d=2600),
    ]
    out = drop_strays(rows, "series")
    assert sorted(r["v"] for r in out) == sorted(f"v{n}" for n in range(1, 11))


def test_double_episode_videos_kept_when_the_channel_posts_them_so():
    from mosalsalat.build import drop_strays
    rows = [_row(f"v{n}", f"مسلسل خط الرجعة الحلقة {2 * n - 1}+{2 * n}", 2 * n - 1, d=5400) for n in range(1, 8)]
    assert len(drop_strays(rows, "series")) == 7


def test_full_episode_among_split_parts_stays():
    from mosalsalat.build import drop_strays
    rows = [_row(f"p{n}", f"مسلسل البيت الكبير الحلقة {n} الجزء 1", n, d=640) for n in range(1, 9)]
    rows.append(_row("full", "مسلسل البيت الكبير الحلقة 9 كاملة بدون فواصل", 9, d=2300))
    assert "full" in {r["v"] for r in drop_strays(rows, "series")}


def test_programmes_are_left_alone():
    from mosalsalat.build import drop_strays
    rows = [_row(f"v{n}", f"ضيف الليلة {n} | حلقة كاملة", None, d=1000 * n) for n in range(1, 8)]
    assert len(drop_strays(rows, "show")) == 7


def test_mixed_clip_list_is_not_a_season():
    from mosalsalat.build import drop_strays
    names = ["الكبير أوي", "العراف", "فيفا أطاطا", "الكبير أوي", "في بيتنا روبوت", "الكبير أوي", "العراف", "الكبير أوي"]
    rows = [_row(f"c{i}", f"{n} | موقف مضحك رقم {i}", None, d=600, t=n) for i, n in enumerate(names)]
    assert drop_strays(rows, "series") == []


def test_videos_shared_by_many_series_lists():
    from mosalsalat.build import season_candidates_from_playlist, shared_videos
    junk = [[f"tj{i}", f"Tom and Jerry | Mega Compilation | Vol. {i}", i, 0] for i in range(6)]
    playlists = {
        f"PL{name}": {"channelId": "UCjunk", "title": f"{name} | كرتون كلاسيكي", "items": junk}
        for name in ("كيكي", "ياماتو", "ديفلمان")
    }
    videos = {i[0]: [1300, 1, 0] for i in junk}
    shared = shared_videos(playlists)
    assert shared == {i[0] for i in junk}
    for pid, pl in playlists.items():
        assert season_candidates_from_playlist(pid, pl, videos, "cartoon", shared) == []


def test_list_named_after_a_series_its_videos_never_name():
    from mosalsalat.build import season_candidates_from_playlist
    titles = ["Masha and the Bear | Soup Pursuit", "Little Bear | TOP EPISODES", "Ben 10 | Full Episode",
              "PAW Patrol Bug Rescues", "Peppa Pig Full Episodes"]
    pl = {"channelId": "UCjunk", "title": "الدب برنارد | كرتون أطفال",
          "items": [[f"x{i}", t, i, 0] for i, t in enumerate(titles)]}
    videos = {f"x{i}": [1300, 1, 0] for i in range(len(titles))}
    assert season_candidates_from_playlist("PLx", pl, videos, "cartoon") == []


def test_original_language_uploads_with_a_common_name_are_kept():
    from mosalsalat.build import season_candidates_from_playlist
    pl = {"channelId": "UCtr", "title": "مسلسل العشق وماوي",
          "items": [[f"a{n}", f"Aşk ve Mavi {n}. Bölüm - atv", n, 0] for n in range(1, 8)]}
    videos = {f"a{n}": [7000, 1, 0] for n in range(1, 8)}
    out = season_candidates_from_playlist("PLa", pl, videos)
    assert out and len(out[0]["episodes"]) == 7


def test_place_numbers_are_not_matched_with_other_uploads():
    from mosalsalat.build import _order_episodes, with_alternates
    top = {"episodes": [{"v": "a1", "n": 1}, {"v": "a2", "n": 2}]}
    unnumbered = {"episodes": _order_episodes([{"v": "x", "n": None, "pos": 0}, {"v": "y", "n": None, "pos": 1}])}
    numbered = {"episodes": [{"v": "b2", "n": 2}]}
    out = with_alternates(top, [unnumbered, numbered])
    assert [e.get("alts") for e in out["episodes"]] == [None, ["b2"]]


def _en_playlist(titles, title="PAW Patrol Season 1", d=1320):
    items = [[f"e{i}", t, i, 0] for i, t in enumerate(titles)]
    videos = {f"e{i}": [d, 1, 0] for i in range(len(titles))}
    return {"title": title, "channelId": "UCen", "items": items, "lang": "en"}, videos


def test_english_cartoon_playlist_is_accepted():
    from mosalsalat.build import season_candidates_from_playlist
    pl, videos = _en_playlist([f"PAW Patrol | Season 1 Episode {n} | Full Episode" for n in range(1, 11)])
    out = season_candidates_from_playlist("PLen", pl, videos)
    assert len(out) == 1
    s = out[0]
    assert s["title"] == "PAW Patrol" and s["lang"] == "en" and s["kind"] == "cartoon"
    assert s["key"].startswith("en:") and s["season"] == 1
    assert [e["n"] for e in s["episodes"]][:3] == [1, 2, 3]


def test_english_compilations_and_unnumbered_lists_are_rejected():
    from mosalsalat.build import season_candidates_from_playlist
    pl, videos = _en_playlist([f"Peppa Pig Full Episodes compilation {n}" for n in range(1, 11)],
                              title="Peppa Pig Full Episodes", d=3600 * 2)
    assert season_candidates_from_playlist("PL1", pl, videos) == []
    pl, videos = _en_playlist([f"Funny moments with friends part {chr(65 + n)}" for n in range(10)],
                              title="Cartoons for Kids")
    assert season_candidates_from_playlist("PL2", pl, videos) == []


def test_english_list_goes_through_the_channel_setting():
    from mosalsalat.build import season_candidates_from_playlist
    pl, videos = _en_playlist([f"Octonauts S2 E{n} - The Whale Shark" for n in range(1, 9)], title="Octonauts")
    del pl["lang"]
    assert season_candidates_from_playlist("PL3", pl, videos, default_kind="cartoon", lang="en")[0]["title"] == "Octonauts"


def _ar_playlist(titles, title, d=2700, kind=None):
    items = [[f"a{i}", t, i, 0] for i, t in enumerate(titles)]
    videos = {f"a{i}": [d, 1, 1_600_000_000 + i * 86400] for i in range(len(titles))}
    return {"title": title, "channelId": "UCar", "items": items, **({"kind": kind} if kind else {})}, videos


def test_dated_programme_is_not_a_series():
    from mosalsalat.build import season_candidates_from_playlist
    pl, videos = _ar_playlist([f"أقوى أم في مصر - منافسة - {n} فبراير 2019 - الحلقة {n}" for n in range(1, 9)],
                              "أقوى أم في مصر")
    out = season_candidates_from_playlist("PLd", pl, videos)
    assert out and out[0]["kind"] == "show"


def test_english_clip_list_left_out_of_arabic_catalog():
    from mosalsalat.build import season_candidates_from_playlist
    pl, videos = _ar_playlist([f"Shrek's Best Dad Moments {chr(65 + n)} | Together Time" for n in range(6)], "شريك")
    assert season_candidates_from_playlist("PLe", pl, videos, "cartoon") == []
    # Latin titles with episode numbers (an Arabic series' English name) stay
    pl, videos = _ar_playlist([f"Muhammad The Final Legacy HD Episode {n}" for n in range(1, 8)],
                              "Muhammad The Final Legacy HD | مسلسل قمر بني هاشم")
    assert season_candidates_from_playlist("PLq", pl, videos)


def test_number_in_name_list():
    from mosalsalat.build import season_candidates_from_playlist
    pl, videos = _ar_playlist([f"مسلسل 7 أرواح الحلقة {n}" for n in range(1, 8)], "مسلسل 7 أرواح")
    out = season_candidates_from_playlist("PL7", pl, videos)
    assert [e["n"] for e in out[0]["episodes"]] == list(range(1, 8))


def test_gaps_filled_from_another_upload():
    from mosalsalat.build import FILLED, with_alternates
    FILLED.clear()
    top = {"episodes": [{"v": f"a{n}", "n": n, "e": 1, "d": 2700} for n in (1, 2, 4, 5)]}
    other = {"episodes": [{"v": "b3", "n": 3, "e": 1, "d": 2600}, {"v": "b6", "n": 6, "e": 1, "d": 9000}]}
    out = with_alternates(top, [other])
    assert [e["n"] for e in out["episodes"]] == [1, 2, 3, 4, 5]   # 6 is three episodes in one video
    assert FILLED["episodes"] == 1


def _series(sid, title, ns, year=2018, cast=("أ", "ب"), d=2700):
    return {"id": sid, "title": title, "kind": "series", "year": year, "cast": list(cast), "tmdbId": None,
            "seasons": [{"n": 1, "episodes": [{"v": f"{sid}{n}", "n": n, "d": d} for n in ns]}]}


def test_duplicate_titles():
    from mosalsalat.build import merge_duplicate_titles
    big = _series("s1", "البحر الأسود", [1, 2, 4, 5, 6])
    copy = _series("s2", "البحر الأسود", [3])
    other = _series("s3", "الحديقة السرية", range(1, 10), year=1991, cast=("x",))
    korean = _series("s4", "الحديقة السرية", range(1, 20), year=2010, cast=("y",))
    report = []
    out = merge_duplicate_titles([big, copy, other, korean], report)
    assert [s["id"] for s in out] == ["s1", "s3", "s4"]
    assert [e["n"] for e in big["seasons"][0]["episodes"]] == [1, 2, 3, 4, 5, 6]
    assert {s["title"] for s in out} == {"البحر الأسود", "الحديقة السرية (1991)", "الحديقة السرية (2010)"}


def test_year_sources():
    import datetime as dt
    from mosalsalat.build import uploaded_as_aired, year_in_text
    assert year_in_text("مسلسل الندم 2016", today=dt.date(2026, 1, 1)) == 2016
    assert year_in_text("برنامج ليوم 08 05 2023", today=dt.date(2026, 1, 1)) is None
    day = 86400
    daily = [{"p": 1_600_000_000 + i * day} for i in range(30)]
    bulk = [{"p": 1_600_000_000 + i * 60} for i in range(30)]
    years_apart = [{"p": 1_600_000_000 + i * 200 * day} for i in range(30)]
    assert uploaded_as_aired(daily) and not uploaded_as_aired(bulk) and not uploaded_as_aired(years_apart)


def test_programme_description_from_what_episodes_share():
    from mosalsalat.classify import shared_description
    common = "برنامج يومي يقدمه الإعلامي خالد صلاح يناقش أهم قضايا الشارع المصري"
    descs = [f"ضيف الحلقة رقم {n} الفنان فلان الفلاني يتحدث عن أعماله\n{common}\nاشترك في القناة" for n in range(3)]
    assert shared_description(descs) == common
    assert shared_description(descs[:1]) is None


def test_missing_episode_searches_ask_for_each_number_in_turn():
    import datetime as dt

    class YT:
        def __init__(self):
            self.queries = []

        def search_videos(self, q):
            self.queries.append(q)
            return {"items": [{"id": {"videoId": "v12"}, "snippet": {"title": "مسلسل الندم الحلقة 12"}},
                              {"id": {"videoId": "x"}, "snippet": {"title": "مسلسل الندم الجزء 2 الحلقة 14"}}]}

        def videos(self, ids):
            return iter(())

    state = {"playlists": {}, "uploads": {}, "channels": {}, "videos": {}}
    f = Fetcher(YT(), state)
    wanted = [{"key": "الندم", "title": "الندم", "season": 1, "n": [12, 14]}]
    f.search_missing(wanted, dt.date(2026, 1, 1), 5)
    assert state["foundEpisodes"]["الندم"]["1"] == {"12": "v12"}   # 14 is season 2's
    f.search_missing(wanted, dt.date(2026, 1, 2), 5)
    assert f.yt.queries == ["مسلسل الندم الحلقة 12", "مسلسل الندم الحلقة 14"]


def test_alternates_listed_once():
    from mosalsalat.build import with_alternates
    top = {"episodes": [{"v": "a1", "n": 1, "d": 2400}, {"v": "a2", "n": 2, "d": 2400}]}
    # The same other upload seen twice (its playlist and its channel's uploads).
    other = {"episodes": [{"v": "b1", "n": 1, "d": 2400}, {"v": "b2", "n": 2, "d": 2400}]}
    out = with_alternates(top, [other, dict(other)])
    assert [e.get("alts") for e in out["episodes"]] == [["b1"], ["b2"]]


def test_ordinal_named_lists_become_seasons():
    from mosalsalat.build import fold_ordinal_titles
    from mosalsalat.parsing import series_key

    def cand(title, season=1, kind="series"):
        return {"key": series_key(title), "title": title, "season": season, "kind": kind}
    plain, first, second = cand("باب الحارة"), cand("باب الحارة الاول"), cand("باب الحارة الثاني", 2)
    pair = [cand("كان ياما كان الأول"), cand("كان ياما كان الثاني")]
    alone = cand("الرجل الثالث")
    show = cand("مهرجان لبرثة التراثي الرابع", kind="show")
    cands = [plain, first, second, *pair, alone, show]
    assert fold_ordinal_titles(cands) == 4
    assert (first["key"], first["season"]) == (plain["key"], 1) and second["season"] == 2
    assert first["title"] == "باب الحارة"
    assert [c["season"] for c in pair] == [1, 2] and pair[0]["key"] == pair[1]["key"] == series_key("كان ياما كان")
    assert alone["title"] == "الرجل الثالث" and show["title"] == "مهرجان لبرثة التراثي الرابع"


def test_english_lists_in_other_languages_or_live_action_are_left_out():
    from mosalsalat.build import EN_LISTS, season_candidates_from_playlist
    EN_LISTS.clear()
    pl, videos = _en_playlist([f"Oggy und die Kakerlaken - Ganze Folge {n}" for n in range(1, 11)],
                              title="Oggy und die Kakerlaken")
    assert season_candidates_from_playlist("PLde", pl, videos) == []
    pl, videos = _en_playlist([f"Power Rangers Samurai Episode {n}" for n in range(1, 11)], title="Power Rangers")
    assert season_candidates_from_playlist("PLpr", pl, videos) == []
    pl, videos = _en_playlist([f"Baal Veer - Episode {n} - {n}th August, 2020" for n in range(4, 14)], title="Baal Veer")
    assert season_candidates_from_playlist("PLbv", pl, videos) == []
    assert EN_LISTS["other language"] == EN_LISTS["not a cartoon"] == EN_LISTS["TV serial by air date"] == 1


def test_english_spellings_share_a_show_and_keep_their_id():
    from mosalsalat.build import season_candidates_from_playlist
    from mosalsalat.parsing import cartoon_key
    a, va = _en_playlist([f"Zig & Sharko | Season 1 Episode {n}" for n in range(1, 9)], title="Zig & Sharko")
    b, vb = _en_playlist([f"Zig and Sharko - Season 2 Episode {n}" for n in range(1, 9)], title="Zig and Sharko S2")
    ca, cb = season_candidates_from_playlist("PLa", a, va)[0], season_candidates_from_playlist("PLb", b, vb)[0]
    assert ca["key"] == cb["key"]
    assert ca["idKey"] == "en:" + cartoon_key("Zig & Sharko")   # the id the app already knows
    # a video shared with other lists stays when it names the show, however it's spelled
    shared = {"e0", "e1", "e2", "e3", "e4"}
    c, vc = _en_playlist([f"Oggy and the Cockroaches - Episode {n} (S01E{n})" for n in range(1, 9)],
                         title="Oggy and the Cockroaches Season 1")
    assert len(season_candidates_from_playlist("PLo", c, vc, shared=shared)[0]["episodes"]) == 8
