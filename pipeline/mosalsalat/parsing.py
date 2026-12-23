"""Parsing of YouTube titles: episode numbers, seasons and series names."""
from __future__ import annotations

import difflib
import re
from dataclasses import dataclass

from .arabic import _TASHKEEL, normalize, to_western_digits, has_arabic

# ---------------------------------------------------------------------------
# Arabic ordinal words (in *normalized* form: ة→ه, ى→ي, أإآ→ا, no "ال")
# ---------------------------------------------------------------------------
_UNITS = {
    "اولي": 1, "اول": 1, "حاديه": 1, "حادي": 1, "واحده": 1, "واحد": 1,
    "ثانيه": 2, "ثاني": 2, "ثالثه": 3, "ثالث": 3, "رابعه": 4, "رابع": 4,
    "خامسه": 5, "خامس": 5, "سادسه": 6, "سادس": 6, "سابعه": 7, "سابع": 7,
    "ثامنه": 8, "ثامن": 8, "تاسعه": 9, "تاسع": 9,
}
_TEN = {"عاشره": 10, "عاشر": 10}
_TENS = {
    "عشرون": 20, "عشرين": 20, "ثلاثون": 30, "ثلاثين": 30, "اربعون": 40, "اربعين": 40,
    "خمسون": 50, "خمسين": 50, "ستون": 60, "ستين": 60, "سبعون": 70, "سبعين": 70,
    "ثمانون": 80, "ثمانين": 80, "تسعون": 90, "تسعين": 90,
}
_TEEN_SUFFIX = {"عشر", "عشره"}
_LAST_WORDS = {"اخيره", "الاخيره", "ختام", "الختاميه", "ختاميه"}


def _strip_al(word: str) -> str:
    if word.startswith("وال"):
        word = word[3:]
    elif word.startswith("ال"):
        word = word[2:]
    elif word.startswith("و") and word[1:] in _TENS:
        word = word[1:]
    return word


def parse_ordinal(words: list[str]) -> int | None:
    """Parse an Arabic ordinal from a list of normalized words."""
    if not words:
        return None
    w0 = _strip_al(words[0])
    if w0 in _TEN:
        return 10
    if w0 in _TENS:
        return _TENS[w0]
    if w0 in _UNITS:
        unit = _UNITS[w0]
        if len(words) > 1:
            w1 = _strip_al(words[1])
            if w1 in _TEEN_SUFFIX:
                return 10 + unit
            if w1 in _TENS:
                return _TENS[w1] + unit
            # "الحادية و العشرون" (separate و)
            if w1 == "و" and len(words) > 2 and _strip_al(words[2]) in _TENS:
                return _TENS[_strip_al(words[2])] + unit
        return unit
    return None


_NUM = r"(\d{1,4})"
_EP_MARKERS_AR = r"(?:الحلقه|حلقه|الحلقات)"
_RE_EP_AR_NUM = re.compile(_EP_MARKERS_AR + r"\s*(?:رقم\s*)?[#:.\-]?\s*" + _NUM)
_RE_EP_AR_WORDS = re.compile(_EP_MARKERS_AR + r"\s+((?:\S+\s*){1,3})")
_RE_EP_HA = re.compile(r"(?:^|\s)ح\s*[.:\-]?\s*" + _NUM + r"(?!\d)")
_RE_EP_LATIN = re.compile(r"\b(?:episode|episodio|capitulo|ep|eps|epi)\s*[.#:\-]?\s*" + _NUM + r"(?!\d)")
_RE_SXXEXX = re.compile(r"\bs\s*(\d{1,2})\s*e\s*(\d{1,4})\b")
_RE_NUM_FIRST_AR = re.compile(_NUM + r"\s*" + _EP_MARKERS_AR)
_RE_LAST_AR = re.compile(_EP_MARKERS_AR + r"\s+(?:ال)?(?:اخيره|ختاميه)")
_RE_TRAILING_NUM = re.compile(r"(?:^|\s)" + _NUM + r"\s*$")
# Turkish uploads: "Paramparça 24. Bölüm"
_RE_EP_TR = re.compile(r"(?<!\d)" + _NUM + r"\s*\.?\s*b[oö]l[uü]m")
# "(E71-S1)"
_RE_EP_E_S = re.compile(r"\be\s*" + _NUM + r"\s*[-_ ]\s*s\s*\d{1,2}\b")
# "الحلقتان [1 + 2]": two episodes in one video (numbered by the first)
_RE_EP_TWO_AR = re.compile(r"(?:الحلقتان|حلقتان|الحلقتين|حلقتين)\s*[\[(]?\s*" + _NUM)
# "لعبة القدر : 4 الأخيرة" -> 4 (the number of the last episode)
_RE_NUM_LAST_AR = re.compile(r"(?<!\d)" + _NUM + r"\s*[-–]?\s*(?:و\s*)?(?:ال)?اخيره\b")
# The word "episode" without a number next to it, and one number elsewhere:
# "114 هوس مايا الحلقة", "Otroq Babi - 8 انت اطرق بابى - الحلقة"
_RE_EP_WORD_ONLY = re.compile(r"(?:^|\s)(?:ال)?حلقه(?:\s|$)")
_RE_LONE_NUM = re.compile(r"(?<![\d.])(\d{1,3})(?![\d.])")
_RE_SEASON_BEFORE = re.compile(r"(?:الجزء|الموسم|جزء|موسم|ج|season|part|s)\s*[\[(]?\s*$")


def parse_episode_number(title: str) -> int | None:
    """Return the episode number found in ``title`` or ``None``.

    The special value ``-1`` means "the last episode" (الحلقة الأخيرة).
    """
    t = normalize(title)
    if not t:
        return None
    m = _RE_SXXEXX.search(t)
    if m:
        return int(m.group(2))
    m = _RE_EP_AR_NUM.search(t)
    if m:
        return int(m.group(1))
    if _RE_LAST_AR.search(t):
        return -1
    m = _RE_EP_AR_WORDS.search(t)
    if m:
        n = parse_ordinal(m.group(1).split())
        if n:
            return n
    m = _RE_EP_LATIN.search(t)
    if m:
        return int(m.group(1))
    m = _RE_EP_HA.search(t)
    if m:
        return int(m.group(1))
    m = _RE_NUM_FIRST_AR.search(t)
    if m and not _RE_SEASON_BEFORE.search(t[:m.start()]):   # not "الجزء 2 الحلقة"
        return int(m.group(1))
    m = _RE_EP_TWO_AR.search(t)
    if m:
        return int(m.group(1))
    m = _RE_EP_TR.search(t)
    if m:
        return int(m.group(1))
    m = _RE_EP_E_S.search(t)
    if m:
        return int(m.group(1))
    m = _RE_NUM_LAST_AR.search(t)
    if m:
        return int(m.group(1))
    if _RE_EP_WORD_ONLY.search(t):
        # Numbers that aren't a season ("الجزء 2") or a year: exactly one must be left.
        nums = [m for m in _RE_LONE_NUM.finditer(t) if not _RE_SEASON_BEFORE.search(t[:m.start()])]
        if len(nums) == 1 and int(nums[0].group(1)) > 0:
            return int(nums[0].group(1))
    return None


def parse_trailing_number(title: str) -> int | None:
    """Fallback for titles like "باب الحارة 12" (not a year: "إيقاعات صيفية 12-07-2023")."""
    if looks_dated(title):
        return None
    m = _RE_TRAILING_NUM.search(normalize(title))
    return int(m.group(1)) if m and not 1900 <= int(m.group(1)) <= 2099 else None


