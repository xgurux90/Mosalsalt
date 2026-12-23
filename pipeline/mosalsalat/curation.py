"""Hand corrections, missing-episode checks, a publish guard and the "needs attention" list.

* ``corrections.yaml`` (in the pipeline folder) holds fixes by hand: a series' title,
  countries, year, poster or kind, hiding a series or single videos, merging two series
  into one, and splitting a season off into a series of its own. They are applied to every
  catalog the builder writes, so they survive every run.
* GitHub issues labelled ``catalog-fix`` (a maintainer adds the label once the fix looks
  right) carry the same fixes as ``fix:`` lines or as the "Catalog fix" issue form; the
  Catalog workflow downloads them before a run and closes them afterwards.
"""
from __future__ import annotations

import collections
import difflib
import hashlib
import json
import logging
import re
from pathlib import Path

import yaml

from .arabic import normalize

log = logging.getLogger(__name__)

SERIES_FIELDS = {"title", "countries", "year", "poster", "kind", "overview", "titleEn", "hide"}
ARAB = {"SY", "EG", "JO", "LB", "PS", "IQ", "SA", "KW", "AE", "QA", "BH", "OM", "MA", "TN", "DZ", "YE", "SD", "LY"}


# ---------------------------------------------------------------------------
# Loading
# ---------------------------------------------------------------------------
def empty() -> dict:
    return {"series": [], "merge": [], "split": [], "hide_videos": []}


def load_corrections(*paths: Path) -> dict:
    """All corrections files that exist, combined (later files add to earlier ones)."""
    out = empty()
    for p in paths:
        if not p or not Path(p).exists():
            continue
        try:
            data = yaml.safe_load(Path(p).read_text(encoding="utf-8")) or {}
        except yaml.YAMLError as exc:
            log.warning("could not read %s: %s", p, exc)
            continue
        for k in out:
            out[k].extend(data.get(k) or [])
    return out


# ---------------------------------------------------------------------------
# Issues ("catalog-fix")
# ---------------------------------------------------------------------------
_FIX_LINE = re.compile(r"^\s*fix\s*:\s*(\w+)\s*=\s*(.+?)\s*$", re.IGNORECASE | re.MULTILINE)
_SERIES_ID = re.compile(r"`(s[0-9a-f]{10})`")
_SERIES_LINE = re.compile(r"\*\*Series:\*\*\s*(.+?)\s*(?:\(`s[0-9a-f]{10}`\))?\s*$", re.MULTILINE)
_FORM_FIELD = re.compile(r"^###\s*(.+?)\s*\n+(.+?)(?=\n###|\Z)", re.MULTILINE | re.DOTALL)
_VIDEO_ID = re.compile(r"(?:v=|youtu\.be/|/shorts/|^)([A-Za-z0-9_-]{11})(?:\W|$)")
_FORM_WHAT = {
    "title": "title", "name": "title", "الاسم": "title", "العنوان": "title",
    "country": "countries", "countries": "countries", "البلد": "countries",
    "year": "year", "السنة": "year",
    "poster": "poster", "picture": "poster", "الصورة": "poster",
    "kind": "kind", "type": "kind", "النوع": "kind",
    "hide series": "hide", "hide": "hide", "اخفاء المسلسل": "hide",
    "hide episode": "hide_video", "hide video": "hide_video", "اخفاء حلقه": "hide_video",
    "merge": "merge", "merge into": "merge", "دمج": "merge",
    "split season": "split", "split": "split", "فصل موسم": "split",
}
TRUSTED = {"OWNER", "MEMBER", "COLLABORATOR"}


