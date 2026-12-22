"""Original names of dubbed series, dramas on programme channels, weak programmes, episodes in parts."""
import datetime as dt

from mosalsalat.build import (DAILY_QUOTA, Fetcher, _order_episodes, _parts_are_not_seasons, _split_in_parts,
                              idle_reason, is_weak_programme, quick_budget, season_candidates_from_playlist)
from mosalsalat.names import known_dramas, latin_key, original_names
from mosalsalat.parsing import extract_series_title, is_drama_list, parse_part, rated_list_title, series_key
from mosalsalat.ramadan import season
from mosalsalat.tmdb import Tmdb

DAY = dt.date(2026, 12, 22)
OLD = int(dt.datetime(2020, 1, 1, tzinfo=dt.timezone.utc).timestamp())


# ---------------------------------------------------------------- original names
def test_latin_key_ignores_accents():
    assert latin_key("Kızılcık Şerbeti") == latin_key("KIZILCIK SERBETI".lower())
    assert latin_key("Muhteşem Yüzyıl: Kösem") == latin_key("Muhtesem Yuzyil Kosem")


def test_original_name_from_the_videos():
    videos = [f"Kızılcık Şerbeti {n}. Bölüm" for n in range(1, 6)]
    assert original_names("شراب التوت", ["شراب التوت"], videos, True)[0] == "Kızılcık Şerbeti"


def test_original_name_from_the_list_only_when_foreign():
    assert "Love O2O" in original_names("ابتسامة جميلة", ["⭐️ 9.2 ابتسامة جميلة | Love O2O دراما مكتملة"], [], False)
    assert original_names("باب الحارة", ["باب الحارة Bab Al Hara"], ["الحلقة 1"], False) == []


def test_hand_written_name_comes_first():
    assert original_names("الطبيب المعجزة", [], [], True)[:1] == ["Mucize Doktor"]
    assert series_key("أولاد مفيدة") in known_dramas()


class FakeTmdb(Tmdb):
    def __init__(self, results):
        self.results = results

    def _get(self, path, **params):
        return {"results": self.results}

    def details(self, tv_id):
        return {"id": tv_id}


def test_find_original_wants_the_exact_name_and_the_right_kind():
    t = FakeTmdb([
        {"id": 1, "name": "Mucize Doktor Özel", "original_language": "tr", "vote_count": 900},
        {"id": 2, "name": "Mucize Doktor", "original_language": "tr", "vote_count": 50, "first_air_date": "2019-09-12"},
        {"id": 3, "name": "Mucize Doktor", "original_language": "tr", "vote_count": 90, "genre_ids": [16]},
    ])
    assert t.find_original(["Mucize Doktor"], 2020)["id"] == 2
    assert t.find_original(["Mucize Doktor"], 2020, cartoon=True)["id"] == 3
    assert t.find_original(["Başka"], 2020) is None


def test_find_programme_never_takes_a_drama():
    row = {"id": 5, "name": "صاحبة السعادة", "original_language": "ar", "origin_country": ["EG"]}
    assert FakeTmdb([{**row, "genre_ids": [10767]}]).find_programme("صاحبة السعادة", ["EG"])["id"] == 5
    assert FakeTmdb([{**row, "genre_ids": [18, 35]}]).find_programme("صاحبة السعادة", ["EG"]) is None
    assert FakeTmdb([{**row, "genre_ids": [10767]}]).find_programme("صاحبة السعادة", ["JO"]) is None


def test_rated_list_title():
    assert rated_list_title("⭐️ 9.2 ابتسامة جميلة | Love O2O دراما مكتملة") == "ابتسامة جميلة"
    assert rated_list_title("⭐️ 8.5 النيزك، الفراشة والسيف | Meteor Butterfly Sword دراما مكتملة") == "النيزك، الفراشة والسيف"
    assert rated_list_title("مسلسل باب الحارة") == ""


