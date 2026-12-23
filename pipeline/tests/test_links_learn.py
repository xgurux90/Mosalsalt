"""Genres learned from known titles, linked parts, one spelling per person, false uploads,
label-only names, facts lines, gaps in the report."""
import datetime as dt

from mosalsalat.build import false_uploads, is_resting
from mosalsalat.curation import gap_lines
from mosalsalat.enrich import drop_boilerplate, fact_line, fill_audio, is_not_a_programme, series_among_programmes, sort_programme, two_works
from mosalsalat.images import FRAMES, Pictures, same_recording
from mosalsalat.learn import learn_genres
from mosalsalat.links import link_related, one_spelling
from mosalsalat.parsing import extract_series_title, is_generic_name


def show(id, title, kind="series", **kw):
    return {"id": id, "title": title, "kind": kind, "genres": ["drama"], "countries": ["SY"], "cast": [], "directors": [],
            "channelId": "ch", "seasons": [{"n": 1, "episodes": [{"v": f"{id}-{i}", "n": i, "d": 2000 + 7 * i} for i in range(1, 11)]}], **kw}


def test_genres_learned_only_where_sure():
    known = [(show(f"c{i}", f"أ {i}", genres=["drama", "comedy"], cast=["ممثل أ", "ممثل ب"]), {}) for i in range(30)] + \
            [(show(f"h{i}", f"ب {i}", genres=["drama", "history"], cast=["ممثل ج"]), {}) for i in range(30)]
    unknown = [(show("x", "شي جديد", cast=["ممثل أ", "ممثل ب"]), {}), (show("y", "شي آخر", cast=["لا أحد"]), {})]
    told = learn_genres(known + unknown, lambda s: s["genres"] == ["drama"])
    assert told[60] == ["comedy"] and 61 not in told


def test_parts_are_linked_by_name_and_cast():
    a = show("a", "المداح أسطورة العشق", cast=["حمادة هلال", "هبة مجدي", "خالد سرحان"], year=2023)
    b = show("b", "المداح أسطورة الوادي", cast=["حمادة هلال", "هبة مجدى"], year=2022)
    c = show("c", "المداح أسطورة البحر", cast=["غيره", "وغيره"])
    t, l = show("t", "ابنة السفير", countries=["TR"]), show("l", "ليل", countries=["LB"])   # names.yaml: a remake
    assert link_related([a, b, c, t, l]) == 4
    assert a["related"] == ["b"] and b["related"] == ["a"] and "related" not in c and l["related"] == ["t"]


def test_one_word_alike_is_not_a_part():
    a = show("a", "نهاية اللعبة", cast=["أ ب", "ج د", "ه و", "ز ح"])
    b = show("b", "نهاية رجل شجاع", cast=["أ ب", "ج د", "ك ل", "م ن"])
    assert link_related([a, b]) == 0


def test_one_spelling_per_person():
    a, b, c = show("a", "x", cast=["منى واصف"]), show("b", "y", cast=["مني واصف", "#منى_واصف"]), show("c", "z", cast=["منى واصف"])
    photos = {"مني واصف": "p"}
    assert one_spelling([a, b, c], photos) == 1
    assert b["cast"] == ["منى واصف"] and photos == {"منى واصف": "p"}


def candidate(channel, key, lengths, title=None):
    return {"channelId": channel, "key": key, "season": 1, "kind": "series", "title": title or key,
            "episodes": [{"v": f"{channel}{key}{n}", "n": n, "d": d} for n, d in enumerate(lengths, 1)]}


def test_one_recording_under_two_known_names():
    real, other = [2000, 2100, 2210, 2333, 2401], [1500, 1601, 1722, 1845, 1901]
    fake = candidate("bad", "لوبي الغرام", real)
    lists = [candidate("bad", "مولانا", real), fake, candidate("good", "لوبي الغرام", other), candidate("tv", "مولانا", real)]
    known = {"لوبي الغرام": {("t", 1)}, "مولانا": {("t", 2)}}
    stay, told = false_uploads(lists, known, {})
    assert fake not in stay and len(stay) == 3 and told == ["لوبي الغرام (مولانا)"]
    # one work an outside source knows under both names: nothing false about it
    assert false_uploads(lists, {k: {("t", 1)} for k in known}, {})[1] == []


def test_same_opening_clip_is_not_the_same_series():
    a, b, c = show("a", "فهد البطل"), show("b", "عالم تاني"), show("c", "نسخة")
    for i, e in enumerate(b["seasons"][0]["episodes"]):
        e["d"] += 0 if i < 2 else 37 * i
    for e in c["seasons"][0]["episodes"]:
        e["d"] += 9   # the same episodes with another channel's opening
    assert not same_recording(a, b) and same_recording(a, c)


