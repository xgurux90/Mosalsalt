"""Looking at pictures, for the catalog:

* **colour** - the main colour of each card's picture, so the apps can show it while the
  picture loads instead of grey;
* **art** - for series without a poster, the clearest frame of the first episode (YouTube
  keeps three frames of every video besides its thumbnail), behind the drawn poster;
* **backdrop** - for series without a TMDB backdrop, the first episode's full-HD thumbnail
  when it has one;
* **same series uploaded twice** - two series whose first episodes are the same video
  content (same lengths, same frames) under different names.

Everything downloaded is remembered in the builder's state, so each picture is fetched once.
All of it is free: YouTube's picture server (i.ytimg.com) and the poster sites need no key.
"""
from __future__ import annotations

import concurrent.futures
import difflib
import io
import logging
import time

import requests
from PIL import Image, ImageFilter, ImageStat

from .arabic import normalize
from .enrich import two_works
from .parsing import KIND_SHOW

log = logging.getLogger(__name__)

YT = "https://i.ytimg.com/vi/{v}/{name}.jpg"
FRAMES = ("hq1", "hq2", "hq3")          # frames at about 25 / 50 / 75 % of the video (480x360)
WORKERS = 6
TIMEOUT = 10
SAME_HASH_BITS = 6                      # frame fingerprints this close (of 64 bits) are the same picture
SAME_LENGTH = 0.03                      # episode lengths within 3 %


def fingerprint(img: Image.Image) -> int:
    """A 64-bit difference hash: near-identical pictures give near-identical numbers."""
    img = _crop_bars(img).convert("L").resize((9, 8), Image.Resampling.LANCZOS)
    px = list(img.getdata())
    bits = 0
    for row in range(8):
        for col in range(8):
            bits = (bits << 1) | (px[row * 9 + col] > px[row * 9 + col + 1])
    return bits


def distance(a: int, b: int) -> int:
    return bin(a ^ b).count("1")


def main_colour(img: Image.Image) -> int:
    """The picture's main colour as 0xRRGGBB, skipping near-black / near-white (bars, captions)."""
    small = _crop_bars(img).convert("RGB").resize((48, 48))
    pal = small.quantize(colors=8, method=Image.Quantize.MEDIANCUT)
    palette = pal.getpalette() or []
    counts = sorted(pal.getcolors() or [], reverse=True)
    for _, idx in counts:
        r, g, b = palette[idx * 3: idx * 3 + 3]
        light = (max(r, g, b) + min(r, g, b)) / 2
        if 28 < light < 235:
            return (r << 16) | (g << 8) | b
    r, g, b = (int(x) for x in ImageStat.Stat(small).mean[:3])
    return (r << 16) | (g << 8) | b


def clarity(img: Image.Image) -> float:
    """How good a frame is as artwork: sharp, not dark, not flat, some colour."""
    img = _crop_bars(img).convert("RGB").resize((160, 90))
    grey = img.convert("L")
    stat = ImageStat.Stat(grey)
    brightness, contrast = stat.mean[0], stat.stddev[0]
    edges = ImageStat.Stat(grey.filter(ImageFilter.FIND_EDGES)).mean[0]
    r, g, b = (ImageStat.Stat(img.getchannel(c)).mean[0] for c in "RGB")
    colourful = (abs(r - g) + abs(g - b) + abs(b - r)) / 3
    score = edges * 2 + contrast + colourful * 0.5
    if brightness < 40:          # a dark scene / fade to black
        score *= 0.3
    if brightness > 225:         # a white title card
        score *= 0.5
    if contrast < 18:            # one flat colour
        score *= 0.3
    return round(score, 1)


def _crop_bars(img: Image.Image) -> Image.Image:
    """hqdefault / hqN are 4:3 with black bars above and below a 16:9 picture: cut them off."""
    w, h = img.size
    if w and h and abs(w / h - 4 / 3) < 0.01:
        bar = round((h - w * 9 / 16) / 2)
        return img.crop((0, bar, w, h - bar))
    return img