# Air dates in (normalized) titles: "08 05 2023", "2023 05 08", "ليوم ...", "الجمعه 15 ماي 2026",
# "7 اغسطس 2026": a programme's episodes, named by the day they aired.
_MONTHS = (r"(?:يناير|فبراير|مارس|ابريل|مايو|ماي|يونيو|يونيه|يوليو|يوليوز|اغسطس|غشت|سبتمبر|اكتوبر|نوفمبر|ديسمبر|"
           r"جانفي|فيفري|افريل|جوان|جويليه|اوت|كانون|شباط|اذار|نيسان|ايار|حزيران|تموز|اب|ايلول|تشرين)")
_WEEKDAYS = r"(?:السبت|الاحد|الاثنين|الثلاثاء|الاربعاء|الخميس|الجمعه)"
_RE_DATED = re.compile(
    r"(?<!\d)\d{1,2} \d{1,2} (?:19|20)\d{2}(?!\d)|(?<!\d)(?:19|20)\d{2} \d{1,2} \d{1,2}(?!\d)|(?:^|\s)ليوم(?:\s|$)|"
    + r"(?<!\d)\d{1,2} " + _MONTHS + r"(?:\s|$)|" + _WEEKDAYS + r" \d{1,2}(?:\s|$)"
)


def looks_dated(title: str) -> bool:
    """The title names an air date: a programme's episode, not a numbered drama episode."""
    return bool(_RE_DATED.search(normalize(title)))


def episode_number(title: str, name: str | None) -> int | None:
    """parse_episode_number, not taking a number in the series' own name for the episode:
    "100 سؤال - حلقة مع ..." has no episode number; "مسلسل 7 أرواح الحلقة 3" is 3."""
    n = parse_episode_number(title)
    if n is None or n < 0 or not name or str(n) not in normalize(name).split():
        return n
    t = normalize(title).replace(normalize(name), " ", 1)
    return parse_episode_number(t)


_SEASON_AR = r"(?:الجزء|جزء|الموسم|موسم)"
_RE_SEASON_AR_NUM = re.compile(_SEASON_AR + r"\s*(?:رقم\s*)?" + _NUM)
_RE_SEASON_AR_WORDS = re.compile(_SEASON_AR + r"\s+((?:\S+\s*){1,2})")
_RE_SEASON_JIM = re.compile(r"(?:^|\s)ج\s*" + _NUM + r"(?!\d)")
_RE_SEASON_LATIN = re.compile(r"\b(?:season|saison|part|s)\s*[.\-]?\s*(\d{1,2})(?!\d)")


_RE_HALF_EPISODE = re.compile(r"(?:الجزء|جزء)\s+\S+(?:\s+\S+)?\s+من\s+(?:ال)?حلقه")


def parse_season_number(title: str) -> int | None:
    t = _RE_HALF_EPISODE.sub(" ", normalize(title))
    m = _RE_SXXEXX.search(t)
    if m:
        return int(m.group(1))
    m = _RE_SEASON_AR_NUM.search(t)
    if m:
        return int(m.group(1))
    m = _RE_SEASON_AR_WORDS.search(t)
    if m:
        n = parse_ordinal(m.group(1).split())
        if n:
            return n
    m = _RE_SEASON_JIM.search(t)
    if m:
        return int(m.group(1))
    m = _RE_SEASON_LATIN.search(t)
    if m:
        return int(m.group(1))
    return None


# ---------------------------------------------------------------------------
# Series title extraction (keeps the original Arabic spelling)
# ---------------------------------------------------------------------------
_A = "[اأإآٱ]"
_H = "[ةه]"
_Y = "[يى]"
_ORDINAL_WORD = r"(?:ال)?\S+"
_SEPARATORS = re.compile(r"\s*[|｜•·–—:«»\"“”()\[\]{}\-_/\\#،,]+\s*")
_EP_MARKER_ORIG = re.compile(
    rf"(?:{_A}لحلق{_H}|حلق{_H}|{_A}لحلقات|\bح\s*\d|\bepisode\b|\bep\s*\.?\s*\d|\bs\d{{1,2}}\s*e\d)",
    re.IGNORECASE,
)
_SEASON_PHRASE = re.compile(
    rf"(?:{_A}لجزء|جزء|{_A}لموسم|موسم)(?:\s*(?:رقم\s*)?\d+|\s+(?:رقم\s+)?{_ORDINAL_WORD}(?:\s+عشر{_H}?)?)"
    rf"|(?:^|\s)ج\s*\d+(?!\d)|\b(?:season|saison)\s*\d+|\bpart\s*\d+|\bs\d{{1,2}}\b",
    re.IGNORECASE,
)
_NOISE = re.compile(
    rf"\b(?:hd|fhd|uhd|4k|1080p|720p|full|official|exclusive)\b"
    rf"|{_A}قو[ىي]\s+(?:{_A}ل)?مسلسل{_A}ت(?:\s+{_A}ل\S+{_H})?"
    rf"|{_A}لمسلسل(?:{_A}ت)?(?!يكو)|مسلسل{_A}?ت?(?!يكو)|\b(?:{_A}ل)?ك{_A}مل{_H}?\b|كامل{_H}?|بجود{_H}\s+ع{_A}لي{_H}|حصري{_A}*ً?|"
    rf"جميع\s+{_A}لحلق{_A}ت|{_A}لحلق{_A}ت|بدون\s+فو{_A}صل|رمض{_A}ن\s*\d{{4}}|\b(?:19|20)\d{{2}}\b"
    rf"|بطول{_H}\b.*$",
    re.IGNORECASE,
)
_SPACES = re.compile(r"\s+")
_EMOJI = re.compile("[\U0001F000-\U0001FAFF☀-➿️]")


_LATIN_WORD = re.compile(r"\b[A-Za-z][A-Za-z'.]*\b")
_STRONG_SPLIT = re.compile(r"[|｜•·:«»\"“”()\[\]{}/\\،,]")
_ALL_EPISODES = re.compile(
    rf"(?:جميع|كل)\s+{_A}لحلق{_A}ت|{_A}لحلق{_A}ت\s+(?:ك{_A}مل{_H}|مجمع{_H})|مجمع\s+{_A}لحلق{_A}ت"
)


def _clean_fragment(text: str) -> str:
    t = _EMOJI.sub(" ", text)
    t = _SEASON_PHRASE.sub(" ", t)
    t = _NOISE.sub(" ", t)
    t = _SEPARATORS.sub(" ", t)
    if has_arabic(t):
        t = _LATIN_WORD.sub(" ", t)
    t = _SPACES.sub(" ", t).strip(" -|.")
    return t


def _pick_segment(segments: list[str]) -> str:
    segs = [s for s in (_clean_fragment(x) for x in segments) if s]
    if not segs:
        return ""
    arabic = [s for s in segs if has_arabic(s)]
    # The title comes first; later segments are usually the cast or the channel.
    real = [s for s in arabic if not is_descriptor_only(s)]
    return (real or arabic or segs)[0]


def is_descriptor_only(text: str) -> bool:
    """"البدوي", "السوري النادر": words that describe a series but are not its name."""
    t = text.strip() + " "
    while True:
        new = _DESCRIPTOR.sub("", t, count=1)
        if new == t:
            return not t.strip()
        t = new