def parse_issue(issue: dict, comments: list[dict] | None = None) -> dict:
    """Corrections asked for in one issue: ``fix: field = value`` lines (in the issue or in
    comments by the repository's people), or the "Catalog fix" issue form."""
    body = issue.get("body") or ""
    texts = [body] + [c.get("body") or "" for c in comments or [] if c.get("author_association") in TRUSTED]
    target = _target(issue.get("title") or "", body)
    out = empty()
    fixes: list[tuple[str, str]] = []
    for t in texts:
        fixes += [(k.lower(), v) for k, v in _FIX_LINE.findall(t)]
    form = {normalize(k): v.strip() for k, v in _FORM_FIELD.findall(body)}
    if form:
        series = next((v for k, v in form.items() if k in ("series", "المسلسل")), None)
        what = next((v for k, v in form.items() if k in ("what is wrong", "what", "المشكله")), None)
        value = next((v for k, v in form.items() if k in ("correct value", "value", "القيمه الصحيحه")), None)
        if series and series != "_No response_":
            target = _target(series, series) or target
        if what and value and value != "_No response_":
            fixes.append((_FORM_WHAT.get(normalize(what), normalize(what)), value))
    if not target:
        return out
    entry: dict = dict(target)
    for key, value in fixes:
        key = _FORM_WHAT.get(key, key)
        if key == "title":
            entry["title"] = value
        elif key in ("country", "countries"):
            entry["countries"] = [c.strip().upper() for c in re.split(r"[,\s،]+", value) if c.strip()]
        elif key == "year" and value.strip().isdigit():
            entry["year"] = int(value.strip())
        elif key in ("poster", "kind", "overview"):
            entry[key] = value.strip()
        elif key == "hide":
            entry["hide"] = value.strip().lower() not in ("no", "false", "0", "لا")
        elif key in ("hide_video", "video"):
            out["hide_videos"] += [m for m in _VIDEO_ID.findall(value)]
        elif key == "merge":
            out["merge"].append({"into": _target(value, value) or {"match": value}, "from": [target]})
        elif key == "split":
            m = re.match(r"\s*(\d+)\s*(?:as|=>|->|:)?\s*(.*)$", value)
            if m:
                out["split"].append({**target, "season": int(m.group(1)),
                                     "as": m.group(2).strip() or None})
    if len(entry) > len(target):
        out["series"].append(entry)
    return out


def _target(title: str, body: str) -> dict | None:
    m = re.fullmatch(r"\s*`?(s[0-9a-f]{10})`?\s*", title or "")
    if m:
        return {"id": m.group(1)}
    m = _SERIES_ID.search(body) or _SERIES_ID.search(title)
    if m:
        return {"id": m.group(1)}
    m = _SERIES_LINE.search(body)
    if m:
        return {"match": m.group(1).strip()}
    m = re.match(r"^\s*\[(.+?)\]", title)
    if m:
        return {"match": m.group(1).strip()}
    t = (title or "").strip()
    return {"match": t} if t and "\n" not in t and len(t) < 80 else None


def issues_to_corrections(issues: list[dict]) -> tuple[dict, list[int]]:
    """Combined corrections from downloaded issues ([{issue, comments}]) and the issue
    numbers that asked for something the builder understood."""
    out, used = empty(), []
    for item in issues:
        issue = item.get("issue") or item
        c = parse_issue(issue, item.get("comments"))
        if any(c[k] for k in c):
            for k in out:
                out[k].extend(c[k])
            used.append(issue.get("number"))
    return out, [n for n in used if n is not None]


# ---------------------------------------------------------------------------
# Applying
# ---------------------------------------------------------------------------
def _find(series: list[dict], target: dict) -> dict | None:
    if not isinstance(target, dict):
        target = {"match": str(target)}
    if target.get("id"):
        return next((s for s in series if s["id"] == target["id"]), None)
    want = normalize(target.get("match") or target.get("title") or "")
    if not want:
        return None
    hits = [s for s in series if normalize(s["title"]) == want]
    return hits[0] if len(hits) == 1 else (max(hits, key=lambda s: s.get("views", 0)) if hits else None)