class Pictures:
    """Downloads pictures in parallel and remembers what it learned in ``state["images"]``."""

    def __init__(self, state: dict, session: requests.Session | None = None, deadline: float | None = None,
                 limit: int = 4000):
        self.mem = state.setdefault("images", {})
        for k in ("hash", "colour", "score", "maxres", "poster"):
            self.mem.setdefault(k, {})
        self.session = session or requests.Session()
        self.session.headers.setdefault("User-Agent", "mosalsalat-catalog/1.0")
        self.deadline = deadline
        self.left = limit
        self.fetched = 0

    def _out_of_time(self) -> bool:
        return self.left <= 0 or (self.deadline is not None and time.monotonic() > self.deadline)

    def _get(self, url: str) -> Image.Image | None:
        try:
            r = self.session.get(url, timeout=TIMEOUT)
        except requests.RequestException:
            return None
        if r.status_code != 200 or not r.content:
            return None
        try:
            img = Image.open(io.BytesIO(r.content))
            img.load()
            return img
        except Exception:   # not a picture
            return None

    def _run(self, jobs: list[tuple[str, str, str]]) -> None:
        """jobs: (kind, key, url). Stores results; a missing picture is remembered as such (0 / "")."""
        jobs = [j for j in jobs if j[1] not in self.mem[j[0]]]
        if not jobs:
            return
        jobs = list(dict.fromkeys(jobs))
        if self._out_of_time():
            return
        jobs = jobs[: self.left]
        self.left -= len(jobs)

        def work(job):
            if self.deadline is not None and time.monotonic() > self.deadline:
                return job, None, False
            return job, self._get(job[2]), True

        with concurrent.futures.ThreadPoolExecutor(WORKERS) as pool:
            for (kind, key, url), img, tried in pool.map(work, jobs):
                if not tried:
                    continue
                self.fetched += 1
                if kind == "hash":
                    # A missing frame comes back as YouTube's grey placeholder (120x90) or an error.
                    self.mem["hash"][key] = format(fingerprint(img), "x") if img and img.size[0] > 120 else ""
                elif kind == "colour":
                    self.mem["colour"][key] = main_colour(img) if img else -1
                elif kind == "score":
                    self.mem["score"][key] = clarity(img) if img and img.size[0] > 120 else 0
                elif kind == "poster":
                    self.mem["poster"][key] = clarity(_middle(img)) if img and img.size[0] > 120 else 0
                elif kind == "maxres":
                    self.mem["maxres"][key] = 1 if img and img.size[0] >= 1280 else 0

    # ------------------------------------------------------------------ what the catalog gets

    def colour_of(self, url: str | None) -> int | None:
        c = self.mem["colour"].get(small_version(url)) if url else None
        return c if c is not None and c >= 0 else None

    def hash_of(self, vid: str, frame: str = "hq1") -> int | None:
        h = self.mem["hash"].get(f"{vid}/{frame}")
        return int(h, 16) if h else None

    def best_frame(self, vid: str) -> str | None:
        scores = {f: self.mem["score"].get(f"{vid}/{f}") for f in ("hqdefault",) + FRAMES}
        known = {f: s for f, s in scores.items() if s}
        if not known:
            return None
        best = max(known, key=known.get)
        return YT.format(v=vid, name=best)

    def poster_frame(self, s: dict) -> str | None:
        """The best picture for a drawn poster among frames of several episodes, once a few were seen."""
        scores = {(v, f): p for v in poster_videos(s) for f in FRAMES
                  if (p := self.mem["poster"].get(f"{v}/{f}"))}
        if len(scores) < len(FRAMES):
            return None
        v, f = max(scores, key=lambda k: (scores[k], k))
        return YT.format(v=v, name=f)

    def has_maxres(self, vid: str) -> bool:
        return self.mem["maxres"].get(vid) == 1

    def fetch_for(self, series_list: list[dict]) -> int:
        """Fetches what these series need, most-watched first, until the time / count runs out."""
        before = self.fetched
        ordered = sorted(series_list, key=lambda s: -s.get("views", 0))
        # 1. card colours (posters, else the thumbnail), 2. artwork frames for series
        # without a poster, 3. HD backdrops, 4. fingerprints of the first two episodes.
        self._run([("colour", small_version(u), small_version(u)) for s in ordered
                   if (u := s.get("poster") or s.get("thumb"))])
        art = []
        for s in ordered:
            if not s.get("poster") and (v := first_video(s)):
                art += [("score", f"{v}/{f}", YT.format(v=v, name=f)) for f in ("hqdefault",) + FRAMES]
        self._run(art)
        self._run([("maxres", v, YT.format(v=v, name="maxresdefault")) for s in ordered
                   if not s.get("backdrop") and (v := first_video(s))])
        prints = []
        for s in ordered:
            for v in first_videos(s, 2):
                prints.append(("hash", f"{v}/hq1", YT.format(v=v, name="hq1")))
        self._run(prints)
        # 5. More frames to choose a drawn poster's picture from: dramas and cartoons without one.
        self._run([("poster", f"{v}/{f}", YT.format(v=v, name=f)) for s in ordered
                   if not s.get("poster") and s.get("kind") != KIND_SHOW for v in poster_videos(s) for f in FRAMES])
        return self.fetched - before

    def apply(self, series_list: list[dict]) -> dict[str, int]:
        """Adds colour / art / backdrop to the series from what is known. Returns counts."""
        n = {"colour": 0, "art": 0, "backdrop": 0}
        for s in series_list:
            if (c := self.colour_of(s.get("poster") or s.get("thumb"))) is not None:
                s["color"] = c
                n["colour"] += 1
            v = first_video(s)
            if not v:
                continue
            if not s.get("poster") and (art := self.poster_frame(s) or self.best_frame(v)):
                s["art"] = art
                n["art"] += 1
            if not s.get("backdrop") and self.has_maxres(v):
                s["backdrop"] = YT.format(v=v, name="maxresdefault")
                n["backdrop"] += 1
        return n