# Odd characters some channels use as quotes / separators (Hebrew punctuation, etc.)
_ODD_CHARS = str.maketrans({"״": '"', "“": '"', "”": '"', "„": '"', "׀": "|", "¦": "|", "׃": ":", "ـ": ""})
_QUOTED = re.compile(r'["«]\s*([^"«»|]{2,60}?)\s*["»]')
_DESCRIPTOR = re.compile(
    rf"^(?:{_A}?ل)?(?:بدوي|سوري|مصري|{_A}ردني|كويتي|سعودي|خليجي|لبن{_A}ني|عر{_A}قي|كوميدي|ت{_A}ريخي|ديني|"
    rf"توعوي|{_A}جتم{_A}عي|ن{_A}در|قديم|تركي|هندي|كوري|مكسيكي|{_A}ير{_A}ني|{_A}ذ{_A}عي|مسرحي|منتظر|كوميدي{_A}|رمض{_A}ني|ش{_A}مي|صعيدي|تر{_A}ثي|در{_A}مي|{_A}طف{_A}ل|{_A}لجديد|جديد|"
    rf"ر{_A}ئع|جميل|شهير|كل{_A}سيكي|مترجم|مميز|عظيم|ممتع|خليجي|مغربي|جز{_A}ئري|تونسي|فلسطيني|يمني|سود{_A}ني|كرتوني|مدبلج)"
    rf"(?:{_H})?\s+"
)
_CHANNEL_SUFFIX = re.compile(
    rf"\s+على\s+(?:قن{_A}{_H}\s+)?(?:{_A}لنه{_A}ر|{_A}لحي{_A}{_H}|سي\s*بي\s*سي|cbc|on|dmc|م{_A}سبيرو|رؤي{_A}|"
    rf"{_A}لتلفزيون|{_A}لتليفزيون|{_A}لقن{_A}{_H}|يوتيوب|youtube)\b.*$",
    re.IGNORECASE,
)
_GLUED_SEASON = re.compile(r"(?<=[\u0621-\u064A])(?<!برنام)ج\s*\d{1,2}\b")   # "الهيبةج2" (not "برنامج 30 دقيقة")
_DATE_TAIL = re.compile(r"\s+ليوم(?:\s.*)?$")
_TRAILING_JUNK = re.compile(
    rf"(?:\s+(?:من|في|على|و|مع|بعنو{_A}ن|مجمع{_H}?|ك{_A}مل{_H}?|حلق{_A}ت|شهر|ين{_A}ير|فبر{_A}ير|م{_A}رس|{_A}بريل|م{_A}يو|"
    rf"يونيو|يوليو|{_A}غسطس|سبتمبر|{_A}كتوبر|نوفمبر|ديسمبر))+$")


# "عنبر المـ ـوت", "خـ/ـاطف": words broken up (to dodge filters) with tatweel
_BROKEN_WORD = re.compile(r"ـ\s*[/\\.\-]?\s*ـ")
_MOSALSAL_TYPO = re.compile(r"(?<![\u0621-\u064A])مسلس(?![\u0621-\u064A])")
_REPEATED_ALEF = re.compile(r"^(?:ا{3,}|ا{2,}\s)\s*")
_DOTS = re.compile(r"\s*\.{2,}\s*")
_DOTS_TAIL = re.compile(
    rf"\s*\.{{2,}}\s*(?:{_A}ل|ت{_A}ليف|{_A}خر{_A}ج|بطول{_H}|ل{_A}ول\s+مر{_H}|حصري{_A}?|ك{_A}مل{_H}|{_A}لك{_A}مل{_H})?\s*$")
_DANGLING = re.compile(rf"\s+{_A}ل$")
_NUMBERED_SEASON_TAIL = re.compile(rf"^\d{{1,2}}\s+(.+?)\s+(?:{_A}لموسم|{_A}لجزء)$")
_TRAILING_DUB = re.compile(rf"(?:\s+(?:تركي|هندي|كوري|{_A}?ل?{_A}مريكي))?\s+(?:مدبلج|مترجم){_H}?$")
_NUMBER_WORD = {"واحد": 1, "اثنين": 2, "اثنان": 2, "ثلاث": 3, "ثلاثه": 3, "اربع": 4, "اربعه": 4, "خمس": 5,
                "خمسه": 5, "ست": 6, "سته": 6, "سبع": 7, "سبعه": 7, "ثمان": 8, "ثماني": 8, "ثمانيه": 8,
                "تسع": 9, "تسعه": 9, "عشر": 10, "عشره": 10}
_DIGIT_THEN_WORD = re.compile(r"(?<!\S)(\d{1,2})\s+(\S+)")


def tidy_title(title: str) -> str:
    """Leftovers of the cleaning: "حصريااا" -> "اااا", "نجوم رمضان ال", "عيلة 7 سبع نجوم",
    "الغريب والنهر .. تأليف", "حكايات ابن الحداد الجزء", "1 جزيرة الكنز الموسم"."""
    t = _REPEATED_ALEF.sub("", title or "")
    t = _DOTS_TAIL.sub("", t)
    t = _DOTS.sub(" ", t)
    t = _TRAILING_DUB.sub("", t)

    def digit_word(m: re.Match) -> str:   # "7 سبع" -> "سبع"
        return m.group(2) if _NUMBER_WORD.get(normalize(m.group(2))) == int(m.group(1)) else m.group(0)
    t = _DIGIT_THEN_WORD.sub(digit_word, t)
    t = _DANGLING.sub("", t)
    t = _NUMBERED_SEASON_TAIL.sub(r"\1", t)   # "1 جزيرة الكنز الموسم": that number was the season
    t = _SPACES.sub(" ", t).strip(" -|.:\"")
    return t if has_arabic(t) or not has_arabic(title or "") else (title or "").strip()


def _finalize(title: str) -> str:
    t = _GLUED_SEASON.sub("", title)
    t = _DATE_TAIL.sub("", t)
    t = _CHANNEL_SUFFIX.sub("", t)
    for _ in range(3):
        if len(t.split()) < 2:
            break
        new = _DESCRIPTOR.sub("", t, count=1)
        if new == t:
            break
        t = new
    t = _TRAILING_JUNK.sub("", t)
    return tidy_title(_SPACES.sub(" ", t).strip(" -|.:\""))


_MOSALSAL_AFTER = re.compile(r"مسلسل\s+(.+)")


def extract_series_title(title: str) -> str:
    """Best-effort series name from an episode or playlist title."""
    name = _finalize(_extract_raw(title))
    if name.endswith(" الموسم") and _SAISON.search(title):   # "Jazirat Al Kanz Saison 1 جزيرة الكنز الموسم"
        name = name[: -len(" الموسم")].strip()
    if name and _ONLY_PROGRAMME.match(normalize(name)):
        # "الحلقة 18 من برنامج "رامز ايلون مصر"", "حلقات برنامج أسوياء": the name follows the word.
        m = _PROGRAMME_WORD.search(to_western_digits(title))
        name = _finalize(_extract_raw(m.group(1))) if m else ""
        if name and _ONLY_PROGRAMME.match(normalize(name)):
            name = ""
    return real_name(name, title)


# What uploaders say about a series before or instead of its name: "مسلسل الدراما والغموض "حالة عشق"".
_LABELS = frozenset(normalize(
    "دراما رومانسيه رومانسي عائليه عائلي اجتماعيه اجتماعي كوميديه كوميدي كوميديا الكوميدى اكشن اثاره تشويق غموض رعب "
    "تراجيديا تاريخيه تاريخي بوليسيه بوليسي دوبلاج عربي عربيه مدبلج مدبلجه مترجم مترجمه تركي تركيه هندي هنديه كوري كوريه "
    "صيني صينيه سوري سوريه سورى مصري مصريه مصرى خليجي خليجيه لبناني لبنانيه عراقي عراقيه حلقات حلقه كامل كامله جديد جديده "
    "حصري حصريا مسلسل مسلسلات افلام فيلم جدا رائع رائعه نادر نادره شيق مميز ممتع مثير قوي بالعربي بالعربيه الزمن الجميل الفن").split())
