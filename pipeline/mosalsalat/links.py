"""What belongs together: parts and remakes of a work, and one person's name spelled several ways."""
from __future__ import annotations

import collections
import re

from .arabic import normalize
from .names import file_section
from .parsing import KIND_CARTOON, KIND_SERIES, series_key

# ---------------------------------------------------------------------------
# Parts, sequels and remakes
# ---------------------------------------------------------------------------
MAX_RELATED = 8
SHARED_CAST = 2      # actors two series named alike must share to be parts of one work
MAX_FAMILY = 12      # more titles than this beginning alike: a common word, not a work
_COMMON = {"قصه", "حكايه", "حكايات", "بنات", "رجال", "ايام", "ليالي", "حب", "الحب", "حياه", "زمن", "بيت", "ابن", "بنت", "ابو", "ام",
           "سيره", "يوميات", "رحله", "عوده", "اولاد", "نساء", "انا", "في", "من", "يا", "كل", "لا", "ما", "علي", "بعد", "قبل", "عالم"}


def person_key(name: str) -> str:
    """"عبد الرحمن أبو زهرة" = "عبدالرحمن ابو زهره"."""
    return re.sub(r"\s+", "", normalize(name.replace("_", " ").replace("#", " ")))


def _beginnings(title: str) -> list[str]:
    words = [w for w in normalize(title).split() if w not in ("مسلسل", "الجزء", "الموسم")]
    out = []
    for n in range(1, min(len(words), 4) + 1):
        start = words[:n]
        if not all(w in _COMMON or len(w) < 3 or w.isdigit() for w in start) and sum(map(len, start)) >= 4:
            out.append(" ".join(start))
    return out


def link_related(series: list[dict]) -> int:
    """Gives series "related": ids of the other parts of the same work ("المداح أسطورة العشق" and
    "المداح أسطورة الوادي": alike beginning, two actors in common), and of remakes written by hand
    (names.yaml, "remakes"). Returns how many series got some."""
    for s in series:
        s.pop("related", None)
    links: dict[str, dict[str, int]] = collections.defaultdict(dict)
    by_id = {s["id"]: s for s in series}
    by_key: dict[str, list[dict]] = collections.defaultdict(list)
    for s in series:
        if s["kind"] == KIND_SERIES:
            by_key[series_key(s["title"])].append(s)
    for names in file_section("remakes"):
        found = [s for n in names for s in by_key.get(series_key(n), [])]
        for a in found:
            for b in found:
                if a is not b:
                    links[a["id"]][b["id"]] = 0
    families: dict[tuple[str, str], list[dict]] = collections.defaultdict(list)
    for s in series:
        if s["kind"] in (KIND_SERIES, KIND_CARTOON) and not s.get("lang"):
            for start in _beginnings(s["title"]):
                families[(s["kind"], start)].append(s)
    cast = {s["id"]: {person_key(n) for n in s.get("cast") or []} for s in series}
    for (kind, start), family in families.items():
        if not 2 <= len(family) <= MAX_FAMILY:
            continue
        base = next((s for s in family if normalize(s["title"]) == start), None)
        for i, a in enumerate(family):
            for b in family[i + 1:]:
                if a.get("countries") and b.get("countries") and not set(a["countries"]) & set(b["countries"]):
                    continue
                shared = len(cast[a["id"]] & cast[b["id"]])
                if " " in start:
                    alike = shared >= SHARED_CAST or (shared == 1 and base in (a, b))
                else:   # one word alike ("نهاية ...") is chance, unless most of the cast is the same too
                    alike = shared >= SHARED_CAST + 1 and shared >= 0.5 * min(len(cast[a["id"]]), len(cast[b["id"]]))
                if alike:
                    links[a["id"]].setdefault(b["id"], 1)
                    links[b["id"]].setdefault(a["id"], 1)
    for sid, others in links.items():
        order = sorted(others, key=lambda o: (others[o], by_id[o].get("year") or 9999, by_id[o]["title"]))
        by_id[sid]["related"] = order[:MAX_RELATED]
    return len(links)


# ---------------------------------------------------------------------------
# One spelling per person
# ---------------------------------------------------------------------------
_EDGES = " \"'“”«».,،؛:|/\\-–—\u200e\u200f\u202a\u202b\u202c\u202d\u202e"


def _clean_name(name: str) -> str:
    return re.sub(r"\s+", " ", re.sub(r"[#_\u200e\u200f\u202a-\u202e]", " ", name)).strip(_EDGES)


def one_spelling(series: list[dict], *by_name: dict) -> int:
    """"منى واصف", "مني واصف" and "#منى_واصف" become the one most series use, so a person's page has
    all their series. [by_name]: photos and facts by name, moved to that spelling too. Returns how
    many spellings were joined."""
    used: collections.Counter = collections.Counter()
    for s in series:
        used.update({_clean_name(n) for n in (s.get("cast") or []) + (s.get("directors") or [])})
    groups: dict[str, list[str]] = collections.defaultdict(list)
    for n in used:
        groups[person_key(n)].append(n)

    def worth(n: str) -> tuple:
        # (among equals the fuller spelling: "أحمد", "عبد الرحمن", "منى")
        return used[n], sum(c in "أإآىئؤة" for c in n), len(n.split()), n
    best = {k: max(names, key=worth) for k, names in groups.items() if k}
    joined = sum(len(names) - 1 for names in groups.values())
    for s in series:
        for part in ("cast", "directors"):
            if s.get(part):
                s[part] = list(dict.fromkeys(best.get(person_key(n), n) for n in s[part] if _clean_name(n)))
    for people in by_name:
        for n in list(people):
            to = best.get(person_key(n))
            if to and to != n:
                people.setdefault(to, people[n])
                del people[n]
    return joined