def poster_videos(s: dict) -> list[str]:
    """Three episodes to look for a poster's picture in: not the openings they all share, and not
    the last ones, which give the ending away."""
    eps = [e["v"] for season in (s.get("seasons") or [])[:1] for e in season.get("episodes") or []]
    return list(dict.fromkeys(eps[i] for i in (0, len(eps) // 4, len(eps) // 2))) if eps else []


def _middle(img: Image.Image) -> Image.Image:
    """The part a poster shows of a wide frame: its middle, as wide as it is high."""
    img = _crop_bars(img)
    w, h = img.size
    side = min(w, h)
    return img.crop(((w - side) // 2, 0, (w + side) // 2, side))


def small_version(url: str | None) -> str | None:
    """A smaller copy of a poster where the site offers one (only its colours are needed)."""
    if not url:
        return url
    if "image.tmdb.org/t/p/" in url:
        head, _, tail = url.partition("/t/p/")
        return f"{head}/t/p/w92/{tail.split('/', 1)[1]}" if "/" in tail else url
    return url


def first_video(s: dict) -> str | None:
    for season in s.get("seasons") or []:
        for e in season.get("episodes") or []:
            return e["v"]
    thumb = s.get("thumb") or ""
    return thumb.split("/vi/", 1)[1].split("/", 1)[0] if "/vi/" in thumb else None


def first_videos(s: dict, n: int) -> list[str]:
    out = []
    for season in s.get("seasons") or []:
        for e in season.get("episodes") or []:
            out.append(e["v"])
            if len(out) == n:
                return out
    return out


def _episodes(s: dict, n: int) -> list[dict]:
    return [e for season in s.get("seasons") or [] for e in season.get("episodes") or []][:n]


TRIM = 3          # seconds an episode may differ once a steady difference (another opening) is taken off
MAX_OFFSET = 60


def same_recording(a: dict, b: dict) -> bool:
    """Most episodes with the same number last equally long, but for a steady difference (one
    channel's opening titles). Two series one channel starts with the same clip don't pass."""
    la, lb = ({(se["n"], e["n"]): e["d"] for se in x["seasons"] for e in se["episodes"] if e.get("d")} for x in (a, b))
    diffs = sorted(la[k] - lb[k] for k in la if k in lb)
    if len(diffs) < 2:
        return False
    usual = diffs[len(diffs) // 2]
    if abs(usual) > MAX_OFFSET:
        return False
    alike = sum(1 for d in diffs if abs(d - usual) <= TRIM)
    return alike >= (len(diffs) if len(diffs) < 4 else 0.4 * len(diffs) if len(diffs) >= 40 else 0.6 * len(diffs))


def _parts_of_one(a: str, b: str) -> bool:
    """"المداح أسطورة العشق" / "المداح أسطورة الوادي": parts of one work, each with its own name."""
    wa, wb = normalize(a).split(), normalize(b).split()
    n = 0
    while n < min(len(wa), len(wb)) and wa[n] == wb[n]:
        n += 1
    ra, rb = "".join(wa[n:]), "".join(wb[n:])
    return n > 0 and bool(ra and rb) and difflib.SequenceMatcher(None, ra, rb).ratio() < 0.75


def same_uploads(series_list: list[dict], pics: Pictures) -> list[tuple[dict, dict]]:
    """Pairs of series whose first two episodes are the same videos uploaded twice: same
    lengths (within 3 %) and the same frame a quarter of the way in, and whose other episodes
    are as long as each other too. Never two series known as different works. Frames of the video
    itself are compared, not thumbnails, which channels often design from one template."""
    keyed = []
    for s in series_list:
        eps = _episodes(s, 2)
        if s.get("kind") == "show":
            continue   # programmes: a studio looks the same every day
        if len(eps) < 2 or not all(e.get("d") for e in eps):
            continue
        hashes = [pics.hash_of(e["v"]) for e in eps]
        if None in hashes or distance(*hashes) <= SAME_HASH_BITS:
            continue   # (both episodes show the same card: it says nothing)
        keyed.append((s, eps, hashes))
    # Group by rounded length of episode 1 so not every pair is compared.
    buckets: dict[int, list] = {}
    for item in keyed:
        buckets.setdefault(item[1][0]["d"] // 60, []).append(item)
    pairs, seen = [], set()
    for minute, items in buckets.items():
        near = items + buckets.get(minute + 1, [])
        for i, (a, ea, ha) in enumerate(items):
            for b, eb, hb in near[i + 1:]:
                if a is b or a.get("kind") != b.get("kind") or (b["id"], a["id"]) in seen:
                    continue
                if {e["v"] for e in ea} & {e["v"] for e in eb}:
                    continue   # the very same videos: already handled as alternates
                if all(abs(x["d"] - y["d"]) <= SAME_LENGTH * max(x["d"], y["d"]) for x, y in zip(ea, eb)) \
                        and all(distance(x, y) <= SAME_HASH_BITS for x, y in zip(ha, hb)) \
                        and same_recording(a, b) and not two_works(a, b) and not _parts_of_one(a["title"], b["title"]):
                    seen.add((a["id"], b["id"]))
                    pairs.append((a, b))
    return pairs


def merge_same_uploads(series_list: list[dict], pairs: list[tuple[dict, dict]], report: list[str]) -> list[dict]:
    """Keeps the more complete / more watched series of each pair; the other's episodes become
    its alternate uploads (played when the main one can't be)."""
    gone: set[str] = set()
    for a, b in pairs:
        if a["id"] in gone or b["id"] in gone:
            continue

        def rank(s):
            return (bool(s.get("poster")), sum(len(x["episodes"]) for x in s["seasons"]), s.get("views", 0))
        keep, drop = (a, b) if rank(a) >= rank(b) else (b, a)
        others = {(se["n"], e["n"]): e["v"] for se in drop["seasons"] for e in se["episodes"]}
        for se in keep["seasons"]:
            for e in se["episodes"]:
                alt = others.get((se["n"], e["n"]))
                if alt and alt != e["v"] and alt not in e.get("a", []):
                    e["a"] = (e.get("a") or []) + [alt]
        gone.add(drop["id"])
        report.append(f"- same series uploaded twice (matching video frames): kept “{keep['title']}”, "
                      f"“{drop['title']}” became its alternate uploads")
    return [s for s in series_list if s["id"] not in gone]