_LABEL_LINKS = {"من", "في", "و", "لل", "مع", "رمضان", "جدا"}
_LONG_LETTER = re.compile(r"(.)\1{2,}")


def _is_label(word: str) -> bool:
    w = _LONG_LETTER.sub(r"\1", word)
    if re.fullmatch(r"جدا+", w):
        return True
    for lead in ("", "ال", "وال", "و"):
        if w.startswith(lead) and w[len(lead):] in _LABELS:
            return True
    return False


def is_label_only(name: str) -> bool:
    """"الدراما الرومانسية", "الأكشن والتشويق والإثارة", "من الزمن الجميل", "جداً": what kind of series
    it is, not its name."""
    words = normalize(name or "").split()
    return bool(words) and all(_is_label(w) or w in _LABEL_LINKS for w in words)


def _without_labels(name: str) -> str:
    """"الدراما برغم القانون" -> "برغم القانون", "الزمن الجميل الباطنية" -> "الباطنية". Only labels with
    "ال" ("دراما كوين" may well be the name)."""
    words = name.split()
    norm = [normalize(w) for w in words]
    if len(words) < 2 or not (norm[0] in ("الدراما", "الاكشن", "الاثاره", "التشويق", "الكوميدي", "الكوميديا", "الرومانسيه")
                              or norm[:2] == ["الزمن", "الجميل"]):
        return name
    n = 0
    while n < len(words) and _is_label(norm[n]):
        n += 1
    return " ".join(words[n:]) if n < len(words) and len(" ".join(norm[n:])) >= 4 else name


def real_name(name: str, title: str) -> str:
    """[name] as taken from [title], unless it is only labels: then what stands in quotes, brackets
    or behind a separator in the title. The labels again when there is nothing else (is_generic_name
    knows them: the list's own name is used then, or the list is left out)."""
    if not name or not is_label_only(name):
        return _without_labels(name) if name else name
    if len(normalize(name).split()) == 1 and not normalize(name).startswith("ال") and normalize(name) not in ("من", "في", "جدا"):
        return name   # "دراما", "رومانسي": as before
    parts = re.split(_STRONG_SPLIT.pattern + r"|\s[-–]\s", to_western_digits(title).translate(_ODD_CHARS))
    for part in parts[1:] + parts[:1]:
        m = _EP_MARKER_ORIG.search(part)
        cand = _finalize(_clean_fragment(part[:m.start()] if m else part))
        if has_arabic(cand) and len(normalize(cand)) >= 3 and len(cand.split()) <= 6 and not is_label_only(cand) \
                and not is_generic_name(cand):
            return cand
    return name


_SAISON = re.compile(r"\bs(?:ea|ai)son\b", re.IGNORECASE)
# A name that is only the word "programme" ("برنامج", "حلقات برنامج", "جميع حلقات البرنامج").
_ONLY_PROGRAMME = re.compile(r"^(?:(?:جميع\s+)?(?:ال)?حلقات\s+(?:ال)?برنامج(?:\s|$)|(?:ال)?برنامج$)")
_PROGRAMME_WORD = re.compile(rf"(?:^|\s){_A}?{_A}?برن{_A}مج\s+(.+)")
_PROGRAMME_WORD_ANY = re.compile(rf"برن{_A}مج")
# What videos of a drama say even when the list is just called by its name.
_DRAMA_WORD = re.compile(rf"مسلسل|مدبلج|مترجم|دوبلاج|feuilleton|سيتكوم|\bsitcom\b|\bdubbed\b", re.IGNORECASE)
_NOT_DRAMA = re.compile(rf"بودكاست|podcast|برن{_A}مج|بر{_A}مج|تقديم|يقدم|ضيوف|لق{_A}ء|مق{_A}بل|إذ{_A}ع|{_A}ذ{_A}ع|رو{_A}ي{_A}ت|\btalk\b|\bprogram", re.IGNORECASE)
_PART = re.compile(rf"\b(?:partie|part|pt)\s*\.?\s*0*(\d{{1,2}})(?!\d)|(?:{_A}لجزء|جزء|{_A}لقسم)(?:\s*0*(\d{{1,2}})(?!\d)|\s+(\S+))", re.IGNORECASE)


def is_drama_list(list_title: str, titles: list[str], known: bool = False) -> bool:
    """A list of a channel of programmes that is a drama's season: its videos are numbered
    episodes, they say "مسلسل" / "sitcom" / "مدبلجة" (or the series is [known] as a drama),
    and nothing calls it a programme."""
    if not titles or _NOT_DRAMA.search(list_title or "") or show_genre(list_title):
        return False
    numbered = sum(parse_episode_number(t) is not None and not looks_dated(t) for t in titles)
    if numbered < 0.7 * len(titles) or sum(bool(_NOT_DRAMA.search(t)) for t in titles) >= 0.2 * len(titles):
        return False
    says = sum(bool(_DRAMA_WORD.search(t)) for t in titles)
    return known or says >= 0.3 * len(titles) or bool(_DRAMA_WORD.search(list_title or ""))


_RATED_LIST = re.compile(r"⭐|دراما\s+مكتملة|[A-Za-z]\s+مكتملة")
# "الجزء الأول والثاني": both parts in one list.
_TWO_PARTS = re.compile(rf"(?:{_A}لجزء|{_A}لموسم)\s+{_ORDINAL_WORD}\s+و\s*{_ORDINAL_WORD}")
_RATING = re.compile(r"⭐\ufe0f?\s*(?:\d{1,2}(?:[.,]\d)?)?|دراما\s+مكتملة|مكتملة")


def rated_list_title(list_title: str) -> str:
    """The name in a list called "⭐️ 9.2 ابتسامة جميلة | Love O2O دراما مكتملة": its videos say
    "المسلسل الصيني الرومانسي", which is no name. "" for other lists."""
    if not _RATED_LIST.search(list_title or ""):
        return ""
    for part in re.split(r"[|｜]", _RATING.sub(" ", _TWO_PARTS.sub(" ", list_title))):
        # (not cut at commas: "النيزك، الفراشة والسيف")
        name = _finalize(_SPACES.sub(" ", _SEASON_PHRASE.sub(" ", _TASHKEEL.sub("", re.sub(r"[()\"“”«»]", " ", part)))).strip(" -:"))
        if has_arabic(name) and not is_generic_name(name) and len(name.split()) <= 8:
            return name
    return ""


def parse_part(title: str) -> int | None:
    """Which part of its episode a video is: "Episode 05 Partie 02", "الحلقة 5 الجزء الثاني".
    Only a part named after the episode counts (before it, "الجزء 2" is the season)."""
    ep = _EP_MARKER_ORIG.search(title or "")
    if not ep:
        return None
    m = _PART.search(title, ep.end())
    if not m:
        return None
    if m.group(1) or m.group(2):
        return int(m.group(1) or m.group(2))
    return parse_ordinal([normalize(m.group(3))])


