import datetime as dt

import pytest

from mosalsalat import curation as C
from mosalsalat.build import (_same_production, merge_counted_seasons, quick_budget, wants_full_run, DAILY_QUOTA,
                              QUICK_BUDGET)
from mosalsalat.classify import channel_country
from mosalsalat.parsing import extract_series_title, tidy_title
from mosalsalat.sources import pick_article


# ---------------------------------------------------------------- 1. cleaner titles
@pytest.mark.parametrize("raw,expected", [
    ('حصريااا الحلقة 10 من المسلسل الكوميديا" ابن النادي " بطوله #احمد_فهمي Full HD', "ابن النادي"),
    ('حصريااااا الحلقة 4 من مسلسل" عنبر المـ ـوت " بطولة #منه_شلبي', "عنبر الموت"),
    ("حصريا اقوي المسلسلات الدرامية | شيخ العرب همام بطولة النجم يحيي الفخراني | الحلقة (30)", "شيخ العرب همام"),
    ("المسلسل التركي ورود وذنوب الحلقة 3", "ورود وذنوب"),
    ("حصرياً الحلقة 12 من المسلسل المنتظر | مطعم الحبايب | بطولة أحمد مالك", "مطعم الحبايب"),
    ("نجوم رمضان الكاملة.. رمضان 2026", "نجوم رمضان"),
    ("مسلسل عيلة 7 سبع نجوم الحلقة 2", "عيلة سبع نجوم"),
    ("حكايات إبن الحداد الجزء2 الحلقة 4", "حكايات إبن الحداد"),
    ("مسلسل الغريب و النهر .. تأليف", "الغريب و النهر"),
    ("مسلسل أحلام .. في البوابة الحلقة 1", "أحلام في البوابة"),
    ("فوازير الحلو ما يكملش الحلقة 3", "فوازير الحلو ما يكملش"),
])
def test_cleaner_titles(raw, expected):
    assert extract_series_title(raw) == expected


def test_tidy_title():
    assert tidy_title("1 جزيرة الكنز الموسم") == "جزيرة الكنز"
    assert tidy_title("صباح الخير يا مصر.. ال") == "صباح الخير يا مصر"
    assert tidy_title("نجم الموسم") == "نجم الموسم"          # a programme's real name
    assert tidy_title("الطائر المبكر تركي مترجم") == "الطائر المبكر"


def _cand(variant, n, d=2700, texts=("",), title="حرائر"):
    return {"title": title, "variant": variant, "texts": list(texts),
            "episodes": [{"n": i, "d": d, "title": f"{title} الحلقة {i}"} for i in range(1, n + 1)]}


def test_same_production_by_cast_mentioned_elsewhere():
    a = _cand("أيمن زيدان سلاف فواخرجي محمود نصر", 30)
    b = _cand("شام دراما", 31, texts=["مسلسل حرائر بطولة أيمن زيدان وسلاف فواخرجي"])
    assert _same_production(a, b)


def test_different_tales_stay_apart():
    a = _cand("معروف الإسكافي", 30, title="ألف ليلة وليلة")
    b = _cand("علاء الدين والمصباح السحري", 30, title="ألف ليلة وليلة")
    assert not _same_production(a, b)
    # spelling differences of one label are the same production
    assert _same_production(_cand("عريس ديليفري", 28), _cand("عريس دليفري", 30))


# ---------------------------------------------------------------- 2. counted seasons
def test_counted_seasons_are_one_series():
    def c(title, n):
        return {"key": title.replace(" ", ""), "title": title, "season": 1, "kind": "series",
                "episodes": [{}] * n}
    best = {(x["key"], 1): x for x in [c("عيلة خمس نجوم", 30), c("عيلة ست نجوم", 30), c("عيلة سبع نجوم", 30),
                                       c("ست الحسن", 20), c("مطبخ خمس نجوم", 10)]}
    out = merge_counted_seasons(best, lambda x: len(x["episodes"]))
    assert {k for k in out} == {("عيلةخمسنجوم", 1), ("عيلةخمسنجوم", 2), ("عيلةخمسنجوم", 3), ("ستالحسن", 1),
                                ("مطبخخمسنجوم", 1)}
    assert out[("عيلةخمسنجوم", 3)]["title"] == "عيلة خمس نجوم"


# ---------------------------------------------------------------- 3. Arabic Wikipedia search
def test_pick_article():
    hits = [{"title": "الندم (رواية)", "snippet": "رواية"},
            {"title": "الندم (مسلسل)", "snippet": "مسلسل سوري"}]
    assert pick_article("الندم", hits) == "الندم (مسلسل)"
    assert pick_article("الندم", [{"title": "الندم", "snippet": "مدينة في"}]) is None
    assert pick_article("الندم", [{"title": "الندم (مسلسل 1990)", "snippet": "مسلسل"}], year=2016) is None


# ---------------------------------------------------------------- 4. countries
def test_channel_country():
    assert channel_country("Qatar Television تلفزيون قطر") == "QA"
    assert channel_country("JORDAN TV DRAMA") == "JO"
    assert channel_country("Shoof Drama | شوف دراما") is None


# ---------------------------------------------------------------- 5. quota
def test_missed_full_run_and_quick_budget():
    noon = dt.datetime(2026, 12, 3, 13, 17, tzinfo=dt.timezone.utc)
    assert wants_full_run({}, noon)
    assert not wants_full_run({"lastFullDay": "2026-12-03"}, noon)
    assert not wants_full_run({}, dt.datetime(2026, 12, 3, 9, 20, tzinfo=dt.timezone.utc))
    assert quick_budget({}, noon) == QUICK_BUDGET
    # after the full run, what it left is shared by the quick runs still to come
    st = {"lastFullDay": "2026-12-03", "quota": {"day": "2026-12-03", "used": 5500}}
    assert quick_budget(st, noon) == (DAILY_QUOTA - 5500) // 4
    late = dt.datetime(2026, 12, 4, 2, 17, tzinfo=dt.timezone.utc)
    assert quick_budget(st, late) == DAILY_QUOTA - 5500


