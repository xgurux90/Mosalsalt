"""Chapter times from a YouTube video description.

Uploaders often list times in the description:

    00:00 ملخص الحلقة السابقة
    01:10 شارة البداية
    03:05 بداية الحلقة
    41:20 شارة النهاية

From these the app gets: the parts to offer skipping (recap, opening titles), where the
end credits start (so "Up next" can come early), and chapter marks for the time bar.
"""
from __future__ import annotations

import re

from .arabic import normalize

_TIME = re.compile(r"(?<![\d:])(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?![\d:])")

# Checked on normalize()d text (no hamza forms, ة -> ه, ى -> ي, lower case).
_RECAP = re.compile(r"ملخص|سابقا|في الحلقه (?:السابقه|الماضيه)|الحلقه السابقه|recap|previously")
_INTRO = re.compile(r"شاره البدايه|تتر البدايه|التتر|الشاره|المقدمه|مقدمه المسلسل|\bintro\b|opening")
_START = re.compile(r"بدايه الحلقه|احداث الحلقه|\bالحلقه\b$|start of (?:the )?episode|episode starts?")
_CREDITS = re.compile(r"شاره النهايه|تتر النهايه|\bالنهايه\b|نهايه الحلقه|ending|end credits|\bcredits\b|outro")

SKIP_INTRO, SKIP_RECAP = 0, 1


def _seconds(m: re.Match) -> int:
    h, mi, s = m.group(1), int(m.group(2)), int(m.group(3))
    return (int(h) * 3600 if h else 0) + mi * 60 + s


def timestamps(description: str) -> list[tuple[int, str]]:
    """(second, label) for each line that starts or ends with a time, in order."""
    out: list[tuple[int, str]] = []
    for line in (description or "").splitlines():
        line = line.strip()
        m = _TIME.search(line)
        if not m or (m.start() > 3 and m.end() < len(line) - 3):
            continue   # a time in the middle of a sentence is not a chapter
        label = (line[:m.start()] + " " + line[m.end():]).strip(" -–—|:•*.()[]")
        out.append((_seconds(m), label))
    return out


def parse(description: str, duration: int = 0) -> dict | None:
    """``{"k": [[start, end, kind], ...], "cr": credits_start, "ch": [chapter starts]}`` (only
    the keys found), or None. Times must start at 0:00, rise, and fit inside the video —
    YouTube's own rule for chapters, which keeps out lists of other episodes' times."""
    marks = timestamps(description)
    if len(marks) < 2 or marks[0][0] != 0:
        return None
    times = [t for t, _ in marks]
    if any(b <= a for a, b in zip(times, times[1:])) or (duration and times[-1] >= duration):
        return None
    out: dict = {}
    skips: list[list[int]] = []
    for i, (t, label) in enumerate(marks):
        text = normalize(label)
        end = times[i + 1] if i + 1 < len(marks) else None
        if _CREDITS.search(text) and (not duration or t > duration * 0.6):
            out["cr"] = t
        elif _RECAP.search(text) and end is not None and end - t <= 600:
            skips.append([t, end, SKIP_RECAP])
        elif _INTRO.search(text) and end is not None and end - t <= 240:
            skips.append([t, end, SKIP_INTRO])
        elif _START.search(text) and i > 0 and t <= 900 and not skips:
            # "the episode starts here": everything before it is recap / titles
            skips.append([0, t, SKIP_INTRO])
    if skips:
        out["k"] = skips
    if len(marks) >= 3:
        out["ch"] = times
    return out or None
