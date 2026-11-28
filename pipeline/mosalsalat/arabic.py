"""Arabic text helpers shared by the pipeline."""
from __future__ import annotations

import re

_TASHKEEL = re.compile(r"[ؐ-ًؚ-ٰٟۖ-ۭـ]")
_DIGITS = str.maketrans("٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹", "01234567890123456789")
_LETTERS = str.maketrans({
    "أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا",
    "ى": "ي", "ئ": "ي", "ؤ": "و", "ة": "ه",
    # Persian / Urdu letter forms some uploaders use
    "ی": "ي", "ی": "ي", "ک": "ك", "ہ": "ه", "ۀ": "ه",
})
_NON_WORD = re.compile(r"[^\w\s]", re.UNICODE)
_SPACES = re.compile(r"\s+")
_ARABIC_CHAR = re.compile(r"[؀-ۿ]")


def to_western_digits(text: str) -> str:
    return text.translate(_DIGITS)


def normalize(text: str) -> str:
    """Loose form used for comparing / grouping titles.

    Removes diacritics and tatweel, unifies alef/ya/ta-marbuta variants,
    converts Arabic-Indic digits, lower-cases Latin and drops punctuation.
    """
    if not text:
        return ""
    t = _TASHKEEL.sub("", text)
    t = t.translate(_LETTERS)
    t = to_western_digits(t).lower()
    t = _NON_WORD.sub(" ", t).replace("_", " ")
    return _SPACES.sub(" ", t).strip()


def has_arabic(text: str) -> bool:
    return bool(text and _ARABIC_CHAR.search(text))