# ---------------------------------------------------------------- 6. missing episodes
def test_missing_numbers():
    assert C.missing_numbers(list(range(1, 31)), 30) == []
    assert C.missing_numbers([n for n in range(1, 31) if n not in (12, 13, 14, 15)], 30) == [12, 13, 14, 15]
    assert C.missing_numbers(list(range(1, 46)), 30) is None      # another production
    assert C.missing_numbers([1, 2, 3], 30) is None                # mostly missing: don't trust it
    assert C.ranges([12, 13, 14, 15, 20]) == "12-15, 20"


# ---------------------------------------------------------------- 9/10. corrections
def _catalog():
    def s(sid, title, seasons):
        return {"id": sid, "title": title, "countries": ["JO"], "views": 10, "updatedAt": 1,
                "seasons": [{"n": n, "episodes": [{"v": f"{sid}{n}{i}", "n": i} for i in range(1, 4)]} for n in seasons]}
    return {"series": [s("s0000000001", "عيلة خمس نجوم", [1]), s("s0000000002", "عائلة ست نجوم", [1]),
                       s("s0000000003", "باب الحارة", [1, 2, 3])]}


def test_apply_corrections():
    cat = _catalog()
    corr = C.load_corrections()
    corr["series"] = [{"match": "عيلة خمس نجوم", "countries": ["SY"], "year": 2009}]
    corr["merge"] = [{"into": {"id": "s0000000001"}, "from": [{"match": "عائلة ست نجوم"}]}]
    corr["split"] = [{"match": "باب الحارة", "season": 3, "as": "باب الحارة: الجزء الثالث"}]
    corr["hide_videos"] = ["s000000000331"]
    assert C.apply_corrections(cat, corr) > 0
    by = {s["title"]: s for s in cat["series"]}
    assert by["عيلة خمس نجوم"]["countries"] == ["SY"] and by["عيلة خمس نجوم"]["year"] == 2009
    assert [se["n"] for se in by["عيلة خمس نجوم"]["seasons"]] == [1, 2]
    assert "عائلة ست نجوم" not in by
    assert [se["n"] for se in by["باب الحارة"]["seasons"]] == [1, 2]
    assert by["باب الحارة: الجزء الثالث"]["seasons"][0]["n"] == 1
    assert all(e["v"] != "s000000000331" for se in by["باب الحارة"]["seasons"] for e in se["episodes"])


def test_issue_fix_lines_and_form():
    body = "**Series:** باب الحارة (`s0000000003`)\nfix: title = باب الحارة\nfix: hide_video = https://youtu.be/dQw4w9WgXcQ"
    comments = [{"author_association": "NONE", "body": "fix: year = 1900"},
                {"author_association": "OWNER", "body": "fix: year = 2006"}]
    c = C.parse_issue({"title": "[باب الحارة] info", "body": body}, comments)
    assert c["series"] == [{"id": "s0000000003", "title": "باب الحارة", "year": 2006}]
    assert c["hide_videos"] == ["dQw4w9WgXcQ"]
    form = "### Series\n\ns0000000001\n\n### What is wrong\n\nCountry\n\n### Correct value\n\nSY\n\n### Anything else\n\n_No response_"
    assert C.parse_issue({"title": "[Catalog] ", "body": form})["series"] == [{"id": "s0000000001", "countries": ["SY"]}]
    # nothing understood: nothing to apply (and the issue stays open)
    assert not any(C.parse_issue({"title": "it crashes", "body": "the app crashed"}).values())


# ---------------------------------------------------------------- 11. publish guard
def test_publish_guard():
    old = _catalog()
    assert C.publish_guard(old, old) is None
    assert C.publish_guard(None, old) is None
    fewer = {"series": old["series"][:2]}
    assert "series dropped" in C.publish_guard(old, fewer)


# ---------------------------------------------------------------- 12. needs attention
def test_needs_attention_and_collapsed_notes():
    cat = _catalog()
    cat["series"][2]["seasons"][0]["episodes"] = [{"v": "a", "n": 1}, {"v": "b", "n": 2}, {"v": "c", "n": 5}]
    cat["series"].append({**cat["series"][0], "id": "s0000000009", "title": "عيلة خمس نجومم"})
    lines = "\n".join(C.needs_attention(cat, {"playlists": {}}))
    assert "باب الحارة (`s0000000003`), season 1: missing 3-4" in lines
    assert "عيلة خمس نجوم (`s0000000001`) / عيلة خمس نجومم (`s0000000009`)" in lines
    notes = C.collapse_notes(["- x"] + ["- no TMDB match: a", "- no TMDB match: a", "- no TMDB match: b"])
    assert notes == ["- x", "- no TMDB match: 2 titles (e.g. a، b)"]


def test_internal_gaps():
    from mosalsalat.curation import internal_gaps
    assert internal_gaps([1, 2, 3, 5, 6, 7, 9, 10]) == [4, 8]
    assert internal_gaps(list(range(1, 11))) == []
    assert internal_gaps([1, 2, 3]) is None              # too few to tell
    assert internal_gaps([1, 2, 3, 4, 5, 90]) is None    # most missing: numbering not trusted