def test_two_entries_with_mostly_other_casts_are_two_works():
    a = {"title": "أ", "tmdbId": 1, "cast": ["ممثل واحد", "ممثل اثنان", "ممثل ثلاثة", "ممثل أربعة"]}
    b = {"title": "ب", "tmdbId": 2, "cast": ["ممثل واحد", "ممثل خمسة", "ممثل ستة", "ممثل سبعة"]}
    assert two_works(a, b)


def test_labels_are_not_names():
    assert is_generic_name("الدراما الرومانسية العائلية") and is_generic_name("دوبلاج عربي")
    assert not is_generic_name("حب في الظلام")
    assert extract_series_title('المسلسل الرومانسي الصيني "ما وراء الغيوم" الحلقة 3') == "ما وراء الغيوم"


def test_audio_from_the_channels_other_series():
    others = [show(f"k{i}", f"م{i}", countries=["CN"], audio="sub") for i in range(6)]
    silent, arab = show("s", "صامت", countries=["CN"]), show("e", "مصري", countries=["EG"])
    zee = show("z", "هندي", countries=["IN"], channelId="UCe03OwhgThuZX3l90gGHz6A")
    assert fill_audio(others + [silent, arab, zee], {}) == 2
    assert silent["audio"] == "sub" and zee["audio"] == "dub" and "audio" not in arab


def test_channel_talk_is_not_a_description():
    talk = [show(f"p{i}", f"برنامج {i}", kind="show", overview="الشروق تي في هي قناة تلفزيونية خاصة تابعة لمؤسسة") for i in range(3)]
    real = show("r", "مسلسل", overview="تدور الأحداث حول عائلة تسكن حارة قديمة")
    assert drop_boilerplate(talk + [real]) == 3
    assert talk[0]["overview"] is None and real["overview"]


def test_fact_line_says_only_what_is_known():
    s = show("a", "x", countries=["TR"], audio="dub", year=2019, cast=["أ", "ب", "ج", "د"], genres=["drama", "romance"])
    assert fact_line(s) == "مسلسل رومانسي تركي مدبلج إلى العربية من عام 2019، بطولة أ وب وج."
    assert "2019" not in fact_line(s, year_known=False)
    assert fact_line(show("p", "y", kind="show", genres=["cooking"]), "قناة رؤيا") == "برنامج طبخ سوري، على قناة رؤيا."
    assert fact_line(show("q", "z", countries=[])) is None


def test_programmes():
    assert sort_programme(show("a", "المجهر", kind="show", overview="برنامج تلفزيوني حواري يستضيف نجوما"), {}) == "talk"
    assert is_not_a_programme(show("b", "مداولات مجلس الشورى", kind="show"))
    assert not is_not_a_programme(show("e", "البرلمان و الناس", kind="show"))
    drama = show("c", "هاذي اخرتها", kind="show", genres=["talk"])
    talk = show("d", "حكايات", kind="show", genres=["talk"])
    clues = {"c": {"videos": [f"مسلسل هاذي اخرتها الحلقة {i}" for i in range(6)]}, "d": {"videos": [f"برنامج حكايات {i}" for i in range(6)]}}
    assert series_among_programmes([drama, talk], clues) == ["هاذي اخرتها"]
    assert drama["kind"] == "series" and talk["kind"] == "show"


def test_best_poster_frame_among_episodes():
    s = show("a", "x")
    pics = Pictures({}, limit=0)
    assert pics.poster_frame(s) is None
    pics.mem["poster"].update({f"a-{n}/{f}": n for n in (1, 3, 6) for f in FRAMES})
    assert "/a-6/" in pics.poster_frame(s)


def test_gaps_in_the_report_and_resting_channels():
    s = show("a", "x")
    s["seasons"][0].update(missing="3-4", first=2)
    state = {"gapHistory": {"2026-12-22": {"gaps": 3, "partway": 1, "nofirst": 0}}}
    line, = gap_lines([s], state, dt.date(2026, 12, 23), keep=True)
    assert "missing episodes 1 (-2)" in line and "partway 1," in line
    assert state["gapHistory"]["2026-12-23"]["gaps"] == 1
    idle = {"channelCheckedAt": {"c": "2026-12-01", "d": "2026-12-01"}, "channelYield": {"c": 0, "d": 4}}
    today = dt.date(2026, 12, 23)
    assert is_resting(idle, "c", today) and not is_resting(idle, "d", today) and not is_resting(idle, "new", today)
    assert not is_resting(idle, "c", dt.date(2027, 3, 1))