# ---------------------------------------------------------------- dramas on programme channels
def test_drama_list():
    dramas = [f"مسلسل مكتوب الحلقة {n}" for n in range(1, 11)]
    plain = [f"مكتوب الحلقة {n}" for n in range(1, 11)]
    talk = [f"برنامج لقاء الحلقة {n}" for n in range(1, 11)]
    assert is_drama_list("مكتوب", dramas)
    assert not is_drama_list("مكتوب", plain)
    assert is_drama_list("مكتوب", plain, known=True)
    assert not is_drama_list("مكتوب", talk, known=True)
    assert not is_drama_list("برنامج مكتوب", dramas, known=True)
    # Two languages in a title don't make it a drama, and a podcast never is one.
    assert not is_drama_list("فاشن نيوز", [f"فاشن نيوز - الحلقة {n} Fashion News" for n in range(1, 9)])
    assert not is_drama_list("بودكاست نوستالجيا", [f"مسلسل نوستالجيا الحلقة {n}" for n in range(1, 9)])


def test_names_of_lists_with_two_parts_or_two_languages():
    assert rated_list_title("⭐️ 9.7 الجزء الأول والثاني الهمسة الزرقاء | The Blue Whisper دراما مكتملة") == "الهمسة الزرقاء"
    assert extract_series_title("Jazirat Al Kanz Saison 1 جزيرة الكنز الموسم") == "جزيرة الكنز"
    assert extract_series_title("نجم الموسم") == "نجم الموسم"


# ---------------------------------------------------------------- episodes in parts
def test_parse_part_only_after_the_episode():
    assert parse_part("Awled Moufida Saison 01 Episode 01 Partie 03") == 3
    assert parse_part("مسلسل باب الحارة الجزء 2 الحلقة 5") is None


def test_episodes_in_parts_all_kept_in_order():
    rows = [{"v": f"{n}-{p}", "n": n, "pos": 10 * n - p, "p": 0, "title": f"Episode {n:02} Partie {p:02}"}
            for n in (1, 2, 3) for p in (1, 2)]
    rows.append({"v": "4", "n": 4, "pos": 50, "p": 0, "title": "Episode 04"})
    out = _order_episodes(rows)
    assert [r["v"] for r in out] == ["1-1", "1-2", "2-1", "2-2", "3-1", "3-2", "4"]
    assert [r["n"] for r in out] == list(range(1, 8))
    # A few episodes in pieces: kept too, unless they are also there in one piece.
    def some(extra=()):
        rows = [{"v": str(n), "n": n, "pos": n, "p": 0, "title": f"الحلقة {n}"} for n in range(1, 11)]
        rows += [{"v": f"{n}-{p}", "n": n, "pos": 10 * n + p, "p": 0, "title": f"الحلقة {n} الجزء{p}"}
                 for n in (11, 12, 13) for p in (1, 2)]
        return rows + [{"v": f"w{n}", "n": n, "pos": 200 + n, "p": 0, "title": f"الحلقة {n}"} for n in extra]
    assert len(_order_episodes(some())) == 16
    assert len(_order_episodes(some(extra=(11,)))) == 13
    pieces = [{"n": 78, "s": p, "title": f"لالولا الحلقة 78 الجزء {p}"} for p in (2, 4)] + [
        {"n": n, "s": None, "title": f"لالولا الحلقة {n}"} for n in range(1, 20)]
    _parts_are_not_seasons(pieces)
    assert {r["s"] for r in pieces} == {None}
    seasons = [{"n": n, "s": p, "title": f"جواهر الحلقة {n} الجزء {p}"} for n in range(1, 11) for p in (1, 2)]
    _parts_are_not_seasons(seasons)
    assert {r["s"] for r in seasons} == {1, 2}
    assert _split_in_parts([{"v": "a", "n": 1, "pos": 0, "title": "Episode 01"}]) == []


# ---------------------------------------------------------------- weak programmes
def programme(title="كلام", count=2, **more):
    eps = [{"v": f"v{i}", "p": OLD + i * 30 * 86400} for i in range(count)]
    return {"kind": "show", "title": title, "status": "complete", "seasons": [{"episodes": eps}], **more}


