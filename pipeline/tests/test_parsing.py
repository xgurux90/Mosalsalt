import pytest

from mosalsalat.arabic import normalize
from mosalsalat.parsing import (
    extract_series_title,
    looks_like_clip,
    parse_episode_number,
    parse_season_number,
    series_key,
)


@pytest.mark.parametrize(
    "title,expected",
    [
        ("مسلسل باب الحارة الجزء الأول الحلقة 12", 12),
        ("مسلسل الهيبة - الحلقة ١٥ - Al Hayba Episode 15", 15),
        ("الحلقه 3 من مسلسل ضيعة ضايعة", 3),
        ("مسلسل الندم الحلقة الأولى", 1),
        ("مسلسل الندم الحلقة الثانية عشر", 12),
        ("مسلسل الندم الحلقة الحادية والعشرون", 21),
        ("مسلسل الندم الحلقة الثلاثون", 30),
        ("مسلسل الندم الحلقة العاشرة", 10),
        ("Bab Al Hara Episode 7 | باب الحارة", 7),
        ("Al Hayba S02E05", 5),
        ("مسلسل جلسات نسائية ح 9", 9),
        ("مسلسل جلسات نسائية ح9 HD", 9),
        ("مسلسل الخربة الحلقة الأخيرة", -1),
        ("مسلسل الخربة - برومو", None),
    ],
)
def test_episode_numbers(title, expected):
    assert parse_episode_number(title) == expected


@pytest.mark.parametrize(
    "title,expected",
    [
        ("مسلسل باب الحارة الجزء الأول الحلقة 12", 1),
        ("مسلسل باب الحارة الجزء الثاني الحلقة 2", 2),
        ("مسلسل الهيبة الموسم 3 الحلقة 1", 3),
        ("Al Hayba Season 2 Episode 1", 2),
        ("Al Hayba S02E05", 2),
        ("مسلسل ضيعة ضايعة ج2 ح5", 2),
        ("مسلسل ضيعة ضايعة الحلقة 5", None),
    ],
)
def test_season_numbers(title, expected):
    assert parse_season_number(title) == expected


@pytest.mark.parametrize(
    "title,expected",
    [
        ("مسلسل باب الحارة الجزء الأول الحلقة 12", "باب الحارة"),
        ("مسلسل الهيبة - الحلقة ١٥ - Al Hayba Episode 15", "الهيبة"),
        ("Bab Al Hara | باب الحارة | الحلقة 5", "باب الحارة"),
        ("الحلقة 3 من مسلسل ضيعة ضايعة", "ضيعة ضايعة"),
        ("مسلسل ضيعة ضايعة كامل HD", "ضيعة ضايعة"),
        ("مسلسل العراب - نادي الشرق الحلقة 4 | بطولة جمال سليمان", "العراب نادي الشرق"),
        ("مسلسل الندم 2016 جميع الحلقات", "الندم"),
        ("الحلقة 1 | أم هارون", "أم هارون"),
    ],
)
def test_series_titles(title, expected):
    assert extract_series_title(title) == expected


def test_series_key_merges_spelling_variants():
    assert series_key("باب الحارة") == series_key("باب الحاره")
    assert series_key("مسلسل أم هارون") == series_key("ام هارون")


def test_normalize():
    assert normalize("الحَلَقة  الأُولى!") == "الحلقه الاولي"
    assert normalize("١٢٣") == "123"


def test_clip_detection():
    assert looks_like_clip("برومو مسلسل الهيبة")
    assert looks_like_clip("Al Hayba Official Trailer")
    assert not looks_like_clip("مسلسل الهيبة الحلقة 1")


def test_more_episode_number_styles():
    from mosalsalat.parsing import parse_episode_number as p
    assert p("Paramparça Dizisi - Paramparça 24. Bölüm İzle") == 24
    assert p("الدالتون بالعربية The Daltons (E71-S1) شفرة مورس") == 71
    assert p("114 هوَس مايا الحلقة") == 114
    assert p("Mosalsal Otroq Babi - 8 انت اطرق بابى - الحلقة (Arabic Dubbed)") == 8
    assert p("وادي الذئاب الجزء [10] - الحلقتان [1 + 2] مترجمة للعربية") == 1
    assert p("مسلسل لعبة القدر : 4 الأخيرة") == 4
    assert p("مسلسل باب الحارة الجزء 2 الحلقة") is None


def test_compilations_and_clips():
    from mosalsalat.parsing import is_compilation, is_strong_clip
    for t in ["الحلقة 626 والحلقة 627 مع بعض", "مسلسل خط الرجعة الحلقة 4+5", "تجميعة مسلسل حريم طارق - الحلقات من 1 إلى 10",
              "المسلسل الإذاعي الأم ׀ نسخة مجمعة", "مجمع حلقات من 11 إلى 15", "Postman Pat | 1 HOUR COMPILATION",
              "ملخص عنبر الموت من الحلقة 1 لـ 7", "🐑 Episodes 21-22 🐑 Shaun the Sheep", "أفضل حلقات شباب البومب"]:
        assert is_compilation(t), t
    for t in ["مسلسل الندم الحلقة 12 كاملة HD", "مسلسل الولادة من الخاصرة 2 ساعات الجمر ـ الحلقة 4", "الحلقة 12 - 2026",
              "مسلسل طايع - الحلقة 1 الأولى HD | Taye3 - Episode 01", "مراتي في ورطة 2 حلقات كاملة", "مسلسل مدبلج الحلقة 3"]:
        assert not is_compilation(t), t
    for t in ["مسلسل أسميتها جودان 2 - الحلقة 89 - أقوى مشهد", "برومو الحلقة 4 من مسلسل حدوتة حب", "Revenge 4x20 Promo",
              "كواليس الحلقة 29", "Le BOY - أفضل لقطات سيتكوم البوي"]:
        assert is_strong_clip(t), t
    for t in ["مسلسل كواليس المدينة - الحلقة 10", "مسلسل بعاد السنين | لقاء الخميسي | الحلقة 12"]:
        assert not is_strong_clip(t), t


def test_english_cartoon_titles():
    from mosalsalat.parsing import clean_english_cartoon_title as c
    assert c("PAW Patrol | Full Episodes | Cartoons for Kids") == "PAW Patrol"
    assert c("Mr Bean Animated Series") == "Mr Bean"
    assert c("Cartoons for Kids") == ""
    assert c("Nursery Rhymes") == ""
    assert c("كابتن ماجد") == ""
    assert c("Shrek - Full Movie") == ""
