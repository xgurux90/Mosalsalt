"""Names that lead to a series' own entry: the original title of a dubbed series, and Arab
dramas whose channel is a general TV channel.

TMDB's search rarely knows the name an Arab channel gave a Turkish, Indian or English series
("شراب التوت البري"), but it always knows the original ("Kızılcık Şerbeti"). That name is
usually in the videos ("Kızılcık Şerbeti 1. Bölüm") or in the playlist's title; where it
isn't, names.yaml lists it by hand.
"""
from __future__ import annotations

import collections
import functools
import re
import unicodedata
from pathlib import Path

import yaml

from .arabic import has_arabic
from .parsing import series_key

NAMES_FILE = Path(__file__).resolve().parent.parent / "names.yaml"

_BOLUM = re.compile(r"^(.*?)[\s\-–:.|]*\b\d{1,3}\s*\.?\s*(?:k[ıi]sa\s+|yeni\s+|son\s+)?b[öo]l[üu]m", re.IGNORECASE)
_FOREIGN = re.compile(r"b[öo]l[üu]m|\bdizi(?:si)?\b|[şğıİŞĞ]|⭐|صيني|دراما مكتملة", re.IGNORECASE)
_LATIN_RUN = re.compile(r"[^\u0600-\u06FF|｜()\[\]/\\#📺•]+")
_LABELS = re.compile(
    r"\b(?:full|long|all|new|hd|4k|episodes?|bolum|bölüm|arabic|dubbed|dublaj|dizisi|dizi|izle|turkish|indian|korean|"
    r"chinese|drama|dramas|series|season|sezon|s\d+|saison|official|playlist|tv|show|subtitles?|subbed)\b|\b(?:19|20)\d{2}\b(?:\s*[-–]\s*(?:(?:19|20)?\d{2})?)?|\d+\s*$",
    re.IGNORECASE)


def latin_key(title: str) -> str:
    """"Kızılcık Şerbeti" = "Kizilcik Serbeti", "Muhteşem Yüzyıl: Kösem" = "Muhtesem Yuzyil Kosem"."""
    t = (title or "").replace("ı", "i").replace("İ", "i").replace("&", " and ")
    t = "".join(c for c in unicodedata.normalize("NFKD", t) if not unicodedata.combining(c)).lower()
    t = re.sub(r"['’`]", "", t)
    return "".join(w for w in re.sub(r"[^\w\s]|_", " ", t).split() if w not in ("the", "a"))


@functools.lru_cache(maxsize=1)
def _file() -> dict:
    data = yaml.safe_load(NAMES_FILE.read_text(encoding="utf-8")) if NAMES_FILE.exists() else {}
    return {"original": {series_key(k): v for k, v in ((data or {}).get("original") or {}).items()},
            "dramas": {series_key(t) for t in (data or {}).get("dramas") or []},
            "origin": {series_key(t): c for c, titles in ((data or {}).get("origin") or {}).items() for t in titles},
            "same": (data or {}).get("same") or {},
            "audio": {c: a for a, ids in ((data or {}).get("audio") or {}).items() for c in ids},
            "remakes": (data or {}).get("remakes") or []}


def file_section(name: str):
    """A hand-written part of names.yaml: "origin" (title key -> country), "same" (name -> its other names),
    "audio" (channel id -> dub / sub) or "remakes" (lists of titles)."""
    return _file()[name]


def hand_names(title: str) -> list[str]:
    """The original names written by hand for a title."""
    names = _file()["original"].get(series_key(title)) or []
    return [names] if isinstance(names, str) else list(names)


def known_dramas() -> set[str]:
    """Keys of series listed by hand as dramas (their channel is one of programmes)."""
    return _file()["dramas"]


def original_names(title: str, list_titles: list[str], video_titles: list[str], dubbed: bool) -> list[str]:
    """What a dubbed series may be called originally, best guess first: the hand-written name,
    what comes before "12. Bölüm" in its videos, and the Latin parts of its playlist's name."""
    out: list[str] = []
    by_hand = _file()["original"].get(series_key(title))
    if by_hand:
        out += [by_hand] if isinstance(by_hand, str) else list(by_hand)
    if not has_arabic(title):
        return out   # an English show: searched by its own name already
    names = collections.Counter()
    shown: dict[str, str] = {}
    for t in video_titles:
        m = _BOLUM.match(t or "")
        if not m or has_arabic(m.group(1)):
            continue
        name = re.split(r"\s+[-–|]\s+", m.group(1).strip(" -–|:."))[-1].strip()
        k = latin_key(name)
        if len(k) >= 4:
            names[k] += 1
            shown.setdefault(k, name)
    if names and (top := names.most_common(1)[0])[1] >= 3:
        out.append(shown[top[0]])
    if dubbed or names or any(_FOREIGN.search(t or "") for t in list_titles):
        for t in list_titles:
            for run in _LATIN_RUN.findall(t or ""):
                name = re.sub(r"\s+", " ", _LABELS.sub(" ", run)).strip(" -–:.,،\"'")
                if len(latin_key(name)) >= 5 and re.search(r"[A-Za-z]{3}", name):
                    out.append(name)
    seen: set[str] = set()
    return [n for n in out if not (latin_key(n) in seen or seen.add(latin_key(n)))][:4]
