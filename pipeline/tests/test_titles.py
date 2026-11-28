import pytest

from mosalsalat.classify import clean_description, country_hints
from mosalsalat.parsing import extract_series_title, is_non_series, split_trailing_season


@pytest.mark.parametrize("raw,expected", [
    ("״صح النوم״ ׀ تيسير فهمي سعيد عبد الغني ׀", "صح النوم"),
    ("لعبة كل بيت ׀ جلال الشرقاوي صابرين محمد الحلو ׀", "لعبة كل بيت"),
    ("مسلسل حب لا يموت على النهار", "حب لا يموت"),
    ("مسلسل راس الغول على النهار - الحلقة 3", "راس الغول"),
    ("مسلسل البيت الكبيرج3 على النهار", "البيت الكبير"),
    ("المسلسل البدوي سمرا", "سمرا"),
    ("المسلسل السوري الهروب الصعب", "الهروب الصعب"),
    ("المسلسل المصري النادر الشبيهان", "الشبيهان"),
    ("مسلسل الإمام المراغي׃ الحلقة 1", "الإمام المراغي"),
    ("مسلسل السراب من", "السراب"),
    ("البيت الكبير مجمع", "البيت الكبير"),
    ("Bab Al Hara | باب الحارة | الحلقة 5", "باب الحارة"),
    ("مسلسل «الندم» الحلقة 4", "الندم"),
    ("مسلسل البدوي", "البدوي"),   # a lone descriptor is kept
    ("المسلسل السوري الرائع حارة المشرقة", "حارة المشرقة"),
    ("مسلسل الاردني | مشوار العمر | الحلقة 1", "مشوار العمر"),
    ('مسلسل خيط حرير " مي عز الدين " الحلقة الأولي | Khayt Harir Series - Episode1', "خيط حرير"),
    ('Awalem Khafeya Series - Ep 01 - | عادل إمام - HD مسلسل عوالم خفية - الحلقة 1 الأولى', "عوالم خفية"),
    ('مسلسل عوالم خفية " عادل إمام " - رمضان 2018', "عوالم خفية"),
    ("مسلسل ( سيد الناس ) البرنس عمرو سعد | الحلقة 1 | رمضان 2025", "سيد الناس"),
    ("مسلسل نصيبي وقسمتك | حدوتة الجاني بعد يومين الحلقة الاولى ج1 | هاني سلامة", "نصيبي وقسمتك"),
])
def test_titles(raw, expected):
    assert extract_series_title(raw) == expected


@pytest.mark.parametrize("title", [
    "مع ليلى عز العرب", "برنامج الدقة في الوقت", "الحياة اليوم محمد مصطفى شردي", "Al Nahar Drama",
    "Egyptian series", "سهرة من البادية", "الساعة 6 الإعلامية عزة مصطفى",
    "مطبخ الحياة", "كورة كل يوم", "محمود ياسين وغادة عبد الرازق في أقوى مشاهد سوق العصر", "مسلسلات",
])
def test_non_series(title):
    assert is_non_series(title)


@pytest.mark.parametrize("title", ["باب الحارة", "ضيعة ضايعة", "إمام العارفين ذو النون المصري", "الدبور"])
def test_real_series(title):
    assert not is_non_series(title)


def test_known_tradeoff_titles_starting_with_ma():
    # Talk shows are named "مع <presenter>"; the rare real series starting with "مع "
    # is dropped too. Add its playlist under `playlists:` in channels.yaml if needed.
    assert is_non_series("مع سبق الإصرار")


def test_trailing_season():
    assert split_trailing_season("بقعة ضوء 3") == ("بقعة ضوء", 3)
    assert split_trailing_season("الدبور") == ("الدبور", None)


def test_country_hints():
    assert country_hints("المسلسل السوري الهروب الصعب") == ["SY"]
    assert country_hints("مسلسل بدوي أردني كامل") == ["JO"]
    assert country_hints("مسلسل الندم") == []


def test_clean_description():
    d = ("تدور أحداث المسلسل في دمشق القديمة حول عائلة تواجه صراعات الحياة اليومية والحب والخيانة.\n"
         "اشترك في القناة ليصلك كل جديد https://youtube.com/x\n#مسلسلات #دراما")
    out = clean_description(d)
    assert out.startswith("تدور أحداث المسلسل") and "http" not in out and "#" not in out
    assert clean_description("اشترك الآن") is None