def test_weak_programme():
    few = {f"v{i}": 100 for i in range(20)}
    assert is_weak_programme(programme(), few, DAY)
    assert not is_weak_programme(programme(), {"v0": 5}, DAY)   # views not all known yet
    assert not is_weak_programme(programme(), {k: 5000 for k in few}, DAY)
    assert not is_weak_programme(programme(count=12), few, DAY)
    assert not is_weak_programme(programme(poster="p"), few, DAY)
    assert not is_weak_programme(programme() | {"status": "ongoing"}, few, DAY)
    assert not is_weak_programme(programme() | {"kind": "series"}, few, DAY)
    assert is_weak_programme(programme("مؤتمر الشباب", count=12), few, DAY)


# ---------------------------------------------------------------- lengths, idle channels, quota
def test_lengths_of_what_the_app_shows_first():
    f = Fetcher.__new__(Fetcher)
    f.state = {"videos": {"b": [1]}, "playlists": {}, "uploads": {}, "lastPlaylists": [], "lengthsWanted": ["c", "b", "a"]}
    assert f.missing_details()[:2] == ["c", "a"]


def test_idle_reason():
    state = {"playlists": {"p": {"channelId": "C", "title": "مسلسل باب الحارة"}}}
    assert "باب الحارة" in idle_reason("C", state, {"series": [{"title": "باب الحارة"}]})
    assert "1 playlists" in idle_reason("C", state, {"series": []})


def test_ramadan_hours_share_the_quota():
    start = season(DAY)[1]
    at = dt.datetime.combine(start, dt.time(12, 47), dt.timezone.utc)
    st = {"lastFullDay": start.isoformat(), "quota": {"day": start.isoformat(), "used": DAILY_QUOTA - 4000}}
    assert quick_budget(st, at) == 4000 // 20
    # enough is left for the evening
    evening = at + dt.timedelta(hours=9)
    assert quick_budget({**st, "quota": {"day": start.isoformat(), "used": DAILY_QUOTA - 1100}}, evening) == 150


def test_other_cartoons_in_a_list_with_seasons_are_not_its_first_season():
    items = [[f"a{s}{n}", f"فريج - موسم {s} - الحلقة {n} - قصة", n, OLD] for s in (1, 5) for n in range(1, 7)]
    items += [[f"x{n}", f"مايا النحلة {w} | كرتون اطفال", 50 + n, OLD]
              for n, w in enumerate(("والزهرة", "والنملة", "والمطر", "والقمر", "والنهر"))]
    videos = {i[0]: [900, 1, OLD] for i in items}
    out = season_candidates_from_playlist("PL1", {"title": "فريج | كرتون أطفال", "channelId": "c", "items": items}, videos)
    assert [(c["season"], len(c["episodes"])) for c in out if c["title"] == "فريج"] == [(1, 6), (5, 6)]


def test_full_episodes_beat_their_pieces():
    items = [[f"w{n}", f"Hatırla Sevgili {n}. Bölüm", n, OLD] for n in range(1, 21)]
    items += [[f"p{n}{k}", f"تذكر يا عزيزي الحلقة {n} الجزء {k}", 100 + 10 * n + k, OLD] for n in range(9, 18) for k in range(1, 6)]
    videos = {i[0]: [5000 if i[0][0] == "w" else 900, 1, OLD] for i in items}
    out = season_candidates_from_playlist("PL1", {"title": "تذكر يا عزيزي مترجم", "channelId": "c", "items": items}, videos)
    assert [(c["season"], len(c["episodes"]), {e["d"] for e in c["episodes"]}) for c in out] == [(1, 20, {5000})]


def test_a_second_season_called_part_two_stays():
    items = [[f"a{s}{n}", f"مسلسل الدوامة الجزء {s} الحلقة {n}" if s > 1 else f"مسلسل الدوامة الحلقة {n}", 100 * s + n, OLD]
             for s in (1, 2) for n in range(1, 11)]
    videos = {i[0]: [2600, 1, OLD] for i in items}
    out = season_candidates_from_playlist("PL1", {"title": "مسلسل الدوامة", "channelId": "c", "items": items}, videos)
    assert sum(len(c["episodes"]) for c in out) >= 10
