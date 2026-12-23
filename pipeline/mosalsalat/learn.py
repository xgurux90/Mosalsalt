"""Genres learned from the titles whose genre is known.

About half of the dramas are only "drama", and a third of the programmes only "variety":
no outside source knows them. The other half says a lot, though: which actors play in
comedies, which channel posts Bedouin series, which words a history title has. A small
naive Bayes model per genre learns that, tests itself on the known titles (five parts, each
judged by what the other four teach) and only gives a genre where at least PRECISION of
such guesses were right. Nothing to maintain by hand, and nothing given where it can't tell.
"""
from __future__ import annotations

import collections
import math
import zlib

from .arabic import normalize

PRECISION = 0.85     # of the known titles it would have given a genre to, this many really have it
MIN_RIGHT = 12       # tested on at least this many
FOLDS = 5
STRONGEST = 12       # clues that count for one title: the ones that say most
MIN_SEEN = 3         # titles a clue must appear in
NOT_LEARNED = {"drama", "soap", "variety", "animation", "kids", "reality", "war", "talk"}


def clues_of(series: dict, clue: dict, channel: bool = True) -> set[str]:
    def words(text: str | None, least: int) -> set[str]:
        return {w for w in normalize(text or "").split() if len(w) >= least}

    def name(n: str) -> str:
        return normalize(n).replace(" ", "")
    out = {"cast:" + name(a) for a in series.get("cast") or []} | {"by:" + name(a) for a in series.get("directors") or []}
    out |= {"title:" + w for w in words(series["title"], 3)}
    out |= {"about:" + w for w in words(series.get("overview"), 4)}
    out |= {"video:" + w for t in (clue.get("videos") or [])[:12] for w in words(t, 4)}
    out |= {"list:" + w for t in (clue.get("lists") or [])[:3] for w in words(t, 3)}
    out |= {"from:" + c for c in series.get("countries") or []}
    if channel:
        out.add("channel:" + series["channelId"])
    if series.get("year"):
        out.add(f"decade:{series['year'] // 10}")
    return out


class _Model:
    def __init__(self, known: list[tuple[set[str], set[str]]], genres: list[str]):
        self.n = len(known)
        self.seen = collections.Counter(c for clues, _ in known for c in clues)
        self.count = collections.Counter(g for _, gs in known for g in gs)
        self.by = {g: collections.Counter() for g in genres}
        for clues, gs in known:
            for g in gs:
                if g in self.by:
                    self.by[g].update(clues)

    def score(self, clues: set[str], genre: str) -> float:
        p = (self.count[genre] + 1) / (self.n + 2)
        base = math.log(p / (1 - p))
        says = []
        for c in clues:
            seen = self.seen.get(c, 0)
            if seen < MIN_SEEN:
                continue
            q = (self.by[genre].get(c, 0) + 2 * p) / (seen + 2)
            says.append(math.log(q / (1 - q)) - base)
        says.sort(key=lambda w: (-abs(w), w))
        return base + sum(says[:STRONGEST])


def _threshold(judged: list[tuple[float, bool]], precision: float) -> float | None:
    """The lowest score from which on enough guesses were right (never below even odds)."""
    best, right = None, 0
    for i, (score, ok) in enumerate(sorted(judged, key=lambda x: -x[0]), 1):
        right += ok
        if score > 0 and right >= MIN_RIGHT and right / i >= precision:
            best = score
    return best


def learn_genres(items: list[tuple[dict, dict]], unknown, most: int = 2, precision: float = PRECISION,
                 only: set[str] | None = None, channel: bool = True) -> dict[int, list[str]]:
    """[items]: (series, its clues); [unknown]: is a series' genre unknown? Returns, by index,
    the genres (surest first; [only] these) of the unknown ones it can tell. [channel]: whether
    who posted it counts."""
    clues = [clues_of(s, c, channel) for s, c in items]
    known = [i for i, (s, _) in enumerate(items) if not unknown(s)]
    labels = {i: set(items[i][0]["genres"]) - NOT_LEARNED for i in known}
    counts = collections.Counter(g for gs in labels.values() for g in gs)
    genres = sorted(g for g, n in counts.items() if n >= 2 * MIN_RIGHT and (not only or g in only))
    if not genres:
        return {}
    # (the parts by the series' id, so the same catalog always gives the same answer)
    fold = {i: zlib.crc32(items[i][0]["id"].encode()) % FOLDS for i in known}
    judged: dict[str, list[tuple[float, bool]]] = collections.defaultdict(list)
    for k in range(FOLDS):
        model = _Model([(clues[i], labels[i]) for i in known if fold[i] != k], genres)
        for i in known:
            if fold[i] == k:
                for g in genres:
                    judged[g].append((model.score(clues[i], g), g in labels[i]))
    least = {g: t for g in genres if (t := _threshold(judged[g], precision)) is not None}
    model = _Model([(clues[i], labels[i]) for i in known], genres)
    out: dict[int, list[str]] = {}
    for i, (s, _) in enumerate(items):
        if unknown(s):
            sure = sorted(((model.score(clues[i], g) - t, g) for g, t in least.items()), reverse=True)
            if told := [g for over, g in sure if over >= 0][:most]:
                out[i] = told
    return out
