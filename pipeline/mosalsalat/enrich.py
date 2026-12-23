"""What the assembled series can still learn from their own names, videos and each other:
where a foreign series is from, whether it is dubbed, tidier names, the cast its uploads name,
finer genres, sorted programmes, and the same series listed under two names.

Every step works on the list of series ``build.assemble`` made, plus "clues" per series id:
{"lists": playlist titles, "videos": video titles, "texts": descriptions, "original": names,
 "origin": countries TMDB / elCinema give, "names": other Arabic names they give}.
"""
from __future__ import annotations

import collections
import re

from .arabic import has_arabic, normalize
from .learn import learn_genres
from .names import file_section, hand_names, known_dramas
from .parsing import KIND_CARTOON, KIND_SERIES, KIND_SHOW, series_key, show_genre

ARAB = {"SY", "EG", "JO", "LB", "PS", "KW", "SA", "AE", "QA", "BH", "OM", "YE", "IQ", "MA", "TN", "DZ", "LY", "SD", "MR"}

# ---------------------------------------------------------------------------
# Where a foreign series is from
# ---------------------------------------------------------------------------
_NATIONS = {"TR": "تركي|تركيه", "IN": "هندي|هنديه", "KR": "كوري|كوريه", "CN": "صيني|صينيه", "IR": "ايراني|ايرانيه",
            "MX": "مكسيكي|مكسيكيه", "BR": "برازيلي|برازيليه", "CO": "كولومبي|كولومبيه", "AR": "ارجنتيني|ارجنتينيه",
            "VE": "فنزويلي|فنزويليه", "ES": "اسباني|اسبانيه", "PK": "باكستاني|باكستانيه", "JP": "ياباني|يابانيه",
            "PH": "فلبيني|فلبينيه", "TH": "تايلندي|تايلنديه|تايلاندي"}
_NATION = {w: c for c, words in _NATIONS.items() for w in words.split("|")}
_NATION_RE = re.compile(
    r"(?:^|\s)(?:ال)?(?:مسلسل|مسلسلات|دراما|سلسله|حلقات)\s+(?:\S+\s+)?(?:ال)?(%s)(?=\s|$)|(?:^|\s)(?:ال)?(%s)\s+(?:و\s*)?(?:ال)?(?:مدبلج|مترجم|كامل)"
    % ("|".join(_NATION), "|".join(_NATION)))
# (Not with re.I: there a plain "i" matches the Turkish "ı".)
_SCRIPTS = [("TR", re.compile(r"[Bb][öoÖO][lL][üuÜU][mM]\b|[şğıİŞĞ]")), ("IN", re.compile(r"[\u0900-\u097F]")),
            ("KR", re.compile(r"[\uAC00-\uD7AF]")), ("CN", re.compile(r"[\u4E00-\u9FFF]"))]


_BARE_NATIONS = {"ال" + w for w in _NATION}   # "الصيني" is what was left of a list's name


def _share(rx: re.Pattern, texts: list[str]) -> float:
    return sum(1 for t in texts if rx.search(t or "")) / len(texts) if texts else 0.0


def nations_named(texts: list[str]) -> list[str]:
    """"المسلسل التركي ..." -> TR. The word alone isn't enough ("شطة هندي" is Egyptian)."""
    out: list[str] = []
    for t in texts:
        for m in _NATION_RE.finditer(normalize(t or "")):
            c = _NATION[m.group(1) or m.group(2)]
            if c not in out:
                out.append(c)
    return out


def foreign_origin(series: dict, clue: dict) -> list[str]:
    """The country of a series made outside the Arab world, or [] when nothing says so."""
    by_hand = file_section("origin").get(series_key(series["title"]))
    if by_hand:
        return [by_hand] if by_hand not in ARAB else []
    known = clue.get("origin") or []
    if any(c in ARAB for c in known):
        return []
    if series["kind"] != KIND_SERIES:
        return known[:2]
    said = _origin_said(clue)
    if said:
        return said   # the uploads' own words, over a namesake an outside source found
    if known and known[0] not in _NATIONS.keys() - {"JP"} and not series.get("audio"):
        return []     # "شارع 9" isn't an American series: nothing says it is dubbed or subtitled
    return known[:2]


def _origin_said(clue: dict) -> list[str]:
    videos = clue.get("videos") or []
    lists = clue.get("lists") or []
    if any(_SCRIPTS[0][1].search(t or "") for t in lists):
        return ["TR"]
    for country, rx in _SCRIPTS:
        if _share(rx, videos) >= 0.4:
            return [country]
    named = nations_named(lists)
    if len(named) == 1:
        return named
    counts = collections.Counter(c for t in videos for c in nations_named([t]))
    if counts and counts.most_common(1)[0][1] >= 0.3 * len(videos):
        return [counts.most_common(1)[0][0]]
    return []


CHANNEL_SHARE = 0.8   # of a channel's series whose origin is known, this many from one country:
CHANNEL_KNOWN = 4     # (at least this many) its other foreign-looking series are from there too


def set_origins(series: list[dict], clues: dict[str, dict]) -> collections.Counter:
    """Foreign series get their own country instead of their channel's."""
    done: collections.Counter = collections.Counter()
    channels: dict[str, collections.Counter] = collections.defaultdict(collections.Counter)
    unknown = []
    for s in series:
        if s["kind"] == KIND_SHOW:
            continue
        clue = clues.get(s["id"], {})
        origin = foreign_origin(s, clue)
        if origin:
            s["countries"] = origin
            done[origin[0]] += 1
        if s["kind"] != KIND_SERIES:
            continue
        if origin:
            channels[s["channelId"]][origin[0]] += 1
        elif clue.get("arab"):
            channels[s["channelId"]]["arab"] += 1
        else:
            unknown.append(s)
    for s in unknown:
        c = channels.get(s["channelId"])
        top, n = c.most_common(1)[0] if c else ("arab", 0)
        if top != "arab" and n >= CHANNEL_KNOWN and n >= CHANNEL_SHARE * sum(c.values()):
            s["countries"] = [top]
            done[top] += 1
        elif s.get("audio") == DUBBED:
            s["countries"] = []   # dubbed: certainly not from the channel's own country
    return done


# ---------------------------------------------------------------------------
# Dubbed, subtitled or in its own language
# ---------------------------------------------------------------------------
DUBBED, SUBTITLED, ORIGINAL = "dub", "sub", "orig"
_DUB = re.compile(r"مدبلج|دبلج|دوبلاج|دوبلاچ|arabic dub|dubbed|بالعربيه|بالعربي(?:\s|$)", re.I)
_SUB = re.compile(r"مترجم|ترجمه|subtitle|\bsubbed\b|\bsub\b|sous.?titr", re.I)


def is_dubbed_text(text: str) -> bool:
    return bool(_DUB.search(normalize(text or "") + " " + (text or "")))


