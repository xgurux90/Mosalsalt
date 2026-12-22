"""Genre, Ramadan-season and status classification."""
from __future__ import annotations

import datetime as dt
import functools
import re

from .arabic import normalize

# TMDB TV genre id -> our genre key
TMDB_GENRES = {
    10759: "action", 16: "animation", 35: "comedy", 80: "crime", 99: "documentary",
    18: "drama", 10751: "family", 10762: "kids", 9648: "mystery", 10764: "reality",
    10765: "fantasy", 10766: "soap", 10768: "war",
}

# keyword (normalized Arabic / lower Latin) -> genre key
_KEYWORDS: list[tuple[str, str]] = [
    (r"كوميدي|كوميديا|ساخر|comedy|sitcom", "comedy"),
    (r"تاريخي|تاريخيه|ملحمه|historical", "history"),
    (r"بدوي|بدويه|البيئه البدويه|bedouin", "bedouin"),
    (r"البيئه الشاميه|شامي|شاميه|الحاره الشاميه", "shami"),
    (r"رومانسي|رومانسيه|رومانس|قصه حب|romance|romantic", "romance"),
    (r"بوليسي|جريمه|جرائم|تشويق|اثاره|جاسوسي|جاسوسيه|مخابرات|crime|thriller", "crime"),
    (r"غموض|لغز|mystery", "mystery"),
    (r"خيال علمي|فانتازيا|خيالي|fantasy", "fantasy"),
    (r"حربي|حربيه|\bwar\b", "war"),
    (r"وثائقي|وثائقيه|documentary", "documentary"),
    (r"سيره ذاتيه|biography", "history"),
    (r"اكشن|حركه|action", "action"),
    (r"رعب|horror", "horror"),
    (r"ديني|دينيه|سيره نبويه|religious", "religious"),
    (r"اطفال|كرتون|kids|cartoon", "kids"),
    (r"اجتماعي|اجتماعيه|عائلي|عائليه|social", "social"),
    (r"صعيدي|الصعيد", "saidi"),
    (r"سياسي|سياسيه|political", "political"),
]
_KEYWORD_RES = [(re.compile(p), g) for p, g in _KEYWORDS]


def keyword_genres(*texts: str) -> set[str]:
    blob = " ".join(normalize(t) for t in texts if t)
    return {g for rx, g in _KEYWORD_RES if rx.search(blob)}


def merge_genres(tmdb_genre_ids: list[int], *texts: str) -> list[str]:
    genres = [TMDB_GENRES[g] for g in tmdb_genre_ids if g in TMDB_GENRES]
    for g in sorted(keyword_genres(*texts)):
        if g not in genres:
            genres.append(g)
    if not genres:
        genres = ["drama"]
    # "soap" is TMDB noise for most Arabic dramas.
    if "soap" in genres and len(genres) > 1:
        genres.remove("soap")
    if "soap" in genres:
        genres = ["drama" if g == "soap" else g for g in genres]
    return genres


@functools.lru_cache(maxsize=1)
def ramadan_windows() -> list[tuple[int, dt.date, dt.date]]:
    """(gregorian_year, first_day, last_day) for every Ramadan 1970-2040."""
    from hijridate import Hijri  # imported lazily: optional dependency for tests

    out = []
    for hy in range(1390, 1463):
        start = Hijri(hy, 9, 1).to_gregorian()
        end = Hijri(hy, 10, 1).to_gregorian() - dt.timedelta(days=1)
        out.append((start.year, dt.date(start.year, start.month, start.day),
                    dt.date(end.year, end.month, end.day)))
    return out


def ramadan_season_for(day: dt.date | None, slack_days: int = 4) -> int | None:
    """Gregorian year of the Ramadan season that ``day`` falls in, if any."""
    if day is None:
        return None
    for year, start, end in ramadan_windows():
        if start - dt.timedelta(days=slack_days) <= day <= end:
            return year
    return None


_RAMADAN_TITLE = re.compile(r"رمضان\s*(\d{4})")


def ramadan_from_text(*texts: str) -> int | None:
    for t in texts:
        m = _RAMADAN_TITLE.search(normalize(t or ""))
        if m:
            y = int(m.group(1))
            if 1970 <= y <= 2100:
                return y
    return None


def detect_ramadan(first_air: dt.date | None, first_upload: dt.date | None,
                   upload_span_days: int | None, episode_count: int, *texts: str) -> int | None:
    y = ramadan_from_text(*texts)
    if y:
        return y
    y = ramadan_season_for(first_air)
    if y:
        return y
    # Uploaded daily during Ramadan as it aired.
    if (first_upload and upload_span_days is not None and episode_count >= 10
            and upload_span_days <= 40):
        return ramadan_season_for(first_upload)
    return None


def detect_status(tmdb_status: str | None, numbers: list[int], tmdb_episode_count: int | None,
                  last_upload: dt.date | None, today: dt.date) -> str:
    if tmdb_status in ("Ended", "Canceled"):
        if not tmdb_episode_count or len(numbers) >= tmdb_episode_count:
            return "complete"
    if tmdb_episode_count and numbers and max(numbers) >= tmdb_episode_count:
        return "complete"
    if last_upload and (today - last_upload).days <= 21:
        return "ongoing"
    return "complete"