def apply_corrections(catalog: dict, corr: dict, report: list[str] | None = None) -> int:
    """Changes ``catalog`` in place; returns how many corrections took effect."""
    series: list[dict] = catalog["series"]
    done = 0
    notes = report if report is not None else []

    hidden = set(corr.get("hide_videos") or [])
    if hidden:
        for s in series:
            for se in s["seasons"]:
                before = len(se["episodes"])
                se["episodes"] = [e for e in se["episodes"] if e["v"] not in hidden]
                for e in se["episodes"]:
                    if e.get("a"):
                        e["a"] = [v for v in e["a"] if v not in hidden] or None
                        if not e["a"]:
                            e.pop("a")
                done += before - len(se["episodes"])
            s["seasons"] = [se for se in s["seasons"] if se["episodes"]]

    for m in corr.get("merge") or []:
        into = _find(series, m.get("into"))
        if into is None:
            notes.append(f"- correction: merge target not found: {m.get('into')}")
            continue
        for src in m.get("from") or []:
            s = _find(series, src)
            if s is None or s is into:
                notes.append(f"- correction: series to merge not found: {src}")
                continue
            n = max((se["n"] for se in into["seasons"]), default=0)
            for se in s["seasons"]:
                n += 1
                into["seasons"].append({**se, "n": n})
            into["updatedAt"] = max(into.get("updatedAt", 0), s.get("updatedAt", 0))
            for k in ("views", "weekViews"):
                if s.get(k):
                    into[k] = into.get(k, 0) + s[k]
            series.remove(s)
            done += 1

    for sp in corr.get("split") or []:
        s = _find(series, sp)
        season = next((se for se in (s or {}).get("seasons", []) if se["n"] == sp.get("season")), None)
        if s is None or season is None or len(s["seasons"]) < 2:
            notes.append(f"- correction: season to split off not found: {sp}")
            continue
        s["seasons"].remove(season)
        title = sp.get("as") or f"{s['title']} {season['n']}"
        new = {k: v for k, v in s.items() if k not in ("seasons", "airs", "tmdbId", "overview", "poster", "backdrop")}
        new.update(id="s" + hashlib.sha1(f"split:{s['id']}:{season['n']}".encode()).hexdigest()[:10],
                   title=title, seasons=[{**season, "n": 1}])
        series.append(new)
        done += 1

    for fix in corr.get("series") or []:
        s = _find(series, fix)
        if s is None:
            notes.append(f"- correction: series not found: {fix.get('id') or fix.get('match')}")
            continue
        if fix.get("hide"):
            series.remove(s)
            done += 1
            continue
        for k in SERIES_FIELDS - {"hide"}:
            if k in fix and fix[k] not in (None, ""):
                v = fix[k]
                if k == "countries" and isinstance(v, str):
                    v = [v]
                s[k] = v
        done += 1
    return done


# ---------------------------------------------------------------------------
# Missing episodes
# ---------------------------------------------------------------------------
def missing_numbers(numbers: list[int], expected: int | None) -> list[int] | None:
    """Episode numbers 1..expected that we don't have, or None when the count can't be
    trusted (more episodes than expected, or most of them missing: a different production)."""
    if not expected or expected < 3 or not numbers:
        return None
    have = {n for n in numbers if isinstance(n, int) and n > 0}
    if max(have, default=0) > expected + 2 or len(have) < 0.5 * expected:
        return None
    return [n for n in range(1, expected + 1) if n not in have]


STRAY_AFTER = 5


def internal_gaps(numbers: list[int]) -> list[int] | None:
    """Numbers missing between 1 and the highest episode we have ("1-10, 12-30" -> [11]),
    or None when the numbering can't be trusted (too few episodes, or most of them missing)."""
    have = {n for n in numbers if isinstance(n, int) and n > 0}
    if len(have) < 5:
        return None
    top = max(have)
    if top > 400 or len(have) < 0.7 * top:
        return None
    before = max(have - {top})
    if top - before > STRAY_AFTER and len(have) == before + 1:
        return []   # 1-39, then one "48": a wrong number on the last video, not eight missing ones
    return [n for n in range(1, top + 1) if n not in have]


def ranges(numbers: list[int]) -> str:
    """[12, 13, 14, 15, 20] -> "12-15, 20"."""
    out: list[str] = []
    nums = sorted(set(numbers))
    i = 0
    while i < len(nums):
        j = i
        while j + 1 < len(nums) and nums[j + 1] == nums[j] + 1:
            j += 1
        out.append(str(nums[i]) if i == j else f"{nums[i]}-{nums[j]}")
        i = j + 1
    return ", ".join(out)