def _extract_raw(title: str) -> str:
    if not title:
        return ""
    t = _TASHKEEL.sub("", _BROKEN_WORD.sub("", to_western_digits(title))).translate(_ODD_CHARS)
    t = _MOSALSAL_TYPO.sub("مسلسل", t)
    t = _ALL_EPISODES.sub(" ", t)
    # A quoted title only counts when nothing but "مسلسل" comes before it
    # (quotes later in the line usually hold the star's name).
    q = _QUOTED.search(t)
    if q and has_arabic(q.group(1)) and _clean_fragment(q.group(1)) and not _clean_fragment(t[: q.start()]):
        return _clean_fragment(q.group(1))
    # "مسلسل X …": X up to the episode marker, cut at the first separator.
    mm = _MOSALSAL_AFTER.search(t)
    if mm:
        seg = mm.group(1)
        em = _EP_MARKER_ORIG.search(seg)
        if em:
            seg = seg[: em.start()]
        for part in _STRONG_SPLIT.split(seg):
            cand = _clean_fragment(part)
            if cand and has_arabic(cand) and not is_descriptor_only(cand):
                return cand
    m = _EP_MARKER_ORIG.search(t)
    if m:
        before = t[: m.start()]
        after = t[m.start():]
        if _clean_fragment(before):
            parts = _STRONG_SPLIT.split(before)
            # When the title has "مسلسل X" use X.
            mm = _MOSALSAL_AFTER.search(before)
            if mm and _clean_fragment(_STRONG_SPLIT.split(mm.group(1))[0]):
                return _clean_fragment(_STRONG_SPLIT.split(mm.group(1))[0])
            return _pick_segment(parts)
        # Marker first: "الحلقة 5 من مسلسل X" / "الحلقة 5 | X"
        mm = _MOSALSAL_AFTER.search(after)
        if mm:
            return _clean_fragment(_STRONG_SPLIT.split(mm.group(1))[0])
        rest = re.sub(rf"^.*?(?:{_A}لحلق{_H}|حلق{_H}|episode|ep)\s*\S+(?:\s+عشر{_H}?)?", " ", after,
                      flags=re.IGNORECASE)
        rest = re.sub(r"^\s*(?:من|-)\s*", "", rest)
        return _pick_segment(_STRONG_SPLIT.split(rest))
    mm = _MOSALSAL_AFTER.search(t)
    if mm:
        return _clean_fragment(_STRONG_SPLIT.split(mm.group(1))[0])
    return _pick_segment(_STRONG_SPLIT.split(t))


def series_key(title: str) -> str:
    """Grouping key for a series title."""
    n = normalize(title)
    n = re.sub(r"^(?:مسلسل)\s+", "", n)
    return n.replace(" ", "")


_CLIP_WORDS = re.compile(
    r"(?:برومو|اعلان|إعلان|تريلر|trailer|promo|teaser|مقطع|مقاطع|مشهد|مشاهد|كواليس|"
    r"لقاء|حوار|ملخص|اغنيه|أغنية|اغنية|اغاني|أغاني|اغانى|تتر|تترات|شارة|شاره|شارات|كليب|best scenes|shorts|#shorts|"
    r"ريأكشن|reaction|songs?\b|opening|ending|اناشيد|أناشيد|نشيد|تختيم|walkthrough|gameplay|"
    r"موسيقى|موسيقي|لتعلم|تعلم\s|مراجعة|مراجعه|تلخيص|نظريات|النظريات|تحليل|رسم\s+شخصي)",
    re.IGNORECASE,
)


def looks_like_clip(title: str) -> bool:
    return bool(_CLIP_WORDS.search(title or ""))


# Clips even when they carry an episode number ("الحلقة 40 - أقوى مشهد", "برومو الحلقة 5").
_STRONG_CLIP = re.compile(
    r"(?:أقوى|اقوى|أجمل|اجمل|أفضل|افضل|أحلى|احلى)\s+(?:مشهد|مشاهد|لحظات|لقطات)|best\s+(?:moments|scenes)|funny\s+moments|"
    r"highlights|ملخص|تلخيص|برومو|\bpromo\b|تريلر|trailer|teaser|(?:إعلان|اعلان)\s+(?:ال)?حلق|#shorts|"
    r"كواليس\s+(?:ال)?(?:حلق|تصوير|مسلسل)|من\s+كواليس|behind\s+the\s+scenes|making\s+of",
    re.IGNORECASE,
)

# One video holding several episodes or a whole season: "الحلقات 1-5", "من الحلقة 4 الى 20",
# "نسخة مجمعة", "القصة الكاملة", "2 Hours". ("حلقة كاملة" is one full episode, not this.)
_COMPILATION = re.compile(
    r"الحلقات|حلقتين|حلقتان|الحلقتين|الحلقتان|(?<!\S)تجميع|مجمع(?:[ةه]|\s+(?:مسلسل|حلقات|الحلقات|اول|أول|\d))|مدمج|"
    r"القص[ةه]\s+الكامل[ةه]|من\s+البداي[ةه]\s+(?:الى|إلى|حتى|لل)\s*النهاي[ةه]|(?:جميع|كل)\s+حلقات|\b\d+\s*حلقات\b(?!\s*كامل)|"
    r"(?:أفضل|افضل|أجمل|اجمل|أقوى|اقوى)\s+(?:ال)?حلقات|full\s+episodes|compilation|marathon|ماراثون\s+حلقات|\b\d+\s*hours?\b|\[\d{2,3}\s*minutes\]|"
    r"(?:لمدة|مدة)\s*\d+\s*(?:ساعات|ساعة|ساعه|دقيقة|دقيقه)|\|\s*\d+\s*ساعات\s*\||\d+\s*ساعات\s+(?:متواصل|من\s+(?:ال)?(?:ضحك|متع|حلق))",
    re.IGNORECASE,
)
_EP_RANGE = re.compile(
    r"(?:حلق[ةه]|episodes?|ep\.?)\s*(\d{1,3})\s*(?:و|&|\+|-|–|الى|إلى|ل|لـ|حتى|to|and)\s*(?:ال)?(?:حلق[ةه]\s*)?(\d{1,3})(?!\d)",
    re.IGNORECASE,
)


def is_strong_clip(title: str) -> bool:
    return bool(_STRONG_CLIP.search(title or ""))


def is_compilation(title: str) -> bool:
    """A video of several episodes (or a whole story), not one episode."""
    t = to_western_digits(title or "")
    if _COMPILATION.search(t):
        return True
    for m in _EP_RANGE.finditer(t):
        a, b = int(m.group(1)), int(m.group(2))
        if a < b <= a + 60:
            return True
    return False


@dataclass
class ParsedEpisode:
    episode: int | None
    season: int | None
    series_title: str


def parse_episode_title(title: str) -> ParsedEpisode:
    return ParsedEpisode(
        episode=parse_episode_number(title),
        season=parse_season_number(title),
        series_title=extract_series_title(title),
    )


_NON_SERIES = re.compile(
    rf"^(?:مع\s|برن{_A}مج|سهر{_A}?{_H}\s|حلق{_H}\s+خ{_A}ص{_H}|لق{_A}ء|حو{_A}ر|{_A}لحي{_A}{_H}\s+{_A}ليوم)"
    rf"|برن{_A}مج|توك\s*شو|talk\s*show|news|{_A}خب{_A}ر|{_A}لإعلامي|{_A}لاعلامي|{_A}علامي{_H}?\s|مطبخ|"
    rf"كور{_H}\s|شيف(?:\s|$)|top\s*chef|فضيل{_H}|^{_A}لشيخ\s|ستوديو|{_A}لس{_A}ع{_H}\s+\d|ملخص|مب{_A}ر{_A}{_H}",
    re.IGNORECASE,
)
_GENERIC = {"مسلسلات", "مسلسل", "دراما", "drama", "series", "مسلسلات عربيه", "مسلسلات مصريه", "مسلسلات سوريه"}
# Names of a channel's mixed lists ("منوعات", "برامج رمضان 2021"), never a programme's own name.
# (Only for naming: a list called this can still hold programmes, found by their videos' names.)
_MIXED_NAMES = {"برنامج", "برامج", "البرامج", "منوعات", "المنوعات", "حلقات", "فيديوهات", "فيديو", "اغاني",
                "كليبات", "مقاطع", "متفرقات", "مختارات", "حلقات كامله", "برامج منوعه"}