_COUNTRY_WORDS = {
    "سوري": "SY", "سوريه": "SY", "شامي": "SY", "شاميه": "SY", "مصري": "EG", "مصريه": "EG", "صعيدي": "EG",
    "اردني": "JO", "اردنيه": "JO", "لبناني": "LB", "لبنانيه": "LB", "كويتي": "KW", "كويتيه": "KW",
    "سعودي": "SA", "سعوديه": "SA", "عراقي": "IQ", "عراقيه": "IQ", "قطري": "QA", "قطريه": "QA",
    "اماراتي": "AE", "اماراتيه": "AE", "بحريني": "BH", "بحرينيه": "BH", "عماني": "OM", "عمانيه": "OM",
    "مغربي": "MA", "مغربيه": "MA", "تونسي": "TN", "تونسيه": "TN", "جزايري": "DZ", "جزايريه": "DZ",
    "فلسطيني": "PS", "فلسطينيه": "PS", "يمني": "YE", "يمنيه": "YE", "ليبي": "LY", "ليبيه": "LY",
    "سوداني": "SD", "سودانيه": "SD",
}
_CHANNEL_COUNTRY = [(re.compile(p, re.IGNORECASE), c) for p, c in [
    (r"قطر|qatar", "QA"), (r"الكويت|kuwait", "KW"), (r"السعوديه|saudi|\bksa\b", "SA"),
    (r"الامارات|ابوظبي|ابو ظبي|دبي|abu ?dhabi|dubai|sharjah|الشارقه|emirates", "AE"),
    (r"البحرين|bahrain", "BH"), (r"\boman\b|سلطنه عمان", "OM"), (r"العراق|iraq", "IQ"),
    (r"سوريا|سوريه|syria", "SY"), (r"\bمصر\b|egypt|ماسبيرو|maspero", "EG"), (r"الاردن|jordan|رؤيا|roya", "JO"),
    (r"لبنان|lebanon", "LB"), (r"فلسطين|palestin", "PS"), (r"المغرب|morocc|maroc", "MA"),
    (r"تونس|tunis|ettounsi|watania ?2? replay|نسمه|nessma|attessia", "TN"), (r"الجزاير|alg[eé]ri", "DZ"),
]]


def channel_country(name: str) -> str | None:
    """The country a channel's name gives away ("تلفزيون قطر", "Jordan TV Drama"), if any."""
    t = normalize(name or "")
    hits = {c for rx, c in _CHANNEL_COUNTRY if rx.search(t)}
    return hits.pop() if len(hits) == 1 else None


def country_hints(*texts: str) -> list[str]:
    """Countries named in titles such as "المسلسل السوري ..." or "مسلسل بدوي أردني"."""
    found: list[str] = []
    for t in texts:
        for w in normalize(t or "").split():
            w = w[2:] if w.startswith("ال") else w
            c = _COUNTRY_WORDS.get(w)
            if c and c not in found:
                found.append(c)
    return found


_URL = re.compile(r"https?://\S+|www\.\S+|\S+\.(?:com|net|org|tv)\S*", re.IGNORECASE)
_SOCIAL = re.compile(r"اشترك|اشتراك|subscribe|تابعونا|تابعنا|follow|facebook|instagram|twitter|tiktok|"
                     r"فيسبوك|انستغرام|انستجرام|تويتر|تيك\s*توك|القناة الرسمية|official channel|حقوق|copyright|"
                     r"جرس|التنبيهات|لايك|like", re.IGNORECASE)
_HASHTAG = re.compile(r"#\S+")


def clean_description(text: str, limit: int = 420) -> str | None:
    """A readable story line from a YouTube playlist description, if there is one."""
    lines = []
    for line in (text or "").splitlines():
        line = _HASHTAG.sub(" ", _URL.sub(" ", line)).strip(" -–—|•*:")
        if len(line) < 25 or _SOCIAL.search(line) or not re.search(r"[\u0600-\u06FF]", line):
            continue
        lines.append(re.sub(r"\s+", " ", line))
    out = " ".join(lines).strip()
    if len(out) < 40:
        return None
    if len(out) > limit:
        cut = out[:limit]
        out = cut[: cut.rfind(" ")] + "…" if " " in cut else cut
    return out


def shared_description(descriptions: list[str], limit: int = 420) -> str | None:
    """What a programme's episodes say about it: the lines its episode descriptions share
    ("برنامج يومي يقدمه ... يذاع من الأحد إلى الخميس"), without each episode's own topic."""
    seen: dict[str, str] = {}
    counts: dict[str, int] = {}
    for text in descriptions:
        lines = set()
        for line in (text or "").splitlines():
            line = _HASHTAG.sub(" ", _URL.sub(" ", line)).strip(" -–—|•*:")
            if len(line) < 25 or _SOCIAL.search(line) or not re.search(r"[\u0600-\u06FF]", line):
                continue
            k = normalize(line)
            seen.setdefault(k, re.sub(r"\s+", " ", line))
            lines.add(k)
        for k in lines:
            counts[k] = counts.get(k, 0) + 1
    need = 2 if len([d for d in descriptions if d]) >= 2 else 99
    shared = [seen[k] for k in seen if counts[k] >= need]
    return clean_description("\n".join(shared), limit) if shared else None