# ---------------------------------------------------------------------------
# Publish guard
# ---------------------------------------------------------------------------
MAX_DROP = 0.05


def counts(catalog: dict) -> tuple[int, int]:
    return (len(catalog.get("series", [])),
            sum(len(se["episodes"]) for s in catalog.get("series", []) for se in s.get("seasons", [])))


def publish_guard(old: dict | None, new: dict, max_drop: float = MAX_DROP) -> str | None:
    """A reason not to publish ``new`` (noticeably fewer series or episodes than the
    published catalog), or None when it looks fine."""
    if not old or not old.get("series"):
        return None
    (os_, oe), (ns, ne) = counts(old), counts(new)
    if ns < os_ * (1 - max_drop):
        return f"series dropped from {os_} to {ns} (more than {max_drop:.0%})"
    if ne < oe * (1 - max_drop):
        return f"episodes dropped from {oe} to {ne} (more than {max_drop:.0%})"
    return None


# ---------------------------------------------------------------------------
# Needs attention
# ---------------------------------------------------------------------------
def needs_attention(catalog: dict, state: dict, limit: int = 25) -> list[str]:
    """Markdown lines: things a person should look at (one list a week is enough)."""
    series = catalog["series"]
    lines: list[str] = []

    gaps = []
    for s in series:
        if s.get("kind") == "show" or s.get("status") == "ongoing":
            continue
        for se in s["seasons"]:
            nums = sorted({e["n"] for e in se["episodes"]})
            if len(nums) < 3:
                continue
            holes = [n for n in range(1, nums[-1] + 1) if n not in set(nums)]
            if holes and len(holes) <= len(nums):
                gaps.append((len(holes), s, se["n"], holes))
    gaps.sort(key=lambda g: (-g[1].get("views", 0)))
    lines += ["### Gaps in the episode numbers", ""]
    lines += [f"- {s['title']} (`{s['id']}`), season {n}: missing {ranges(h)}" for _, s, n, h in gaps[:limit]] or ["- none"]
    if len(gaps) > limit:
        lines.append(f"- … and {len(gaps) - limit} more")

    lines += ["", "### Names that look like the same series", ""]
    pairs = near_duplicates(series)
    lines += [f"- {a['title']} (`{a['id']}`) / {b['title']} (`{b['id']}`)" for a, b in pairs[:limit]] or ["- none"]

    lines += ["", "### Seasons that may mix series", ""]
    mixed = mixed_seasons(series, state)
    lines += [f"- {s['title']} (`{s['id']}`), season {n}: {share:.0%} of the episode titles name it"
              for s, n, share in mixed[:limit]] or ["- none"]

    lines += ["", "### The 300 most watched: what they still miss", ""]
    lines += top_gaps(series)
    lines += ["", "### Most watched without a poster", ""]
    no_poster = sorted((s for s in series if not s.get("poster") and s.get("kind") != "show"),
                       key=lambda s: -s.get("views", 0))
    lines += [f"- {s['title']} (`{s['id']}`): {s.get('views', 0):,} views" for s in no_poster[:limit]] or ["- none"]
    lines += ["", "Fix any of these in `pipeline/corrections.yaml`, or open an issue with `fix:` lines "
              "and label it `catalog-fix`.", ""]
    return lines


def top_gaps(series: list[dict], top: int = 300) -> list[str]:
    """How many of the most-watched series (programmes aside) lack a poster, story or cast:
    these are looked up first on every run, so the numbers should shrink run by run."""
    best = sorted((s for s in series if s.get("kind") != "show"), key=lambda s: -s.get("views", 0))[:top]
    if not best:
        return ["- none"]
    missing = {"poster": 0, "story": 0, "cast": 0, "TMDB match": 0}
    for s in best:
        missing["poster"] += not s.get("poster")
        missing["story"] += not s.get("overview")
        missing["cast"] += not s.get("cast")
        missing["TMDB match"] += not s.get("tmdbId")
    return [f"- without {k}: {n} of {len(best)}" for k, n in missing.items()]