_GENERIC_NAME = re.compile(
    r"^(?:ال)?(?:رومانسي|تركي|هندي|كوري|مدبلج|مترجم|كوميدي|مصري|سوري|خليجي|لبناني|اردني|عراقي|مغربي|جديد|"
    r"قديم|كامل|حصري|اخير|اخيره|رمضاني|درامي|تاريخي|بدوي|صعيدي|بوليسي)$|^للعربيه$"
)


def _is_ordinal_word(word: str) -> bool:
    w = _strip_al(word)
    return w == "و" or w in _UNITS or w in _TEN or w in _TENS or w in _TEEN_SUFFIX


def is_generic_name(title: str) -> bool:
    """A name that is only an ordinal or a describing word ("الأولى", "الخامسة", "الرومانسي"):
    the cleaning took the wrong part of the title."""
    t = normalize(title)
    if not t:
        return True
    words = t.split()
    if len(words) <= 3 and parse_ordinal(words) and all(_is_ordinal_word(w) for w in words):
        return True   # "التاسعة", "الحادي عشر", "الثانية والعشرون"
    if t.startswith(("ال", "من ", "في ", "و")) or t in ("من", "في", "جدا", "دوبلاج عربي"):
        if is_label_only(title):
            return True   # "الدراما الرومانسية", "من الزمن الجميل"
    return bool(_GENERIC_NAME.match(t)) or t in _GENERIC or t in _MIXED_NAMES


def is_non_series(title: str) -> bool:
    """Not a drama series: programmes, cartoons, clip compilations or junk."""
    return classify_kind(title) != KIND_SERIES


KIND_SERIES = "series"
KIND_SHOW = "show"
KIND_CARTOON = "cartoon"

_NEWS = re.compile(rf"news|{_A}خب{_A}ر|نشر{_H}|موجز|عاجل|بث\s+مب{_A}شر|live", re.IGNORECASE)
_CARTOON = re.compile(
    rf"كرتون|ك{_A}رتون|رسوم\s+متحرك{_H}|{_A}نمي|{_A}نمى|سبيستون|spacetoon|cartoon|anime|"
    rf"ك{_A}بتن\s+م{_A}جد|عدن{_A}ن\s+ولين{_A}|جريند{_A}يزر|غريند{_A}يزر|{_A}لك{_A}بتن\s+ر{_A}بح|{_A}لنمر\s+{_A}لمقنع|"
    rf"م{_A}وكلي|س{_A}ندي\s+بل|بسم{_H}\s+وعبدو|زين{_H}\s+ونحول|فلون{_H}|مغ{_A}مر{_A}ت\s+سن{_A}ن|حك{_A}ي{_A}ت\s+ع{_A}لمي{_H}|"
    rf"{_A}لسن{_A}فر|توم\s+وجيري|سندب{_A}د|ليدي\s+{_A}وسك{_A}ر|{_A}لمح{_A}قق\s+كون{_A}ن|"
    rf"دروب\s+ريمي|ه{_A}ي\s+ك{_A}بتن|{_A}بط{_A}ل\s+{_A}لديجيت{_A}ل|ك{_A}بتن\s+تسوب{_A}س{_A}",
    re.IGNORECASE,
)
# programme sub-genre -> pattern (first match wins)
_SHOW_GENRES: list[tuple[str, re.Pattern]] = [(g, re.compile(p, re.IGNORECASE)) for g, p in [
    ("religious", rf"ديني|{_A}لشيخ|فضيل{_H}|{_A}لشعر{_A}وي|خو{_A}طر|تفسير|{_A}لقر{_A}ن|قر{_A}ن|دروس|{_A}لسير{_H}|فت{_A}وى|"
                  rf"دع{_A}ء|قصص\s+{_A}ل{_A}نبي{_A}ء|{_A}لإم{_A}م|{_A}لام{_A}م|{_A}لدكتور\s+علي\s+جمع{_H}|مصطفى\s+حسني|عمرو\s+خ{_A}لد|"
                  rf"رمض{_A}ني{_A}ت|{_A}لصي{_A}م"),
    ("fawazir", rf"فو{_A}زير|فزور{_H}"),
    ("cooking", rf"مطبخ|شيف(?:\s|$)|top\s*chef|طبخ|{_A}كل{_A}ت|وصف{_A}ت|حلوي{_A}ت"),
    ("competition", rf"مس{_A}بق{_A}ت|مس{_A}بق{_H}|ك{_A}مير{_A}\s+خفي{_H}|{_A}لك{_A}مير{_A}\s+{_A}لخفي{_H}|مق{_A}لب|ر{_A}مز\s"),
    ("sports", rf"كور{_H}\s|ري{_A}ضي|ري{_A}ض{_H}|{_A}لملعب|{_A}لدوري"),
    ("documentary", rf"وث{_A}ئقي|وث{_A}ئقي{_H}"),
    ("kidsshow", rf"{_A}فتح\s+ي{_A}\s+سمسم|برن{_A}مج\s+{_A}ل?{_A}طف{_A}ل|{_A}طف{_A}ل"),
    ("talk", rf"^مع\s|توك\s*شو|talk\s*show|حو{_A}ر|لق{_A}ء|{_A}لإعلامي|{_A}لاعلامي|{_A}علامي{_H}?\s|ستوديو|سهر{_A}?{_H}|"
             rf"{_A}لحي{_A}{_H}\s+{_A}ليوم|{_A}لس{_A}ع{_H}\s+\d|برن{_A}مج|{_A}لعاشر{_H}\s+مس{_A}ء|يحدث\s+في"),
]]


def show_genre(*texts: str) -> str | None:
    """Sub-genre of a TV programme ("talk", "religious", ...), or None if it doesn't look like one."""
    blob = " ".join(t for t in texts if t)
    for genre, rx in _SHOW_GENRES:
        if rx.search(blob):
            return genre
    return None


def is_cartoon(*texts: str) -> bool:
    return any(_CARTOON.search(t or "") for t in texts)


def classify_kind(title: str, *context: str, default: str = KIND_SERIES) -> str | None:
    """series / show / cartoon for a title (plus playlist title and description as
    context), or None for things that should not be listed at all (news, clip
    compilations, placeholders)."""
    t = (title or "").strip()
    if not t or not has_arabic(t) or normalize(t) in _GENERIC or len(t.split()) > 10:
        return None
    if looks_like_clip(t) or _NEWS.search(t):
        return None
    if is_cartoon(t, *context[:1]):
        return KIND_CARTOON
    # Whatever a playlist / video calls "مسلسل" is a drama series.
    if "مسلسل" in " ".join((t,) + context[:1]):
        return KIND_SERIES
    # ... and whatever it calls "برنامج" a programme (the name itself may leave the word out:
    # "حلقات برنامج 100 سؤال" is listed as "100 سؤال").
    if _PROGRAMME_WORD_ANY.search(" ".join(context[:1])):
        return KIND_SHOW
    if show_genre(t) or default == KIND_SHOW:
        return KIND_SHOW
    if default == KIND_CARTOON:
        return KIND_CARTOON
    if len(t.split()) > 8:
        return None
    return KIND_SERIES


