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


def test_air_dates_and_years_are_not_episode_numbers():
    from mosalsalat.parsing import looks_dated, parse_trailing_number
    assert looks_dated("إيقاعات صيفية ليوم 12 - 07 - 2023")
    assert looks_dated("هاديك حياتي : الجمعة 15 ماي 2026")
    assert looks_dated("إلا خمسة - الحلقة الكاملة - 7 أغسطس 2026")
    assert not looks_dated("مسلسل الندم الحلقة 5")
    assert parse_trailing_number("إيقاعات صيفية ليوم 12 - 07 - 2023") is None
    assert parse_trailing_number("برنامج 2023") is None
    assert parse_trailing_number("باب الحارة 12") == 12


def test_number_in_the_series_name():
    from mosalsalat.parsing import episode_number
    assert episode_number("100 سؤال - حلقة ممتعة مع قيصر السينما", "100 سؤال") is None
    assert episode_number("مسلسل 7 أرواح الحلقة 7", "7 أرواح") == 7
    assert episode_number("مسلسل 7 أرواح الحلقة 3", "7 أرواح") == 3


def test_half_of_an_episode_is_not_a_season():
    from mosalsalat.parsing import parse_season_number
    assert parse_season_number("الجزء الثانى من الحلقة الثانية من مسلسل سيلا الجزء الاول") == 1
    assert parse_season_number("مسلسل سيلا الجزء الثاني الحلقة 84") == 2


def test_generic_names_and_leftover_words():
    from mosalsalat.parsing import extract_series_title, is_generic_name
    assert is_generic_name("الأولى") and is_generic_name("الخامسة") and is_generic_name("الرومانسي")
    assert not is_generic_name("الشك") and not is_generic_name("سيلا")
    assert extract_series_title("إلا خمسة حلقات أغسطس") == "إلا خمسة"
    assert extract_series_title("ديدي ودوللي حلقات") == "ديدي ودوللي"
    assert extract_series_title("برنامج 30 دقيقة ليوم 17- 01- 2026") == "برنامج 30 دقيقة"
    assert extract_series_title("مسلسل الهيبةج2 الحلقة 3") == "الهيبة"


def test_programme_word_is_not_the_name():
    from mosalsalat.parsing import classify_kind, is_generic_name
    # The name is what follows "برنامج", quoted or not.
    assert extract_series_title('حصرياااا الحلقة 18 من برنامج " رامز ايلون مصر " #رامز_جلال') == "رامز ايلون مصر"
    assert extract_series_title('حلقة جديدة من برنامج "نبض الحياة" | حلقة كاملة') == "نبض الحياة"
    assert extract_series_title("حلقات برنامج رامز ايلون مصر") == "رامز ايلون مصر"
    assert extract_series_title('حلقات برنامج "أسوياء" - مصطفى حسني - 2024') == "أسوياء"
    assert extract_series_title("برنامج") == ""
    # A programme named "برنامج …" keeps its name.
    assert extract_series_title("برنامج 30 دقيقة الحلقة 4") == "برنامج 30 دقيقة"
    # Names of mixed lists are not names.
    for name in ("منوعات", "برنامج", "برامج", "مختارات", "حلقات"):
        assert is_generic_name(name), name
    assert not is_generic_name("نبض الحياة")
    # ... but such lists still hold programmes: "برامج رمضان 2021" is not thrown away.
    assert classify_kind("برامج", "برامج رمضان 2021") is not None
    # Whatever a playlist calls "برنامج" is a programme, even when the name leaves the word out.
    assert classify_kind("100 سؤال", "حلقات برنامج 100 سؤال - راغد شلهوب") == "show"
    assert classify_kind("توب شيف", "توب شيف - الموسم التاسع") == "show"


def test_compound_ordinals_are_not_names():
    from mosalsalat.parsing import is_generic_name
    for t in ["الثانية والعشرون", "الحادية و الثلاثون", "التاسعة", "الحادي عشر", "الخامسة عشرة"]:
        assert is_generic_name(t), t
    for t in ["باب الحارة الاول", "عشرون عاما", "الزوجة الثانية"]:
        assert not is_generic_name(t), t


def test_ordinal_suffix_is_a_season():
    from mosalsalat.parsing import split_ordinal_suffix
    assert split_ordinal_suffix("باب الحارة الأول") == ("باب الحارة", 1)
    assert split_ordinal_suffix("كان ياما كان الرابع") == ("كان ياما كان", 4)
    assert split_ordinal_suffix("يوميات مدير عام الحادي عشر") == ("يوميات مدير عام", 11)
    for t in ["الزوجة الثانية", "فرصة ثانية", "البهجة ثاني", "الاول", "الحادي عشر"]:
        assert split_ordinal_suffix(t) == (t, None), t


def test_dubbed_series_hints():
    from mosalsalat.parsing import looks_dubbed
    for t in ["قيامة أرطغرل الجزء الثاني /مدبلج للعربية", "Paramparça Dizisi 2014-2016", "المسلسل التركى يونس إمرى",
              "أليف دوبلاج عربي", "مسلسلات كورية (اميرتي انتِ)"]:
        assert looks_dubbed(t), t
    for t in ["مسلسل الليالي البيض", "اشتركي في القناة", "مسلسل المهندس", "مسلسل باب الحارة الجزء 1"]:
        assert not looks_dubbed(t), t


def test_english_cleanup_helpers():
    from mosalsalat.parsing import (clean_english_cartoon_title, english_key, is_foreign_language,
                                    is_not_english_cartoon, looks_dated_english)
    assert english_key("Zig & Sharko") == english_key("Zig and Sharko")
    assert english_key("The Octonauts") == english_key("Octonauts")
    assert english_key("LEGO Ninjago") != english_key("Ninjago")
    assert english_key("Zig & Sharko Item") == english_key("Zig and Sharko")
    for t in ["Oggy und die Kakerlaken - Ganze Folge", "LEGO Ninjago I segreti dello Spinjitzu proibito",
              "LEGO City FĂRĂ LIMITE", "レゴ フレンズ", "Pokemon episode 1 in hindi"]:
        assert is_foreign_language(t), t
    for t in ["PAW Patrol Season 1 Episode 5", "Pokémon Journeys", "Oggy - visit youtube.com"]:
        assert not is_foreign_language(t), t
    assert is_not_english_cartoon("Power Rangers Samurai Episode 3")
    assert is_not_english_cartoon("Classic Mr Bean | Full Episodes")
    assert not is_not_english_cartoon("Mr Bean The Animated Series")
    assert looks_dated_english("Baal Veer - Full Episode | 24th August, 2020")
    for t in ["Marvel", "Disney", "Recently Added", "TCC Presents", "TV3 Zealand Kids"]:
        assert clean_english_cartoon_title(t) == "", t