def near_duplicates(series: list[dict], ratio: float = 0.9) -> list[tuple[dict, dict]]:
    """Different series whose names are almost the same (a typo apart)."""
    blocks: dict[str, list[dict]] = collections.defaultdict(list)
    for s in series:
        k = normalize(s["title"]).replace(" ", "")
        if len(k) >= 4:
            blocks[k[:3]].append(s)
    out = []
    for group in blocks.values():
        if len(group) > 400:
            continue
        for i, a in enumerate(group):
            ka = normalize(a["title"]).replace(" ", "")
            for b in group[i + 1:]:
                if a.get("kind") != b.get("kind") or "(" in a["title"] or "(" in b["title"]:
                    continue
                kb = normalize(b["title"]).replace(" ", "")
                if ka == kb or abs(len(ka) - len(kb)) > 2:
                    continue
                if difflib.SequenceMatcher(None, ka, kb).ratio() >= ratio:
                    out.append((a, b))
    out.sort(key=lambda p: -(p[0].get("views", 0) + p[1].get("views", 0)))
    return out


def mixed_seasons(series: list[dict], state: dict, threshold: float = 0.6) -> list[tuple[dict, int, float]]:
    """Seasons whose episodes mostly don't carry the series' name (a playlist of several
    series, or the wrong series picked)."""
    from .parsing import extract_series_title   # (here to keep imports light)
    titles: dict[str, str] = {}
    for pl in state.get("playlists", {}).values():
        for it in pl.get("items", []):
            titles[it[0]] = it[1]
    out = []
    for s in series:
        if s.get("kind") == "show":
            continue
        want = normalize(s["title"].split(" (")[0]).replace(" ", "")
        for se in s["seasons"]:
            names = [normalize(extract_series_title(titles[e["v"]])).replace(" ", "")
                     for e in se["episodes"] if e["v"] in titles]
            names = [n for n in names if n]
            if len(names) < 5:
                continue
            share = sum(1 for n in names if want in n or n in want) / len(names)
            if share < threshold:
                out.append((s, se["n"], share))
    out.sort(key=lambda x: -x[0].get("views", 0))
    return out


def collapse_notes(report: list[str], prefix: str = "- no TMDB match: ", keep: int = 40) -> list[str]:
    """The same "no TMDB match" line many times over becomes one count and a short list."""
    hits = [r[len(prefix):] for r in report if r.startswith(prefix)]
    if not hits:
        return report
    other = [r for r in report if not r.startswith(prefix)]
    uniq = list(dict.fromkeys(hits))
    line = f"- no TMDB match: {len(uniq)} titles (e.g. " + "، ".join(uniq[:keep]) + ("…" if len(uniq) > keep else "") + ")"
    return other + [line]


def write_json(path: Path, data) -> None:
    path.write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8")


GAP_HISTORY = 30   # full runs remembered


def gap_counts(series: list[dict]) -> dict[str, int]:
    """Series that lack episodes, that start partway, and that have no first season."""
    dramas = [s for s in series if s.get("kind") != "show"]
    return {
        "gaps": sum(1 for s in dramas if any(se.get("missing") for se in s["seasons"])),
        "partway": sum(1 for s in dramas if any(se.get("first") for se in s["seasons"])),
        "nofirst": sum(1 for s in dramas if s["seasons"] and min(se["n"] for se in s["seasons"]) > 1),
    }


def gap_lines(series: list[dict], state: dict, today: dt.date, keep: bool) -> list[str]:
    """The report's lines on incomplete series, with the change since the last full run.
    [keep]: a full run, whose numbers are remembered."""
    now = gap_counts(series)
    history = state.setdefault("gapHistory", {})
    before = history.get(max((d for d in history if d < today.isoformat()), default=""), {})

    def shown(name: str) -> str:
        change = now[name] - before[name] if name in before else 0
        return f"{now[name]}" + (f" ({change:+d})" if change else "")
    if keep:
        history[today.isoformat()] = now
        for old in sorted(history)[:-GAP_HISTORY]:
            del history[old]
    return [f"* Incomplete series: with missing episodes {shown('gaps')}, starting partway {shown('partway')}, "
            f"without their first season {shown('nofirst')}; whole uploads searched for so far: "
            f"{len(state.get('discovery', {}).get('gapsSearched', {}))}"]