_DUBBED = re.compile(
    r"(?:^|[^\w])(?:ال)?(?:مدبلج|مترجم|دوبلاج|ترك[يى]|هند[يى]|كور[يى]|ايران[يى]|مكسيك[يى]|برازيل[يى]|باكستان[يى])"
    r"(?:ه|ات)?(?!\w)|\b(?:dizi(?:si)?|dubbed|turkish|korean|hindi|bollywood)\b|[şğıİ]",
    re.IGNORECASE,
)


def looks_dubbed(*texts: str) -> bool:
    """A dubbed or subtitled foreign series: "تركي مدبلج", "Paramparça Dizisi", "دوبلاج عربي"."""
    return any(t and _DUBBED.search(normalize(t) + " " + t) for t in texts)


_MASCULINE_ORDINALS = {"اول", "حادي", "ثاني", "ثالث", "رابع", "خامس", "سادس", "سابع", "ثامن", "تاسع", "عاشر"}


def split_ordinal_suffix(title: str) -> tuple[str, int | None]:
    """"باب الحارة الأول" -> ("باب الحارة", 1); "يوميات مدير عام الحادي عشر" -> (…, 11).
    Only the masculine form that goes with الجزء; feminine ones are usually part of the
    name ("الزوجة الثانية", "فرصة ثانية")."""
    words = (title or "").split()
    tail = 2 if len(words) >= 3 and normalize(words[-1]) in _TEEN_SUFFIX else 1
    if len(words) - tail < 1:
        return title, None
    first = normalize(words[-tail])
    if not first.startswith("ال") or first[2:] not in _MASCULINE_ORDINALS or (first == "الحادي" and tail == 1):
        return title, None
    n = parse_ordinal([normalize(w) for w in words[-tail:]])
    base = " ".join(words[:-tail])
    if not n or not has_arabic(base) or is_generic_name(base):
        return title, None
    return base, n


_TRAILING_SEASON = re.compile(r"^(.*\S)\s+(\d{1,2})$")


def split_trailing_season(title: str) -> tuple[str, int | None]:
    """"بقعة ضوء 3" -> ("بقعة ضوء", 3)."""
    m = _TRAILING_SEASON.match(title or "")
    if m and 1 <= int(m.group(2)) <= 30 and has_arabic(m.group(1)):
        return m.group(1), int(m.group(2))
    return title, None


_VARIANT_JUNK = re.compile(rf"حلق{_A}ت|^كل\s|^مقابل{_A}ت$|^منوع{_A}ت$|^قديم{_H}$|بجود|بدق|ع{_A}لي{_H}|حصري|رمض{_A}ن|جميع|{_A}لحلق|مترجم|نسخ{_H}|^\d+$")


def title_variant(raw_title: str, display: str) -> str:
    """The part of a playlist title that tells productions with the same name apart,
    usually the lead cast: "ألف ليلة وليلة ׀ بوسي ماجد المصري ׀" -> "بوسي ماجد المصري"."""
    t = _TASHKEEL.sub("", to_western_digits(raw_title or "")).translate(_ODD_CHARS)
    want = normalize(display)
    for part in _STRONG_SPLIT.split(t):
        cand = _finalize(_clean_fragment(part))
        n = normalize(cand)
        if not cand or not has_arabic(cand) or n == want or want in n or n in want:
            continue
        if difflib.SequenceMatcher(None, n.replace(" ", ""), want.replace(" ", "")).ratio() >= 0.8:
            continue   # the same name spelt differently, not a label
        if _EP_MARKER_ORIG.search(part) or len(cand.split()) > 6 or _VARIANT_JUNK.search(cand):
            continue
        return cand
    return ""


_MONTHS = (
    rf"ين{_A}ير|فبر{_A}ير|م{_A}رس|{_A}بريل|م{_A}يو|يونيو|يوليو|{_A}غسطس|سبتمبر|{_A}كتوبر|نوفمبر|ديسمبر|"
    rf"ك{_A}نون\s+{_A}لث{_A}ني|شب{_A}ط|{_A}ذ{_A}ر|نيس{_A}ن|{_A}ي{_A}ر|حزير{_A}ن|تموز|{_A}ب|{_A}يلول|تشرين\s+{_A}ل{_A}ول|تشرين\s+{_A}لث{_A}ني|ك{_A}نون\s+{_A}ل{_A}ول"
)
_SHOW_NOISE = re.compile(
    rf"^برن{_A}مج\s+|\b(?:{_MONTHS})\b|لع{_A}م\s+\d+|\b\d{{4}}\b|حلق{_A}ت|{_A}لحلق{_H}\s+ك{_A}مل{_H}",
)


def clean_show_title(title: str) -> str:
    """"برنامج الحياة اليوم أغسطس" -> "الحياة اليوم"; programmes come in monthly playlists."""
    t = _SHOW_NOISE.sub(" ", title or "")
    t = _finalize(_SPACES.sub(" ", t).strip())
    return t if has_arabic(t) else (title or "")


_CARTOON_NOISE = re.compile(
    rf"\b(?:{_A}ل)?(?:كرتون|ك{_A}رتون|كرتونات|{_A}نمي|{_A}نمى|رسوم\s+متحرك{_H}|مدبلج{_H}?|ب{_A}لعربي{_H}?|ب{_A}لعربى|عربي{_H}?|عربى|"
    rf"مترجم{_H}?|حقيقي|قديم{_H}?|ك{_A}مل{_H}?|{_A}لحلق{_A}ت|جميع|سبيستون(?:ي{_H})?|سبيس\s+تون|spacetoon|cartoon|anime|hd|"
    rf"حلق{_A}ت\s+جديد{_H}|{_A}لنسخ{_H}\s+{_A}ل{_A}صلي{_H}|بجود{_H}\s+ع{_A}لي{_H}|{_A}لموسم(?:\s+\d+)?|حلق{_A}ت|ك{_A}+مل|تجميع|\d+)\b",
    re.IGNORECASE,
)
_GENERIC_CARTOON = re.compile(
    rf"^(?:(?:روائع|ذكري{_A}ت|{_A}لطفول{_H}|زم{_A}ن|ثم{_A}نين{_A}ت|تسعين{_A}ت|{_A}لثم{_A}نين{_A}ت|{_A}لتسعين{_A}ت|حلو{_H}?|{_A}لمفضل|"
    rf"رومنسي|رومانسي|كوميدي|ري{_A}ضي|{_A}طف{_A}ل|للاطف{_A}ل|{_A}لزمن|{_A}لجميل|و|من|في|{_A}ل{_A}فضل|{_A}جمل|مجموع{_H}|روسي|ي{_A}ب{_A}ني|"
    rf"{_A}مريكي|صيني|كوري|مدرسي|{_A}لم{_A}ني|{_A}سل{_A}مي|{_A}لفصحى|بدون|ترجم{_H}|دوبل{_A}ج|دبلج{_H}|ديزني|كرتوني|مغ{_A}مر{_A}ت|قصص|حك{_A}ي{_A}ت|"
    rf"تعليم|{_A}لرسم|{_A}فل{_A}م|زكري{_A}ت|تجميع|بلعربي|ب{_A}لعربي|{_A}كبر|جذ{_A}ب|سكيتش|تون)\s*)+$"
)
_NOT_A_CARTOON_SERIES = re.compile(rf"^(?:فيلم|فلم|{_A}فل{_A}م|لعب{_H}\s)")


