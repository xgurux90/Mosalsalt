import collections
import datetime as dt

from mosalsalat import enrich as en
from mosalsalat.build import _numbers_in, _season_starts
from mosalsalat.curation import internal_gaps
from mosalsalat.quality import check


def _s(id, title, kind="series", n=10, base=2400, channel="UCa", **kw):
    s = {"id": id, "title": title, "kind": kind, "countries": ["EG"], "channelId": channel, "genres": ["drama"], "views": 100,
         "seasons": [{"n": 1, "episodes": [{"n": i, "v": f"{id}{i}", "d": base + i * 37 % 91 * 7} for i in range(1, n + 1)]}]}
    return {**s, **kw}


PEOPLE = en.People(["صلاح قابيل", "سناء جميل", "فؤاد المهندس", "إبراهيم نصر", "عدنان إبراهيم", "يوسف عيد", "تيم حسن"])


def test_origin_from_the_uploads():
    f = en.foreign_origin
    s = _s("a", "حب أعمى")
    assert f(s, {"videos": ["Kara Sevda 1. Bölüm", "Kara Sevda 2. Bölüm"]}) == ["TR"]
    assert f(s, {"lists": ["Savaşçı Full Episodes"]}) == ["TR"]
    assert f(s, {"lists": ["المسلسل الهندي حب أعمى"]}) == ["IN"]
    # A plain Latin "i" is not a Turkish letter
    assert f(s, {"lists": ["Khoya w Mratou série"], "videos": ["Episode 1 Khoya", "Episode 2 Khoya wi"]}) == []
    # The uploads' words win over a namesake; an American namesake of an Arab series says nothing
    assert f(s, {"origin": ["JP"], "lists": ["Delikanlı مسلسل الفتى"]}) == ["TR"]
    assert f(s, {"origin": ["US"]}) == []
    assert f({**s, "audio": "dub"}, {"origin": ["US"]}) == ["US"]
    assert f(s, {"origin": ["EG", "TR"]}) == []


def test_a_foreign_channel_names_the_silent_ones():
    series = [_s(f"t{i}", f"تركي {i}") for i in range(5)] + [_s("d", "مدبلج", channel="UCb", audio="dub")]
    clues = {f"t{i}": {"lists": [f"مسلسل تركي {i} مترجم"]} for i in range(4)}
    en.set_origins(series, clues)
    assert series[4]["countries"] == ["TR"]
    assert series[5]["countries"] == []   # dubbed, from who knows where: not its channel's country


def test_audio():
    assert en.audio_of([], ["حب الحلقة 1 مدبلج", "حب الحلقة 2 مدبلج"]) == "dub"
    assert en.audio_of(["مسلسل حب مترجم"], ["حب 1", "حب 2"]) == "sub"
    assert en.audio_of([], ["Aşk 1. Bölüm", "Aşk 2. Bölüm"]) == "orig"
    assert en.audio_of([], ["باب الحارة الحلقة 1"]) is None


def test_rerun():
    year = lambda t: t
    assert en.is_rerun(2012, [1], [2026], year)
    assert not en.is_rerun(2025, [1], [2026], year)
    assert not en.is_rerun(2006, list(range(1, 15)), [2006, 2020], year)
    assert not en.is_rerun(None, [1], [2026], year)


def test_cast_from_uploads():
    clue = {"lists": ["الضوء الأسود - صلاح قابيل – سناء جميل"], "videos": []}
    assert en.cast_from_uploads("الضوء الأسود", clue, PEOPLE) == ["صلاح قابيل", "سناء جميل"]
    assert en.cast_from_uploads("حب", {"videos": ["حب تيم حسن"] + ["حب"] * 9}, PEOPLE) == []


def test_tidy_titles():
    t = lambda x, kind="series", cast=(): en.tidy_title(x, PEOPLE, cast, kind=kind)
    assert t("الضوء الأسود صلاح قابيل سناء جميل") == "الضوء الأسود"
    assert t("طوق البنات النسخة الأصلية") == "طوق البنات"
    assert t("عائلة ضد عائلة عائلة ضد عائلة") == "عائلة ضد عائلة"
    assert t("كأنه إمبارح Ka2ino Mbare7") == "كأنه إمبارح"
    assert t("آفاق مع د. عدنان إبراهيم", "show", ["عدنان إبراهيم"]) == "آفاق"
    # Left alone
    for title in ("وراك وراك", "أجمل أدوار الفنان الراحل يوسف عيد", "باب الحارة", "Bluey", "صلاح قابيل"):
        assert t(title) == title


def test_names_that_tell_two_works_apart_stay():
    a, b = _s("a", "الكاميرا الخفية مع فؤاد المهندس", "show"), _s("b", "الكاميرا الخفية مع إبراهيم نصر", "show")
    c = _s("c", "ساعة صفا مع فؤاد المهندس", "show")
    assert en.tidy_titles([a, b, c], {}, PEOPLE) == 1
    assert (a["title"], c["title"]) == ("الكاميرا الخفية مع فؤاد المهندس", "ساعة صفا")


def test_story_genres():
    assert en.story_genres(["drama"], "يقع في حب ابنة عدوه", "س", "series") == ["drama", "romance"]
    # "السجن" (prison) isn't "الجن" (the jinn)
    assert "fantasy" not in en.story_genres(["drama"], "يخرج من السجن بعد عشرين سنة", "س", "series")
    assert en.story_genres(["talk"], "يقع في حب", "س", "show") == ["talk"]


