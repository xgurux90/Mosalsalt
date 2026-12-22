"""Weekly catalog check: series whose data looks wrong, for a maintainer to look at (on top of
the daily report's "Needs attention", which this doesn't repeat).

    python -m mosalsalat.quality catalog.json.gz > report.md

Nothing is changed: the report (a GitHub issue, updated each week) lists what to check,
most-watched first, and how to fix it ("fix:" lines in a catalog-fix issue or corrections.yaml).
"""
from __future__ import annotations

import collections
import datetime as dt
import gzip
import json
import os
import re
import sys

from .arabic import normalize

PER_SECTION = 25
MOST_WATCHED = 500
_JUNK_TITLE = re.compile(r"الحلقه|حلقه\s*\d|\bepisode\b|\bep\s*\d|[|#]|\bfull\b|كامله|\bHD\b", re.I)


def _views(s: dict) -> int:
    return s.get("views") or 0


def _episodes(s: dict) -> int:
    return sum(len(se.get("episodes") or []) or se.get("c", 0) for se in s.get("seasons") or [])


def check(catalog: dict, this_year: int | None = None) -> dict[str, list[tuple[dict, str]]]:
    """Problems by kind: {section: [(series, note), ...]}, most-watched first."""
    this_year = this_year or dt.date.today().year
    series = catalog.get("series") or []
    out: dict[str, list[tuple[dict, str]]] = collections.defaultdict(list)
    for s in series:
        title = s.get("title") or ""
        year = s.get("year")
        if year is not None and not 1950 <= year <= this_year + 1:
            out["Year looks wrong"].append((s, f"year {year}"))
        if _JUNK_TITLE.search(normalize(title)) or len(title) > 60:
            out["Title looks like a video title"].append((s, title))
        if s.get("kind", "series") == "series" and _episodes(s) < 3:
            out["Series with fewer than 3 episodes"].append((s, f"{_episodes(s)} episodes"))
        if not s.get("year") and not s.get("ramadan"):
            out["No year"].append((s, ""))
    # The most watched first: what people open most should have its picture and story.
    dramas = sorted((s for s in series if s.get("kind", "series") == "series"), key=lambda s: -_views(s))
    for s in dramas[:MOST_WATCHED]:
        lacks = [w for w, k in (("poster", "poster"), ("description", "overview"), ("cast", "cast")) if not s.get(k)]
        if "poster" in lacks or "description" in lacks:
            out["Most watched, without details"].append((s, "no " + ", ".join(lacks)))
    # The same title twice (same kind; a remake in another year is fine).
    by_title: dict[tuple, list[dict]] = collections.defaultdict(list)
    for s in series:
        by_title[(normalize(s.get("title") or ""), s.get("kind", "series"))].append(s)
    for group in by_title.values():
        if len(group) < 2:
            continue
        years = [g.get("year") for g in group]
        if any(a is None or b is None or abs(a - b) <= 2 for i, a in enumerate(years) for b in years[i + 1:]):
            for g in group:
                others = ", ".join(f"`{o['id']}`" for o in group if o is not g)
                out["Same title twice"].append((g, f"also {others}"))
    # The same YouTube playlist in two series.
    owners: dict[str, list[dict]] = collections.defaultdict(list)
    for s in series:
        for se in s.get("seasons") or []:
            if se.get("playlistId"):
                owners[se["playlistId"]].append(s)
    for pid, group in owners.items():
        if len({g["id"] for g in group}) > 1:
            for g in group:
                out["Playlist in two series"].append((g, f"playlist `{pid}`"))
    for k in out:
        seen: set[str] = set()
        out[k] = [p for p in sorted(out[k], key=lambda p: -_views(p[0]))
                  if not (p[0]["id"] in seen or seen.add(p[0]["id"]))]
    return dict(out)


HOW_TO_FIX = {
    "Year looks wrong": "`fix: year = 2004`",
    "Title looks like a video title": "`fix: title = …`",
    "Series with fewer than 3 episodes": "check the playlist; `fix: hide` if it isn't a series",
    "Most watched, without details": "its original or fuller name under `original:` in `pipeline/names.yaml`",
    "No year": "`fix: year = …`",
    "Same title twice": "`fix: merge = <the other series id>`, or a different title if they are different works",
    "Playlist in two series": "`fix: hide_playlist = <playlist id>` on the wrong one",
}


def report(problems: dict[str, list[tuple[dict, str]]], total: int, repo: str | None = None) -> str:
    count = sum(len(v) for v in problems.values())
    lines = [
        "Weekly check of the published catalog: series whose data looks wrong. Nothing was changed.",
        f"**{count}** to look at, among {total} titles. Most-watched first; up to {PER_SECTION} per kind.",
        "",
        "To fix one, open a *Catalog fix* issue for it (or comment on one) with a `fix:` line, or add it to "
        "`pipeline/corrections.yaml`.",
        "",
        "Also see **Needs attention** in the daily " + (f"[catalog report](https://github.com/{repo}/blob/catalog/REPORT.md)"
                                                         if repo else "catalog report (REPORT.md, catalog branch)") +
        " (gaps in episode "
        "numbers, near-identical names, seasons that mix series, popular series without a poster).",
        "",
    ]
    if not count:
        lines.append("Nothing found this week. 🎉")
    for section, items in sorted(problems.items(), key=lambda kv: -len(kv[1])):
        lines += [f"### {section} ({len(items)})", f"How to fix: {HOW_TO_FIX.get(section, '')}", ""]
        for s, note in items[:PER_SECTION]:
            views = f" · {_views(s):,} views" if _views(s) else ""
            lines.append(f"- [ ] **{s.get('title')}** (`{s['id']}`){views}" + (f" — {note}" if note else ""))
        if len(items) > PER_SECTION:
            lines.append(f"- … and {len(items) - PER_SECTION} more")
        lines.append("")
    return "\n".join(lines)


def main(argv: list[str]) -> int:
    path = argv[1] if len(argv) > 1 else "catalog.json.gz"
    opener = gzip.open if path.endswith(".gz") else open
    with opener(path, "rt", encoding="utf-8") as fh:
        catalog = json.load(fh)
    print(report(check(catalog), len(catalog.get("series") or []), os.environ.get("GITHUB_REPOSITORY")))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