def audio_of(lists: list[str], videos: list[str]) -> str | None:
    """What the uploads say: most videos first, then the list's name. None: nothing said."""
    def norm(t: str) -> str:
        return normalize(t or "") + " " + (t or "")
    vids = [norm(t) for t in videos]
    dub, sub = _share(_DUB, vids), _share(_SUB, vids)
    if max(dub, sub) >= 0.3:
        return DUBBED if dub >= sub else SUBTITLED
    for t in map(norm, lists):
        if _DUB.search(t):
            return DUBBED
        if _SUB.search(t):
            return SUBTITLED
    turkish = _SCRIPTS[0][1]
    if videos and sum(1 for t in videos if turkish.search(t or "") and not has_arabic(t)) >= 0.6 * len(videos):
        return ORIGINAL
    return None


AUDIO_KNOWN = 5       # a channel's labelled series from one country, at least...
AUDIO_SHARE = 0.85    # ...and this many of them alike: its other series from there are the same


def fill_audio(series: list[dict], clues: dict[str, dict]) -> int:
    """Dubbed or subtitled, for foreign dramas whose titles don't say: their descriptions, else
    what their channel posts from that country (Huace Croton's Chinese dramas are subtitled),
    else names.yaml (Zee Alwan's Indian ones are dubbed)."""
    foreign = [s for s in series if s["kind"] == KIND_SERIES and s["countries"] and s["countries"][0] not in ARAB]
    filled = 0
    for s in foreign:
        if not s.get("audio"):
            clue = clues.get(s["id"], {})
            videos = [t for t in clue.get("videos") or [] if t]
            if said := audio_of([t for t in clue.get("texts") or [] if t], []):
                s["audio"] = said
            elif videos and not any(map(has_arabic, videos)) and s["countries"][0] == "TR" and _share(_SCRIPTS[0][1], videos) >= 0.3:
                s["audio"] = ORIGINAL
            filled += bool(s.get("audio"))
    usual: dict[tuple[str, str], collections.Counter] = collections.defaultdict(collections.Counter)
    for s in foreign:
        if s.get("audio"):
            usual[(s["channelId"], s["countries"][0])][s["audio"]] += 1
    by_hand = file_section("audio")
    for s in foreign:
        if s.get("audio"):
            continue
        c = usual.get((s["channelId"], s["countries"][0]))
        top, n = c.most_common(1)[0] if c else (None, 0)
        if n >= AUDIO_KNOWN and n >= AUDIO_SHARE * sum(c.values()):
            s["audio"] = top
        elif s["channelId"] in by_hand:
            s["audio"] = by_hand[s["channelId"]]
        filled += bool(s.get("audio"))
    return filled


# ---------------------------------------------------------------------------
# An old series uploaded again
# ---------------------------------------------------------------------------
def is_rerun(year: int | None, seasons: list[int], season_uploads: list[int], upload_year) -> bool:
    """Its latest season began to be uploaded long after it was made ("زمن البرغوث", 2012): the
    channel is posting it again, so it isn't "airing". A yearly series has a season per year."""
    if not year or not season_uploads:
        return False
    return upload_year(min(season_uploads)) - year > max([len(seasons)] + [n for n in seasons if n <= 40]) + 1


# ---------------------------------------------------------------------------
# Names of people
# ---------------------------------------------------------------------------
_CONNECT = {"و", "مع", "بطوله", "النجم", "النجمه", "للنجم", "للنجمه", "الفنان", "الفنانه", "النجوم", "تمثيل", "نجوم", "ل", "للفنان",
            "للفنانه", "القدير", "الكبير", "الراحل", "تقديم", "الدكتور", "الدكتوره", "دكتور", "د", "للدكتور", "الشيخ", "الرائد",
            "الرايد", "الاعلامي", "الاعلاميه", "الكابتن", "المهندس", "الشاعر", "المطرب", "المطربه"}
_COLLECTION = {"اجمل", "افضل", "اقوي", "اروع", "ادوار", "لقاءات", "لقاء", "مقابلات", "مقابله", "افلام", "اعمال", "سهره", "حفل", "حفله", "قصه"}


class People:
    """The actors the outside sources know, found by name in a text."""

    def __init__(self, names):
        self.known: dict[tuple[str, ...], str] = {}
        for name in names:
            words = tuple(normalize(name).split())
            if 2 <= len(words) <= 4 and has_arabic(name):
                self.known.setdefault(words, name)

    def spans(self, text: str) -> list[tuple[int, int, str]]:
        """(first word, last word + 1, name), in order, of [text] split into normalized words."""
        words = normalize(text or "").split()
        out, i = [], 0
        while i < len(words):
            for n in (4, 3, 2):
                got = tuple(words[i:i + n])
                if len(got) < n:
                    continue
                name = self.known.get(got)
                if name is None and got[0].startswith("و") and len(got[0]) > 3:   # "وميرفت أمين"
                    name = self.known.get((got[0][1:],) + got[1:])
                if name:
                    out.append((i, i + n, name))
                    i += n
                    break
            else:
                i += 1
        return out

    def names(self, text: str) -> list[str]:
        return list(dict.fromkeys(n for _, _, n in self.spans(text)))


MAX_CAST = 10


def cast_from_uploads(title: str, clue: dict, people: People) -> list[str]:
    """The actors its lists, descriptions and videos name. Nobody whose name is the title's
    own (a biography), and nobody a single video among many mentions."""
    own = set(people.names(title)) if len(normalize(title).split()) <= 4 else set()
    votes: collections.Counter = collections.Counter()
    order: dict[str, int] = {}
    for t in clue.get("lists", []) + clue.get("texts", []):
        for n in people.names(t):
            votes[n] += 100
            order.setdefault(n, len(order))
    videos = clue.get("videos") or []
    for t in videos:
        for n in people.names(t):
            votes[n] += 1
            order.setdefault(n, len(order))
    need = max(2, 0.3 * len(videos))
    return [n for n in sorted(order, key=order.get) if votes[n] >= need and n not in own][:MAX_CAST]


# ---------------------------------------------------------------------------
# Tidier names
# ---------------------------------------------------------------------------
_TAIL = re.compile(
    r"\s+(?:(?:ال)?نسخه\s+(?:ال)?(?:اصليه|تركيه|كامله)|(?:ال)?نسخه بدقه محسنه.*|بدقه محسنه.*|باستخدام الذكاء الاصطناعي|دبلجه عربيه|"
    r"مدبلج(?:ه)?(?: (?:بالعربيه|بالعربي|عربي|للعربيه))?|(?:تركي )?(?:و\s?)?مترجم(?:ه)?(?: (?:بالعربيه|للعربيه|عربي))?|"
    r"دقه عاليه|بدقه عاليه|جوده عاليه|بجوده(?: عاليه)?|بحله(?: \S+)?|(?:ال)?نسخه (?:ال)?(?:طويله|انكليزيه|انجليزيه|محسنه.*)|صوت وصوره|اقوي دراما \S+|كلاسيكيات الصيف|عرض اول|كامله طويله)$")
_HEAD = re.compile(r"^(?:سلسله (?!قصص|افلام|حلقات|مسرحيات)|برامج رمضان|شاهد الان مسل?سل?سل|مسالسل|سيتكوم|المسلسل|(?:ال)?دراما (?:ال)?(?:صينيه|تركيه|كوريه|هنديه)|"
                   r"الصيني|الارجنتيني|ارجنتيني|البرنامج الديني|بصيغه)\s+(?=\S)")