def test_programmes():
    assert en.is_not_a_programme(_s("a", "الرئيس السيسي يشهد حفل تخرج", "show"))
    assert not en.is_not_a_programme(_s("a", "ضيف على الهواء", "show"))
    assert not en.is_not_a_programme(_s("a", "صاحبة السعادة", "show"))
    sort = lambda t: en.sort_programme(_s("a", t, "show"), {})
    assert sort("مطبخ العيلة") == "cooking"
    assert sort("صباح الخير يا مصر") == "morning"
    assert sort("من العراق مع زينب صباح") == "talk"
    assert sort("شرح كتاب اعتقاد أهل السنة") == "religious"
    assert sort("مسرحيات زمان") == "theatre"


def _twin(s, id, title, **kw):
    return {**s, "id": id, "title": title,
            "seasons": [{"n": 1, "episodes": [{**e, "v": id + str(e["n"])} for e in s["seasons"][0]["episodes"]]}], **kw}


def test_one_series_under_two_names():
    a = _s("a", "الزوجة الرابعة", tmdbId=1, cast=["مصطفى شعبان"], n=12)
    b = _twin(a, "b", "كازانوفا النساء", tmdbId=None, views=5)
    out = en.merge_twins([a, b], {}, PEOPLE)
    assert [s["id"] for s in out] == ["a"]
    assert out[0]["aka"] == ["كازانوفا النساء"]
    assert out[0]["views"] == 105
    assert out[0]["seasons"][0]["episodes"][0]["a"] == ["b1"]   # a spare copy of the episode


def test_equal_lengths_by_chance_are_not_one_series():
    a = _s("a", "الأول", n=12)
    for e in a["seasons"][0]["episodes"]:
        e["d"] = 2700
    assert len(en.merge_twins([a, _twin(a, "b", "الثاني")], {}, PEOPLE)) == 2


def test_two_known_works_with_the_same_videos():
    a = _s("a", "بخمس أرواح", tmdbId=1, cast=["قصي خولي", "كاريس بشار"], n=12)
    b = _twin(a, "b", "مولانا", tmdbId=2, cast=["تيم حسن", "نور علي"], views=90)
    assert len(en.merge_twins([a, b], {}, PEOPLE)) == 2
    # Far less watched and on another channel: another series under its name
    fake = {**b, "views": 3, "channelId": "UCother"}
    report = []
    out = en.merge_twins([a, fake], {}, PEOPLE, report)
    assert [s["id"] for s in out] == ["a"] and not out[0].get("aka") and "مولانا" in report[-1]


def test_other_names():
    tr = _s("a", "شراب التوت البري", countries=["TR"], aka=["Kızılcık Şerbeti", "kisa bolumler", "شراب التوت البري ج2"])
    eg = _s("b", "أحلام كبيرة", aka=["Ahlam Kabeera", "باب الحارة"])
    en.tidy_aka([tr, eg, _s("c", "باب الحارة")], PEOPLE)
    assert tr["aka"] == ["Kızılcık Şerbeti"]
    assert "aka" not in eg


def test_starts_and_gaps():
    ep = lambda *r: [{"n": n} for n in range(*r)]
    assert _season_starts([{"season": 1, "episodes": ep(1, 28)}, {"season": 2, "episodes": ep(28, 60)}]) == {}
    assert _season_starts([{"season": 5, "episodes": ep(167, 190)}]) == {5: {"first": 167}}
    assert _numbers_in("12-15, 20") == [12, 13, 14, 15, 20]
    assert internal_gaps(list(range(1, 40)) + [48]) == []          # a wrong last number
    assert internal_gaps(list(range(1, 20)) + list(range(25, 41))) == [20, 21, 22, 23, 24]


def test_enrich_as_a_whole():
    show = _s("n", "النشرة الجوية", "show", genres=["talk"])
    news = _s("m", "مؤتمر صحفي لرئيس الوزراء", "show", genres=["talk"], base=900)
    drama = _s("d", "العشق الأسود مترجم", base=5000, audio="sub")
    report = []
    out = en.enrich([show, news, drama], {"d": {"lists": ["Kara Aşk مسلسل العشق الأسود مترجم"], "original": ["Kara Aşk"]}}, [], report)
    d = out[-1]
    assert [s["id"] for s in out if s["kind"] == "series"] == ["d"] and "m" not in {s["id"] for s in out}
    assert (d["title"], d["countries"], d["audio"], d["aka"]) == ("العشق الأسود", ["TR"], "sub", ["Kara Aşk"])


def test_most_watched_without_details_are_reported():
    bare, full = _s("a", "باب", year=2000), _s("b", "شباك", year=2000, poster="p", overview="o")
    p = check({"series": [bare, full]}, 2026)
    assert [(s["id"], n) for s, n in p["Most watched, without details"]] == [("a", "no poster, description, cast")]


def test_the_better_name_of_two():
    a = _s("a", "سكتم بكتم 4", n=12)
    assert en.merge_twins([a, _twin(a, "b", "سكتم بكتم", views=5)], {}, PEOPLE)[0]["title"] == "سكتم بكتم"
    a = _s("a", "الصيني", n=12)
    assert en.merge_twins([a, _twin(a, "b", "إنطلق", views=5)], {}, PEOPLE)[0]["title"] == "إنطلق"


def test_a_copy_brings_its_views_and_its_beginning():
    from mosalsalat.build import merge_duplicate_titles
    big = _s("a", "دلع بنات", n=30, year=2014, views=27, cast=[])
    big["seasons"][0].update(first=3, episodes=big["seasons"][0]["episodes"][2:])
    small = _s("b", "دلع بنات", n=18, year=2014, views=55000, cast=[], poster="p")
    out = merge_duplicate_titles([big, small])
    assert [(s["id"], s["views"], s["poster"]) for s in out] == [("a", 55027, "p")]
    assert len(out[0]["seasons"][0]["episodes"]) == 30 and "first" not in out[0]["seasons"][0]