from mosalsalat.parsing import KIND_CARTOON, KIND_SERIES, KIND_SHOW, classify_kind, show_genre


@pytest.mark.parametrize("title,context,kind", [
    ("باب الحارة", "مسلسل باب الحارة كامل", KIND_SERIES),
    ("الإمام", "مسلسل الإمام الحلقة 1", KIND_SERIES),          # a drama, despite "الإمام"
    ("حديث الصباح والمساء", "", KIND_SERIES),
    ("مع ليلى عز العرب", "", KIND_SHOW),
    ("خواطر الشعراوي", "", KIND_SHOW),
    ("فوازير عمو فؤاد", "", KIND_SHOW),
    ("مطبخ الحياة", "", KIND_SHOW),
    ("كابتن ماجد", "كابتن ماجد الحلقة 1 مدبلج", KIND_CARTOON),
    ("عدنان ولينا", "", KIND_CARTOON),
    ("الحوت الأبيض", "كرتون قديم مدبلج", KIND_CARTOON),
    ("موجز الأخبار", "", None),
    ("أقوى مشاهد سوق العصر", "", None),
])
def test_classify_kind(title, context, kind):
    assert classify_kind(title, context) == kind


def test_default_kind_from_source():
    # a channel / search marked as programmes
    assert classify_kind("صباح الخير يا مصر", "", default=KIND_SHOW) == KIND_SHOW
    assert classify_kind("الحوت الأبيض", "", default=KIND_CARTOON) == KIND_CARTOON


@pytest.mark.parametrize("title,genre", [
    ("خواطر الشعراوي", "religious"), ("فوازير نيللي", "fawazir"), ("مطبخ منال العالم", "cooking"),
    ("برنامج المسابقات نعم صحيح", "competition"), ("كورة كل يوم", "sports"), ("مع عمرو الليثي", "talk"),
    ("افتح يا سمسم", "kidsshow"),
])
def test_show_genre(title, genre):
    assert show_genre(title) == genre


from mosalsalat.parsing import clean_cartoon_title


@pytest.mark.parametrize("raw,expected", [
    ("سالي في رحلة العجائب مدبلج", "سالي في رحلة العجائب"),
    ("سالي في رحلة العجائب مدبلج عربى", "سالي في رحلة العجائب"),
    ("انمي النهر الاحمر", "النهر الاحمر"),
    ("كرتون جولي الزهرة البرية", "جولي الزهرة البرية"),
    ("مغامرات عدنان ولينا", "مغامرات عدنان ولينا"),
    ("كارتون ثمانينات وتسعينات", ""),
    ("كرتون قديمه حلوه", ""),
    ("سبيستون", ""),
    ("فيلم توم وجيري القراصنة والكنز بالعربي", ""),
    ("لعبة عدنان ولينا", ""),
    ("كابتن ماجد كابتن ماجد كابتن ماجد", "كابتن ماجد"),
    ("زينة ونحول حلقات جديده", "زينة ونحول"),
    ("ريمي النسخة الاصلية", "ريمي"),
])

def test_clean_cartoon_title(raw, expected):
    assert clean_cartoon_title(raw) == expected


def test_persian_letters_merge():
    from mosalsalat.parsing import series_key
    assert series_key("هایدی") == series_key("هايدي")


@pytest.mark.parametrize("t", ["عدنان ولينا موسيقى", "تعلم الانجليزية من فيلم", "جزيرة الكنز مراجعة وتلخيص"])
def test_cartoon_side_content_is_skipped(t):
    from mosalsalat.parsing import looks_like_clip
    assert looks_like_clip(t)


def test_cartoon_variants_share_a_key():
    from mosalsalat.parsing import cartoon_key, clean_cartoon_title
    keys = {cartoon_key(clean_cartoon_title(t)) for t in
            ["الكابتن ماجد", "كابتن ماجد", "حلقات الكابتن ماجد", "كابتن ماجد كاامل"]}
    assert len(keys) == 1


@pytest.mark.parametrize("t", ["ا", "إسلامي", "دوبلاج", "ديزني", "مغامرات", "قصص اطفال", "بدون ترجمة", "كرتوني"])
def test_generic_cartoon_titles_dropped(t):
    from mosalsalat.parsing import clean_cartoon_title
    assert clean_cartoon_title(t) == ""