_LATIN_WORD = re.compile(r"[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ0-9'’.]*")
_GLUED = re.compile(r"(?<=[\u0621-\u064A])(?=[A-Za-zÀ-ÿ])|(?<=[A-Za-zÀ-ÿ])(?=[\u0621-\u064A])")
_LEAVES_OPEN = {"قصه", "حياه", "عالم", "سيره", "مع", "في", "من", "الي", "عن", "علي", "رحله", "مذكرات", "فوازير", "حكايات", "برنامج",
                "عوده", "ابن", "بنت", "ابو", "ام", "مسرحيه", "مسرحيات", "افلام", "سهره", "مسلسلات", "اعمال", "انا", "هي", "هو", "شعراء"}


def _cut(title: str, start: int, end: int) -> str:
    """Words [start:end] of a title, when its normalized form has the same words."""
    return " ".join(title.split()[start:end]).strip(" -–—|:،,.!؟?/\\") if start < end else ""


def tidy_title(title: str, people: People, cast=(), known: set[str] = frozenset(), kind: str = KIND_SERIES) -> str:
    """A name without what uploaders add: actors' names, "نسخة أصلية", "مدبلج", the same words
    twice, Latin words beside the Arabic name. [known]: keys of names an outside source gives."""
    if not has_arabic(title) or series_key(title) in known:
        return title
    t = re.sub(r"\s+", " ", _GLUED.sub(" ", re.sub(r"[\u200e\u200f\u202a-\u202e]|\*{2,}", " ", title))).strip()
    if kind != KIND_CARTOON:
        words = t.split()
        arabic = [w for w in words if has_arabic(w)]
        if len(arabic) >= 2 and len(arabic) < len(words) and "(" not in t:
            latin = [w for w in words if _LATIN_WORD.fullmatch(w)]
            if latin and (_LATIN_WORD.fullmatch(words[0]) or _LATIN_WORD.fullmatch(words[-1])):
                t = " ".join(w for w in words if w not in latin)
    for _ in range(3):
        before = t
        words = t.split()
        norm = [normalize(w) for w in words]
        if not all(norm) or any(" " in w for w in norm):
            break   # signs or numbers between the words: leave the rest alone
        joined = " ".join(norm)
        m = _TAIL.search(joined)
        if m and m.start() > 1:
            t = _cut(t, 0, len(joined[:m.start()].split()))
            continue
        if kind != KIND_CARTOON and (m := _HEAD.match(joined)):
            t = _cut(t, len(joined[:m.end()].split()), len(words))
            continue
        for n in range(len(norm) // 2, 1, -1):   # "عائلة ضد عائلة عائلة ضد عائلة", "سكتم بكتم 4 سكتم بكتم"
            if norm[:n] != norm[-n:]:   # (one word twice is a name: "وراك وراك")
                continue
            middle = norm[n:-n]
            if not middle or (len(middle) == 1 and middle[0].isdigit()):
                t = _cut(t, 0, len(norm) - n)
                break
        if t != before:
            continue
        t = _without_actors(t, norm, people, cast)
        if t == before:
            break
    return t if len(normalize(t)) >= 2 else title


def _without_actors(title: str, norm: list[str], people: People, cast) -> str:
    """"الضوء الأسود صلاح قابيل سناء جميل" -> "الضوء الأسود"."""
    if "(" in title or norm[0] in _COLLECTION:   # "أجمل أدوار الفنان يوسف عيد" is about them
        return title
    spans = people.spans(" ".join(norm))
    if not spans:
        return title
    # The run of names at the end, back to where the title proper stops.
    start, count = len(norm), 0
    for a, b, _ in reversed(spans):
        if any(w not in _CONNECT for w in norm[b:start]) and start != len(norm):
            break
        if start == len(norm) and any(w not in _CONNECT and len(norm) - b > 2 for w in norm[b:]):
            break
        if start == len(norm) and b < len(norm) and len(spans) < 2:
            break   # one name, then other words: part of the title
        start, count = a, count + 1
    while start > 0 and (norm[start - 1] in _CONNECT or (norm[start - 1] == "من" and norm[start:start + 1] == ["تقديم"])):
        start -= 1
    if not count or start == 0 or norm[start - 1] in _LEAVES_OPEN:
        return title
    in_cast = {normalize(c) for c in cast}
    one = next((n for a, b, n in spans if a >= start), None)
    if count == 1 and normalize(one or "") not in in_cast and start < 2:
        return title   # "أسطورة بروس لي": one name, not known to act in it
    return _cut(title, 0, start) or title


def tidy_titles(series: list[dict], clues: dict[str, dict], people: People) -> int:
    """[tidy_title] for all, except where only the names told two works apart: "الكاميرا الخفية
    مع إبراهيم نصر" and "... مع فؤاد المهندس", or two "ألف ليلة وليلة" with other actors."""
    new: dict[int, str] = {}
    at: dict[str, list[int]] = collections.defaultdict(list)
    for i, s in enumerate(series):
        if not s.get("lang"):
            known = {series_key(n) for n in clues.get(s["id"], {}).get("names") or [] if n}
            title = tidy_title(s["title"], people, s.get("cast") or [], known, s["kind"])
            if title != s["title"]:
                new[i] = title
        at[series_key(new.get(i, s["title"]))].append(i)

    def others(i: int) -> bool:
        s, mine = series[i], set(series[i].get("cast") or [])
        for j in at[series_key(new[i])]:
            o = series[j]
            if j == i or o["kind"] != s["kind"]:
                continue
            if s["kind"] == KIND_SHOW:
                a, b = (normalize(x["title"]).partition(" مع ")[2] for x in (s, o))
                if a and b and a != b:
                    return True
            elif mine and o.get("cast") and not mine & set(o["cast"]):
                return True
        return False

    renamed = 0
    for i in [i for i in new if not others(i)]:
        s = series[i]
        s["title"] = new[i]
        renamed += 1
    return renamed


# ---------------------------------------------------------------------------
# Finer genres, from the story
# ---------------------------------------------------------------------------
_STORY: list[tuple[str, re.Pattern]] = [(g, re.compile(r"(?<!\S)(?:[وفبلك]?(?:ال)?|لل)?(?:%s)" % p)) for g, p in [
    ("romance", r"قصه حب|قصص حب|علاقه حب|علاقه عاطفيه|(?:ي|ت)قع(?:ان|ون)? في (?:حب|غرام)|وقع(?:ت)? في (?:حب|غرام)|حب(?:يب|يبت|ها|هم)ا? الاول|"
                r"العشق|الغرام|حبيبته|حبيبها|رومانس"),
    ("crime", r"جريمه قتل|جرائم|عصابه|عصابات|تجاره المخدرات|تجار المخدرات|مخدرات|ضابط (?:ال)?شرطه|المباحث|لغز مقتل|مقتل |القاتل|"
              r"تهريب|السجن ظلما|تشويق"),
    ("history", r"العصر (?:ال)?(?:عباسي|اموي|مملوكي|فاطمي|عثماني|ايوبي|جاهلي)|الدوله (?:ال)?(?:عباسيه|امويه|عثمانيه|فاطميه|ايوبيه)|"
                r"الاحتلال|الاستعمار|الانتداب|القرن (?:ال)?(?:ثامن|تاسع|سابع|سادس|خامس|عاشر|ثاني|ثالث|رابع)|السلطان |سلاطين|المماليك|"
                r"الحرب العالميه|شخصيه تاريخيه|احداث تاريخيه|سيره حياه|السيره الذاتيه|ثلاثينيات|اربعينيات|عشرينيات"),
    ("family", r"(?:ال|ل)?(?:اسره|عائله|عايله) (?:مكونه|من|كبيره|مصريه|سوريه|متوسطه|فقيره|ثريه|بسيطه)|افراد (?:ال)?(?:اسره|عائله|عايله)|"
               r"مشاكل (?:ال)?(?:اسره|عائله|عايله|اسريه|عائليه|عايليه)|تربيه (?:ال)?(?:ابناء|اولاد|اطفال)|(?:ال)?(?:حياه|علاقات) (?:ال)?(?:اسريه|عائليه|عايليه|زوجيه)"),
    ("comedy", r"(?:اطار|قالب|مواقف|بشكل|باسلوب) (?:\S+ )?(?:كوميدي|كوميديه|ساخر|ساخره|طريفه|مضحكه|فكاهي)|سيتكوم|فكاهي"),
    ("action", r"مطاردات|مطارده|معارك|اكشن|يحارب العصابات"),
    ("fantasy", r"قوي خارقه|قوه خارقه|قدرات خارقه|(?:ال)?جن |السحر |ساحره |مصباح سحري|خيال علمي"),
    ("political", r"مخابرات|الموساد|جاسوس|تجسس|الثوره |المقاومه "),
    ("social", r"قضايا (?:ال)?(?:مجتمع|اجتماعيه)|المجتمع (?:ال)?(?:مصري|سوري|خليجي|عراقي|اردني)|مشاكل اجتماعيه|القضايا الاجتماعيه"),
]]
_PLAIN = {"drama", "soap"}
MAX_GENRES = 4


def story_genres(genres: list[str], overview: str | None, title: str, kind: str) -> list[str]:
    """Genres its story gives away, added after the ones known. Two at most, dramas only."""
    if kind != KIND_SERIES or not (overview or title):
        return genres
    blob = normalize(overview or "") + " " + normalize(title)
    scored = [(len(rx.findall(blob)), g) for g, rx in _STORY]
    extra = [g for n, g in sorted(scored, key=lambda x: -x[0]) if n and g not in genres]
    room = max(0, MAX_GENRES - len(genres))
    return genres + extra[:min(2, room)]


# ---------------------------------------------------------------------------
# Programmes: sorted, and what isn't one
# ---------------------------------------------------------------------------
_OFFICIAL = re.compile(
    r"(?:الرييس السيسي|السيد الرييس|الرييس عبد ?الفتاح|رييس الوزراء|مجلس الوزراء|مجلس النواب|موتمر صحفي|البيان الوزاري|مشروعي? قانون|"
    r"النشرات? (?:ال)?(?:رييس|جوي|اخباري)|الانتخابات الرياسيه|للانتخابات|القمه العربيه|القمه الخليجيه|زياره (?:رييس|سمو|ولي|الملك|جلاله)|"
    r"كلمه (?:الرييس|رييس|سمو|جلاله|سياده)|مراسم|جلسه (?:مجلس|البرلمان)|جلسات (?:مجلس|البرلمان)|حفل تخرج|اخبار (?:ال)?(?:ساعه|يوم)|"
    r"موجز (?:ال)?(?:انباء|اخبار)|نشره|الاجتماعات السنويه|بيان (?:ال)?(?:قوات|جيش)|اصطفاف|في ذمه الله|"
    r"مجلس (?:الشوري|الامه|الشعب|الشيوخ|الاعيان|المستشارين)|البرلمان(?! و ?الناس)(?:\s|$)|جلسه الافتتاح|القمه (?:ال)?\S+ (?:ال)?(?:عربيه|خليجيه|اسلاميه|اقتصاديه)|"
    r"موتمر (?:ال)?(?:مناخ|اقتصادي|صحافي|دعم)|الموتمر (?:ال)?(?:اقتصادي|صحافي|وطني|القومي)|افتتاح (?:محطه|المشروعات|مشروعات|مشروع|عدد)|"
    r"الرساله اليوميه للحج|القداس|حصاد (?:الحكومه|الوزاره)|خطاب (?:الملك|الرييس|العرش|سمو))")
_SINGLE_GUEST = re.compile(r"^(?:استضاف(?:ه|ات)|مقابل(?:ه|ات)|لقاء(?:ات)?|حوار|ظهور|ضيف)\s+(?!علي\s)\S+\s+\S+")
GUEST_EPISODES = 12


def is_not_a_programme(series: dict) -> bool:
    """News, official speeches and ceremonies, or a few clips of one guest: nothing to follow."""
    if series.get("kind") != KIND_SHOW or series.get("tmdbId"):
        return False
    t = normalize(series["title"])
    if _OFFICIAL.search(t):
        return True
    return bool(_SINGLE_GUEST.search(t)) and sum(len(se["episodes"]) for se in series["seasons"]) <= GUEST_EPISODES


_SORTS: list[tuple[str, re.Pattern]] = [(g, re.compile(p, re.I)) for g, p in [
    ("religious", r"(?:^|\s)(?:ال)?(?:شيخ|شيوخ|قران|قرانيه|اسلام|اسلاميه|فقه|عقيده|توحيد|حديث نبوي|احاديث|صحابه|خلفاء|انبياء|نبي|رسول|سيره نبويه|"
                  r"خطب|خطبه|خطبه الجمعه|ايمان|ايمانيه|صلاه|عمره|مناظرات?|تلاوه|اذكار|ادعيه|دعاه|فتاوي|ذاكر نايك|داعيه|سور|سوره|وعظ|مواعظ|العوضي|"
                  r"حسينيه|رمضانيات|سنه النبويه|اهل السنه|اصول السنه|مصطلح الحديث|شرح (?:كتاب|منظومه|احكام|اصول|المحرر|نخبه)|اسماء الله|ليطمين قلبي)(?=\s|$)|ﷺ|صلي الله عليه"),
    ("music", r"(?:^|\s)(?:ال)?(?:اغاني|اغنيه|اغنيات|حفل|حفله|حفلات|طرب|طربيات|موسيقي|موسيقيه|البوم|كليبات|كليب|انشوده|اناشيد|غناء|موال|مواويل|كوكتيل|"
              r"عندليب|دندنه|جلسات|تراتاتا|تاراتاتا)(?=\s|$)|the voice|songs?\b"),
    ("theatre", r"(?:^|\s)(?:ال)?(?:مسرحيه|مسرحيات|مسرح|تياترو|سكتشات|اسكتشات|سكتش)(?=\s|$)"),
    ("cooking", r"(?:^|\s)(?:ال)?(?:مطبخ|مطبخي|شيف|طبخ|طبخات|طبخه|طباخ|اكل|اكله|اكلات|وصفه|وصفات|حلويات|تحليه|سفره|لقمه|شاف|كعك|مخبوزات|ماكولات)(?=\s|$)|p[âa]tissier|top chef"),
    ("sports", r"(?:^|\s)(?:ال)?(?:كوره|كره قدم|رياضه|رياضي|رياضيه|ملعب|ملاعب|دوري|كاس|مباراه|مباريات|هجن|رالي|فروسيه|بطوله|مدرب|حارس|فورمه|سباق|سباقات|"
               r"فنون القتاليه|منتخب|سوبر)(?=\s|$)"),
    ("health", r"(?:^|\s)(?:ال)?(?:صحه|صحتك|طبيب|طبيه|طبي|طب|عياده|كلينيك|علاج|امراض|مرض|رشاقه|رجيم|دايت|تغذيه|كورونا|جراحه|وسواس|نفسيه)(?=\s|$)"),
    ("education", r"(?:^|\s)(?:ال)?(?:تعليم|تعلم|كورس|كورسات|دروس|درس|محادثه|لغه|لغات|انجليزيه|المانيه|فيزياء|كيمياء|رياضيات|ثانويه|منهج|محاضره|محاضرات|النحو|قواعد النحو|"
                  r"شرح|اكسل|تنميه بشريه|بناء الشخصيه|مهارات)(?=\s|$)"),
    ("kidsshow", r"(?:^|\s)(?:ال)?(?:اطفال|اطفالنا|طيور الجنه|سمسم|بوجي|حواديت|صغار|ارنوب|بيبي)(?=\s|$)"),
    ("competition", r"(?:^|\s)(?:ال)?(?:مسابقه|مسابقات|تحدي|تحديات|جايزه|جوايز|مقلب|مقالب|كاميرا (?:ال)?خفيه|كاميرا مخفيه|كاميرا كاشي|فرصه|يربح|من سيربح|متسابقين|"
                    r"قسمه ونصيب|حروف|كنز|المليار|تيلي ماتش|اسيله|سين جيم)(?=\s|$)"),
    ("documentary", r"(?:^|\s)(?:ال)?(?:وثايقي|وثايقيه|تاريخ|حضاره|حضارات|اثار|شاهد علي العصر|استكشاف|ناشونال|اسرار|ذاكره|ارشيف|تراث|رحله|رحلات|سفر|"
                    r"سياحه|طبيعه|حيوانات|كوارث)(?=\s|$)"),
    ("political", r"(?:^|\s)(?:ال)?(?:سياسه|سياسي|سياسيه|راي عام|توقيت مصر|اقتصاد|اقتصاديه|اخبار|حدث|ملفات|قضيه|برلمان|حكومه|ثوره|داعش)(?=\s|$)"),
    ("morning", r"(?:^|\s)(?:ال)?(?:هذا الصباح|حديث الصباح|صباح (?!قباني|فخري|تروي)(?=\S)\S+|صباحك|صباحيات|صباحكم|نهار جديد|صباحي|يسعد صباحك|دنيا يا دنيا|حلوه يا دنيا)(?=\s|$)"),
    ("comedy", r"(?:^|\s)(?:ال)?(?:نكت|ضحك|كوميدي|كوميديا|كوميديه|ساخر|ستاند اب|مضحك|مضحكه|سكوت هنسمع)(?=\s|$)|stand.?up"),
    ("talk", r"(?:^|\s)مع\s+\S+|(?:^|\s)(?:ال)?(?:توك شو|حوار|حوارات|لقاء|لقاءات|بودكاست|ضيف|ضيوف|سهره|ليوان|صالون|ستوديو|استوديو|مقابله|مقابلات|"
             r"مساء|اعترافات|بصراحه|مواجهه|اعلامي|اعلاميه|قهوه|ديوانيه|ديوان|القاهره)(?=\s|$)|podcast|talk"),
]]
_SAID_SORTS = {w: g for g, words in {
    "talk": "حواري حواريه", "competition": "مسابقات العاب تنافسي مقالب", "religious": "ديني دينيه دعوي ايماني", "cooking": "طبخ",
    "comedy": "كوميدي فكاهي ساخر", "documentary": "وثايقي تاريخي سياحي", "social": "اجتماعي انساني خيري", "sports": "رياضي",
    "health": "صحي طبي", "education": "تعليمي تثقيفي", "political": "سياسي اخباري اقتصادي", "kidsshow": "اطفال للاطفال",
    "music": "غنايي فني موسيقي", "morning": "صباحي",
}.items() for w in words.split()}
_SAID_SORT = re.compile(r"(?:^|\s)(?:و|ال)?(?:برنامج|سلسله)\s+(?:(?:تلفزيوني|تليفزيوني|يومي|اسبوعي|عربي|رمضاني|منوع)\s+){0,3}(?:ال)?("
                        + "|".join(_SAID_SORTS) + r")(?=\s|$)")
OTHER_SHOW = "variety"
VIDEO_SHARE = 0.35


def sort_programme(series: dict, clue: dict) -> str | None:
    """What kind of programme: its name first, then what most of its videos or its
    description say. None when nothing does."""
    title = normalize(series["title"])
    names = [title] + [normalize(t) for t in clue.get("lists", [])[:3]]
    for text in names:
        first = show_genre(text)
        if first and first != "talk":
            return first
        for g, rx in _SORTS:
            if rx.search(text):
                return g
    videos = [normalize(t) for t in (clue.get("videos") or [])[:60]]
    best: tuple[float, str] | None = None
    for g, rx in _SORTS:
        share = _share(rx, videos)
        if share >= VIDEO_SHARE and (best is None or share > best[0]) and len(videos) >= 3:
            best = (share, g)
    if best:
        return best[1]
    about = normalize(series.get("overview") or "")
    if m := _SAID_SORT.search(about):   # "برنامج حواري يقدمه ..."
        return _SAID_SORTS[m.group(1)]
    for g, rx in _SORTS:
        if len(rx.findall(about)) >= (2 if g != "talk" else 1):
            return g
    return None


def sort_programmes(series: list[dict], clues: dict[str, dict]) -> collections.Counter:
    """Gives every programme its sort; what its channel mostly shows decides for the silent ones."""
    channels: dict[str, collections.Counter] = collections.defaultdict(collections.Counter)
    silent = []
    for s in series:
        if s["kind"] != KIND_SHOW:
            continue
        if s["genres"] and s["genres"][0] != "talk":
            channels[s["channelId"]][s["genres"][0]] += 1
            continue
        sort = sort_programme(s, clues.get(s["id"], {}))
        if sort:
            s["genres"] = [sort] + [g for g in s["genres"] if g not in ("talk", sort)]
            channels[s["channelId"]][sort] += 1
        else:
            silent.append(s)
    for s in silent:
        c = channels.get(s["channelId"])
        top, n = c.most_common(1)[0] if c else ("", 0)
        ok = n >= 4 and n >= 0.7 * sum(c.values()) and top not in ("competition", "documentary")
        s["genres"] = [top if ok else OTHER_SHOW] + [g for g in s["genres"] if g != "talk"]
    return collections.Counter(s["genres"][0] for s in series if s["kind"] == KIND_SHOW)


_IS_A_SERIES = re.compile(r"(?:^|\s)(?:ال)?مسلسل(?=\s|$)|(?:^|\s)(?:و)?(?:تدور|يدور) (?:ال)?(?:احداث|قصه|حكايه)|في اطار (?:درامي|كوميدي|اجتماعي)")
_IS_A_PROGRAMME = re.compile(r"(?:^|\s)(?:و|ال|بال|لل)?(?:برنامج|برامج|حلقات حواريه|فوازير|مسابقات|مقدم|يقدمه|تقدمه|يستضيف|تستضيف|سلسله وثايقيه|مسرحيه)(?=\s|$)")


def series_among_programmes(series: list[dict], clues: dict[str, dict]) -> list[str]:
    """Dramas filed as programmes ("السلطانة كوسم" on a channel of programmes): their story, list and
    videos speak of a "مسلسل", nothing of a programme. They move to the series."""
    moved = []
    for s in series:
        if s["kind"] != KIND_SHOW or s["genres"][:1] not in ([], ["talk"], ["variety"]):
            continue
        clue = clues.get(s["id"], {})
        known = bool(hand_names(s["title"])) or series_key(s["title"]) in known_dramas()   # (names.yaml)
        lists = " ".join(normalize(t) for t in (clue.get("lists") or [])[:3])
        about = normalize(s.get("overview") or "")
        videos = [normalize(t) for t in (clue.get("videos") or [])[:40]]
        if _IS_A_PROGRAMME.search(f"{normalize(s['title'])} {lists} {about}") or _share(_IS_A_PROGRAMME, videos) > 0.05:
            continue
        named = _share(re.compile(r"(?:^|\s)(?:ال)?مسلسل(?=\s|$)"), videos) >= 0.5 or re.search(r"(?:^|\s)مسلسل\s", lists)
        if len(videos) >= 4 and (known or named or (_IS_A_SERIES.search(about) and s.get("tmdbId"))):
            s["kind"], s["genres"] = KIND_SERIES, ["drama"] + [g for g in s["genres"] if g not in ("talk", "variety", "drama")]
            s.pop("logo", None)
            moved.append(s["title"])
    return moved


# Programmes nothing is said about are often one event's coverage: only the sorts with words of
# their own are learned, and more surely than the dramas' genres.
LEARNED_SHOWS = {"religious", "cooking", "competition", "kidsshow", "health", "fawazir"}
SHOW_PRECISION = 0.93


def learn(series: list[dict], clues: dict[str, dict]) -> collections.Counter:
    """Genres for the dramas that are only "drama" and the programmes that are only "variety" (learn.py)."""
    given: collections.Counter = collections.Counter()
    dramas = [(s, clues.get(s["id"], {})) for s in series if s["kind"] == KIND_SERIES]
    for i, genres in learn_genres(dramas, lambda s: not set(s["genres"]) - _PLAIN).items():
        dramas[i][0]["genres"] = (dramas[i][0]["genres"] or ["drama"]) + genres
        given.update(genres)
    shows = [(s, clues.get(s["id"], {})) for s in series if s["kind"] == KIND_SHOW]
    for i, genres in learn_genres(shows, lambda s: s["genres"][:1] == [OTHER_SHOW], most=1, precision=SHOW_PRECISION,
                                  only=LEARNED_SHOWS, channel=False).items():
        shows[i][0]["genres"] = genres + [g for g in shows[i][0]["genres"] if g not in (OTHER_SHOW, *genres)]
        given.update(genres)
    return given


# ---------------------------------------------------------------------------
# What to say about a title nobody describes
# ---------------------------------------------------------------------------
BOILERPLATE = 3       # series of one channel "described" by the same words: the channel's own text


_CHANNEL_TALK = re.compile(
    r"^(?:\S+ )?(?:اشترك|اشتركوا|انضم|انضموا|تابعوا|تابعونا|يمكنكم متابع|يمكنكم الاشتراك|لمتابعه|لمشاهده (?:المزيد|باقي|جميع)|للاشتراك|لا تنسي|حمل تطبيق|"
    r"للمزيد حملوا|شاركنا رايك|يمكنك مشاهده|watch more)|قناه \S+(?: \S+){0,4} (?:هي|تهتم|تقدم|ترفيهيه|مستقله|فضاييه)|تردد|"
    r"هي (?:قناه|شركه|احدي قناتي)|شبكه قنوات متخصصه|قناه ارشيفيه|القناه الاحتياطيه|تقدم مضمون متميز|اقوي البرامج الحواريه")


def drop_boilerplate(series: list[dict]) -> int:
    """"قناة الشروق هي قناة تلفزيونية..." under twenty programmes describes the channel, not them."""
    same: collections.Counter = collections.Counter()

    def start(s: dict, words: int) -> tuple:
        return s["channelId"], words, " ".join(normalize(s["overview"]).split()[:words])
    told = [s for s in series if s.get("overview") and not s.get("tmdbId")]
    for s in told:
        same[start(s, 5)] += 1
        same[start(s, 12)] += 1
    gone = [s for s in told if _CHANNEL_TALK.search(normalize(s["overview"])[:160]) and
            (same[start(s, 5)] >= BOILERPLATE or _CHANNEL_TALK.match(normalize(s["overview"])))
            or (s["kind"] == KIND_SHOW and same[start(s, 12)] >= BOILERPLATE and not _IS_A_SERIES.search(normalize(s["overview"])))]
    for s in gone:
        s["overview"] = None
    return len(gone)


_NATION_NAMES = {"TR": "تركي", "IN": "هندي", "KR": "كوري", "CN": "صيني", "IR": "إيراني", "SY": "سوري", "EG": "مصري", "JO": "أردني",
                 "LB": "لبناني", "KW": "كويتي", "SA": "سعودي", "AE": "إماراتي", "IQ": "عراقي", "MA": "مغربي", "TN": "تونسي",
                 "DZ": "جزائري", "QA": "قطري", "BH": "بحريني", "OM": "عُماني", "YE": "يمني", "LY": "ليبي", "PS": "فلسطيني",
                 "SD": "سوداني", "MX": "مكسيكي", "JP": "ياباني", "US": "أمريكي", "FR": "فرنسي"}
_GENRE_NAMES = {"comedy": "كوميدي", "history": "تاريخي", "bedouin": "بدوي", "shami": "من البيئة الشامية", "romance": "رومانسي",
                "crime": "تشويقي", "action": "أكشن", "horror": "رعب", "religious": "ديني", "social": "اجتماعي", "saidi": "صعيدي",
                "family": "عائلي", "mystery": "غامض", "fantasy": "خيالي", "talk": "حواري", "cooking": "طبخ", "competition": "مسابقات",
                "sports": "رياضي", "health": "صحي", "education": "تعليمي", "morning": "صباحي", "documentary": "وثائقي",
                "political": "سياسي", "kidsshow": "للأطفال", "music": "غنائي"}


def _on_channel(channel: str) -> str:
    """"على قناة رؤيا", "على تلفزيون قطر", "على القناة الأولى": the Arabic part of a channel's name."""
    parts = [p for p in re.split(r"\s+[-|/]\s+|\s*[-|/](?=\s)|(?<=\s)[-|/]\s*", channel) if p.strip()]
    name = next((p for p in parts if has_arabic(p)), channel)
    if has_arabic(name):
        name = " ".join(w for w in name.split() if not _LATIN_WORD.fullmatch(w)) or name
    name = re.sub(r"^قناة\s+", "", name.strip(" -|/"))
    return f"على {name}" if normalize(name).startswith(("القناه", "تلفزيون", "التلفزيون", "شبكه")) else f"على قناة {name}"


def fact_line(series: dict, channel: str | None = None, year_known: bool = True) -> str | None:
    """One plain sentence of what is known, for a title without a description. Nothing made up,
    and None when there is hardly anything to say."""
    kind = series["kind"]
    words = [{KIND_SHOW: "برنامج", KIND_CARTOON: "مسلسل كرتون"}.get(kind, "مسلسل")]
    if series.get("lang"):
        words.append("بالإنجليزية")
    facts = 0
    genre = next((_GENRE_NAMES[g] for g in series["genres"] if g in _GENRE_NAMES), None)
    if kind == KIND_SHOW and series["genres"][:1] in (["theatre"], ["fawazir"]):
        words = [{"theatre": "مسرحيات", "fawazir": "فوازير"}[series["genres"][0]]]
        genre = None
    nation = _NATION_NAMES.get((series.get("countries") or [""])[0]) if kind != KIND_CARTOON and words[0] in ("مسلسل", "برنامج") else None
    if genre and kind != KIND_CARTOON:
        words.append(genre)
        facts += 1
    if nation:
        words.append(nation)
        facts += 1
    if series.get("audio") == DUBBED:
        words.append("مدبلج إلى العربية")
    elif series.get("audio") == SUBTITLED:
        words.append("مترجم إلى العربية")
    if series.get("year") and year_known and kind != KIND_SHOW:
        words.append(f"من عام {series['year']}")
        facts += 1
    line = " ".join(words)
    if series.get("cast"):
        line += ("، تقديم " if kind == KIND_SHOW else "، بطولة ") + " و".join(series["cast"][:3])
        facts += 2
    if kind == KIND_SHOW and channel:
        line += "، " + _on_channel(channel)
        facts += 1
    return line + "." if facts >= 2 else None


# ---------------------------------------------------------------------------
# One series under two names
# ---------------------------------------------------------------------------
TWIN_EPISODES = 6     # episodes with the same number and the very same length, at least
TWIN_SHARE = 0.6      # and this share of the shorter one's season
TWIN_CHANCE = 5       # and this many times what chance would give (some series' episodes all last alike)


def _numbered(season: dict) -> dict[int, int]:
    return {e["n"]: e["d"] for e in season["episodes"] if (e.get("d") or 0) >= 300}


def twin_seasons(a: dict, b: dict) -> bool:
    """The same recording: episode after episode exactly as long, more than chance explains."""
    ea, eb = _numbered(a), _numbered(b)
    both = [n for n in ea if n in eb]
    same = sum(1 for n in both if ea[n] == eb[n])
    if same < TWIN_EPISODES or same < TWIN_SHARE * min(len(ea), len(eb)):
        return False
    lengths = collections.Counter(eb.values())
    chance = sum(lengths[ea[n]] / len(eb) for n in both)
    return same >= TWIN_CHANCE * chance


def _name_worth(s: dict, clue: dict, people: People) -> tuple:
    """Which of two names is the series' own: one an outside source knows, one that isn't just
    actors' names or a sentence, then the more watched."""
    words = normalize(s["title"]).split()
    actors = sum(b - a for a, b, _ in people.spans(s["title"]))
    sane = 1 <= len(words) <= 6 and actors < 0.5 * len(words) and not re.search(r"[!:؟?\"']|\s\d+$", s["title"]) and \
        " ".join(words) not in _BARE_NATIONS
    known = bool(s.get("tmdbId") or s.get("poster"))
    return sane, known, s.get("views") or 0


FAKE_VIEWS = 10


def two_works(a: dict, b: dict) -> bool:
    """Outside sources know both, as different works (one actor in common at most)."""
    if not all(x.get("tmdbId") or x.get("poster") for x in (a, b)) or \
            (a.get("tmdbId") and a.get("tmdbId") == b.get("tmdbId")) or series_key(a["title"]) == series_key(b["title"]):
        return False
    ca, cb = ({normalize(c) for c in x.get("cast") or []} for x in (a, b))
    if not (ca and cb):
        return False
    few = min(len(ca), len(cb))
    if a.get("tmdbId") and b.get("tmdbId"):   # two entries there: one work only when most of the cast is the same
        return len(ca & cb) < 0.5 * few
    return len(ca & cb) <= (1 if few >= 3 else 0)


def merge_twins(series: list[dict], clues: dict[str, dict], people: People, report: list[str] | None = None) -> list[dict]:
    """The same drama uploaded under two names ("خاطفة القلب" is "بائعة الورد"): one entry, found
    by either name. The other one's videos stay as spare copies of its episodes."""
    dramas = [s for s in series if s["kind"] != KIND_SHOW]
    slots: dict[tuple[int, int], list[tuple[int, int]]] = collections.defaultdict(list)
    for i, s in enumerate(dramas):
        for j, se in enumerate(s["seasons"]):
            for n, d in _numbered(se).items():
                slots[(n, d)].append((i, j))
    pairs: collections.Counter = collections.Counter()
    for at in slots.values():
        if len(at) > 40:
            continue
        for x in range(len(at)):
            for y in range(x + 1, len(at)):
                if at[x][0] != at[y][0]:
                    pairs[(at[x], at[y])] += 1
    match: dict[tuple[int, int], dict[int, int]] = collections.defaultdict(dict)
    for ((i, a), (j, b)), n in pairs.items():
        if n < TWIN_EPISODES or (dramas[i].get("lang") or "") != (dramas[j].get("lang") or ""):
            continue
        if twin_seasons(dramas[i]["seasons"][a], dramas[j]["seasons"][b]):
            match[(i, j)][a] = b
            match[(j, i)][b] = a
    keys = [series_key(s["title"]) for s in dramas]
    same_names = [{series_key(n) for n in [k] + ([v] if isinstance(v, str) else v)}
                  for k, v in file_section("same").items()]
    if same_names:
        for g in same_names:
            named = [i for i, k in enumerate(keys) if k in g]
            for at_, i in enumerate(named):
                for j in named[at_ + 1:]:
                    for x, y in ((i, j), (j, i)):
                        match[(x, y)] = {k: k for k in range(len(dramas[x]["seasons"]))}
    gone: set[int] = set()
    told, fakes = [], []
    size = lambda s: sum(len(se["episodes"]) for se in s["seasons"])
    for (i, j), seasons in sorted(match.items(), key=lambda kv: -size(dramas[kv[0][1]])):
        # [i] goes into [j] when all of it is there
        if i in gone or j in gone or len(seasons) < len(dramas[i]["seasons"]):
            continue
        small, big = dramas[i], dramas[j]
        if size(small) > size(big) or (size(small) == size(big) and i < j and len(match.get((j, i), {})) == len(big["seasons"])
                                       and _name_worth(small, {}, people) > _name_worth(big, {}, people)):
            continue
        by_hand = any(keys[i] in g and keys[j] in g for g in same_names)
        if not by_hand and two_works(small, big):
            # Someone put a series up under another's name. Which of them is the real one shows only
            # when one is far more watched, on another channel: the other isn't what it says.
            if small["channelId"] == big["channelId"] or (big.get("views") or 0) < FAKE_VIEWS * (small.get("views") or 0):
                continue
            gone.add(i)
            fakes.append(f"{small['title']} ({big['title']})")
            continue
        gone.add(i)
        told.append(f"{small['title']} = {big['title']}")
        _absorb(big, small, seasons, _name_worth(small, {}, people)[:2] > _name_worth(big, {}, people)[:2])
    if told and report is not None:
        report.append(f"- one series under two names, merged ({len(told)}): " + ", ".join(told))
    if fakes and report is not None:
        report.append(f"- another series' videos under its name, left out ({len(fakes)}): " + ", ".join(fakes))
    dead = {id(dramas[i]) for i in gone}
    return [s for s in series if id(s) not in dead]


_BORROWED = ("overview", "poster", "backdrop", "tmdbId", "rating", "titleEn", "year")


def _absorb(big: dict, small: dict, seasons: dict[int, int], use_name: bool) -> None:
    names = [big["title"], small["title"]] + (big.get("aka") or []) + (small.get("aka") or [])
    if use_name:
        big["title"] = small["title"]
        for k in _BORROWED:   # what is known about it goes with the name
            if small.get(k):
                big[k] = small[k]
    for k in _BORROWED:
        if small.get(k) and not big.get(k):
            big[k] = small[k]
    if small.get("cast") and (not big.get("cast") or use_name):
        big["cast"], big["directors"] = small["cast"], small.get("directors") or big.get("directors") or []
    set_aka(big, names)
    big["views"] = (big.get("views") or 0) + (small.get("views") or 0)
    if small.get("weekViews"):
        big["weekViews"] = (big.get("weekViews") or 0) + small["weekViews"]
    for a, b in seasons.items():
        if a >= len(small["seasons"]) or b >= len(big["seasons"]):
            continue
        spare = {e["n"]: e for e in small["seasons"][a]["episodes"] if not e.get("x")}
        for e in big["seasons"][b]["episodes"]:
            o = spare.get(e["n"])
            if o and o["v"] != e["v"] and abs((o.get("d") or 0) - (e.get("d") or 0)) <= 2:
                alts = [v for v in dict.fromkeys((e.get("a") or []) + [o["v"]]) if v != e["v"]][:2]
                e["a"] = alts


MAX_AKA = 4


def set_aka(series: dict, names: list[str]) -> None:
    """The other names it is searched by: not its own, nor one that says the same."""
    own = {series_key(series["title"]), series_key(series.get("titleEn") or "")}
    out = []
    for n in names:
        k = series_key(n or "")
        if k and k not in own and len(n) <= 60:
            own.add(k)
            out.append(n)
    if out:
        series["aka"] = out[:MAX_AKA]
    else:
        series.pop("aka", None)


def tidy_aka(series: list[dict], people: People) -> None:
    """Drops what isn't another name of the series: another series' own name, an actor's, the name
    with a word or a season number more, and an Arabic name in Latin letters."""
    titles = collections.Counter(series_key(s["title"]) for s in series)
    seen = collections.Counter(series_key(n) for s in series for n in s.get("aka") or [])

    def other(s: dict, n: str) -> bool:
        k, own = series_key(n), series_key(s["title"])
        if titles[k] or re.fullmatch(r"(?:k[ıi]sa b[öo]l[üu]m\w*|episodes?|egyptian|english|arabic)", n.strip(), re.I):
            return False
        if has_arabic(n):
            a, b = f" {normalize(n)} ", f" {normalize(s['title'])} "
            return own not in k and k not in own and a not in b and b not in a and \
                sum(y - x for x, y, _ in people.spans(n)) < len(normalize(n).split())
        if seen[k] > 1:
            return False   # on several series: an actor's name, a word of the uploader's
        return s["kind"] == KIND_CARTOON or bool(s["countries"]) and s["countries"][0] not in ARAB

    for s in series:
        if s.get("aka"):
            set_aka(s, [n for n in s["aka"] if other(s, n)])


# ---------------------------------------------------------------------------
def describe(series: list[dict], clues: dict[str, dict], channels: dict[str, str]) -> int:
    """Gives titles without a description "about": one line of plain facts (fact_line). A year
    only taken from when it was uploaded isn't said."""
    n = 0
    for s in series:
        s.pop("about", None)
        if not s.get("overview") and (line := fact_line(s, channels.get(s["channelId"]),
                                                          bool(clues.get(s["id"], {}).get("year")))):
            s["about"] = line
            n += 1
    return n


def enrich(series: list[dict], clues: dict[str, dict], actor_names, report: list[str]) -> list[dict]:
    """All of the above, in order. Returns the series that stay."""
    people = People(actor_names)
    origins = set_origins(series, clues)
    if origins:
        report.append("- foreign series by country: " + ", ".join(f"{c} {n}" for c, n in origins.most_common()))
    cast = 0
    for s in series:
        if s["kind"] != KIND_SHOW and not s.get("cast"):
            s["cast"] = cast_from_uploads(s["title"], clues.get(s["id"], {}), people)
            cast += bool(s["cast"])
    renamed = tidy_titles(series, clues, people)
    for s in series:
        clue = clues.get(s["id"], {})
        s["genres"] = story_genres(s["genres"], s.get("overview"), s["title"], s["kind"])
        if s["kind"] != KIND_SHOW:
            set_aka(s, [n for n in (clue.get("names") or []) + (clue.get("original") or [])[:2]])
        if s["kind"] == KIND_SERIES and s.get("audio") and not (s["countries"] and s["countries"][0] not in ARAB) \
                and s["audio"] != DUBBED:
            s.pop("audio")   # "مترجم" on an Arab drama: subtitles for others, not worth a label
    report.append(f"- names tidied: {renamed}; casts taken from upload titles: {cast}")
    series = merge_twins(series, clues, people, report)
    tidy_aka(series, people)
    out = [s for s in series if is_not_a_programme(s)]
    if out:
        report.append(f"- not programmes, left out ({len(out)}): " + ", ".join(s["title"] for s in out))
        gone = {id(s) for s in out}
        series = [s for s in series if id(s) not in gone]
    dropped = drop_boilerplate(series)
    moved = series_among_programmes(series, clues)
    if moved:
        report.append(f"- dramas filed as programmes, moved to the series ({len(moved)}): {', '.join(moved)}")
    labelled = fill_audio(series, clues)
    sort_programmes(series, clues)
    learned = learn(series, clues)
    report.append(f"- dubbed / subtitled worked out for {labelled} series; channel texts taken for descriptions: {dropped}")
    report.append("- genres learned from the known titles: " + (", ".join(f"{g} {n}" for g, n in learned.most_common()) or "none"))
    sorts = collections.Counter(s["genres"][0] for s in series if s["kind"] == KIND_SHOW)
    report.append("- programmes by sort: " + ", ".join(f"{g} {n}" for g, n in sorts.most_common()))
    return series