def clean_cartoon_title(title: str) -> str:
    """"سالي في رحلة العجائب مدبلج عربى" -> "سالي في رحلة العجائب"; "" for generic
    compilation names ("كارتون ثمانينات وتسعينات"), films and games."""
    t = (title or "").strip()
    if _NOT_A_CARTOON_SERIES.search(t):
        return ""
    cleaned = _finalize(_SPACES.sub(" ", _CARTOON_NOISE.sub(" ", t)).strip(" .-"))
    cleaned = re.sub(r"[.…]+", " ", cleaned).strip()
    # "كابتن ماجد كابتن ماجد كابتن ماجد" -> "كابتن ماجد"
    words = cleaned.split()
    for size in range(1, len(words) // 2 + 1):
        if len(words) % size == 0 and words == words[:size] * (len(words) // size):
            cleaned = " ".join(words[:size])
            break
    if not cleaned or not has_arabic(cleaned) or _GENERIC_CARTOON.match(cleaned) or len(normalize(cleaned)) < 3:
        return ""
    return _SPACES.sub(" ", cleaned)


def cartoon_key(title: str) -> str:
    """Grouping key for cartoons: "الكابتن ماجد" and "كابتن ماجد" are the same show."""
    words = normalize(title).split()
    if words and words[0].startswith("ال") and len(words[0]) > 4:
        words[0] = words[0][2:]
    return "".join(words)


LANG_EN = "en"

# Words around an English cartoon's name: "PAW Patrol | Full Episodes | Cartoons for Kids".
_EN_NOISE = re.compile(
    r"\b(?:full\s+episodes?|episodes?|eps?\.?|season\s*\d*|series\s*\d+|s\d+\s*e\d+|s\d+|official(?:\s+channel)?|"
    r"cartoons?(?:\s+for\s+(?:kids|children))?|for\s+(?:kids|children|toddlers)|kids?\s+(?:shows?|tv|videos?)|"
    r"animated\s+series|animation|new|hd|4k|1080p|720p|english|in\s+english|compilation|the\s+complete|complete|"
    r"all|best\s+of|playlist|videos?|clips?|wildbrain|nick\s*jr\.?|cartoon\s+network|boomerang|disney\s+junior|"
    r"netflix|jr|channel|tv)\b",
    re.IGNORECASE,
)
_EN_GENERIC = re.compile(
    r"^(?:(?:kids|children|cartoons?|animation|shows?|tv\d*|movies?|songs?|nursery\s+rhymes|learning|stories|"
    r"bedtime\s+stories|classic|classics|favou?rites?|funny|best|top|the|and|for|of|with|s|"
    # studios, channels and playlist labels, not a show's name ("Disney", "Recently Added", "Arabic")
    r"marvel|disney|nickelodeon|nick|pbs|dreamworks|xilam|lego|city|zealand|"
    r"arabic|english|hindi|sub|subbed|dub|dubbed|triple|double|recently\s+added|latest|presents|tcc|reacts?|"
    r"item|items|special|specials|christmas|halloween|valentine|day|podcast)\b\W*|\W|\d)*$",
    re.IGNORECASE,
)

# Not a cartoon: live action, adult comedy, game and toy-building videos.
_EN_NOT_CARTOON = re.compile(
    r"\b(?:live[\s-]*action|power\s+rangers|classic\s+mr\.?\s*bean|mr\.?\s*bean\s*[|:-]?\s*official|"
    r"ricky\s+gervais|spitting\s+image|minecraft|fortnite|roblox|build\s+challenge|brick\s*beat|bricks\s+on\s+track|"
    r"unboxing|toy\s+review|react(?:s|ion)?)\b",
    re.IGNORECASE,
)

# Video titles in other languages ("Ganze Folge", "Episódio Completo", "Musim 3", Japanese, Cyrillic, Hindi).
_FOREIGN_SCRIPT = re.compile(r"[\u0400-\u04ff\u0900-\u097f\u0e00-\u0e7f\u3040-\u30ff\u3400-\u9fff\uac00-\ud7af"
                             r"ăîșțşţãõçñøåæœßěščřžůő]", re.IGNORECASE)   # (not é: "Pokémon")
_FOREIGN_WORDS = re.compile(
    r"\b(?:folge|staffel|ganze|neue|temporada|episodio|episódio|epis[oó]dio|completo|completa|cap[ií]tulo|"
    r"sezon(?:ul)?|musim|lengkap|řada|sesong|saison|épisode|aflevering|afsnit|jakso|bölüm|tập|odcinek|"
    r"hindi|tamil|telugu|urdu|español|portugu[eê]s|français|deutsch|italiano|nuova|nuevo|nueva|novidades|yeni|"
    r"und|der|das|los|las|del|des|les|dos|não|ein|eine|yang|dengan|untuk|ile|och|ist|"
    r"dello|della|delle|degli|segreti|proibito|avventure|puntata|segredos|proibido|aventuras|aventures|"
    r"geheimen|verboden|avonturen|een|het|voor|abenteuer|aventuri|limite|sezona|epizoda|kielletyn|forbudt\w*)\b",
    re.IGNORECASE,
)


def is_foreign_language(title: str) -> bool:
    """A video title in a language other than English (or Arabic): another script, or
    common words of German, Spanish, Portuguese, French, Italian, Indonesian, Turkish, Hindi..."""
    return bool(_FOREIGN_SCRIPT.search(title or "") or _FOREIGN_WORDS.search(title or ""))


def is_not_english_cartoon(title: str) -> bool:
    """Live action, an adult comedy, or game / toy-building videos rather than a cartoon."""
    return bool(_EN_NOT_CARTOON.search(title or ""))


_EN_MONTH = r"(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*"
_RE_EN_DATED = re.compile(
    rf"\b\d{{1,2}}(?:st|nd|rd|th)?\s+{_EN_MONTH},?\s+(?:19|20)\d\d\b|\b{_EN_MONTH}\s+\d{{1,2}}(?:st|nd|rd|th)?,?\s+(?:19|20)\d\d\b",
    re.IGNORECASE,
)


def looks_dated_english(title: str) -> bool:
    """"Full Episode | 24th August, 2020": a daily TV serial named by air date, not a cartoon."""
    return bool(_RE_EN_DATED.search(title or ""))


def english_key(title: str) -> str:
    """Grouping key for English shows: "Zig & Sharko" = "Zig and Sharko", "The Octonauts" =
    "Octonauts", "Ben and Holly's" = "Ben and Holly s". ("LEGO" stays: "LEGO Ninjago" lists
    are the 2011 series, plain "Ninjago" ones are often the 2019 reboot or Dragons Rising.)"""
    t = (title or "").lower().replace("&", " and ")
    t = re.sub(r"['’`]", "", t)
    t = re.sub(r"[^\w\s]", " ", t)
    words = [w for w in t.split() if w not in ("the", "a")]
    while words and words[-1] in ("series", "item", "items", "podcast", "dub", "dubbed", "official"):
        words.pop()
    return "".join(words)


def clean_english_cartoon_title(title: str) -> str:
    """"PAW Patrol | Full Episodes | Cartoons for Kids" -> "PAW Patrol"; "" for generic names
    ("Cartoons for Kids", "Nursery Rhymes") and titles in Arabic letters."""
    t = (title or "").strip()
    if has_arabic(t) or _NOT_A_CARTOON_SERIES.search(t) or re.search(r"\b(?:movie|film|trailer|game\s*play)\b", t, re.I):
        return ""
    t = re.split(r"\s*[|│｜•:]\s*|\s+[-–—]\s+", t)[0]
    t = _EN_NOISE.sub(" ", t)
    t = re.sub(r"[^\w\s&'!.-]", " ", t)          # emojis, brackets
    t = re.sub(r"\s+", " ", t).strip(" .-!&'")
    if not t or _EN_GENERIC.match(t) or len(t) < 3:
        return ""
    return t
