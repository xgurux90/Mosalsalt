import io
import random

from PIL import Image, ImageDraw

from mosalsalat.build import made_for_kids_share, with_kids_genre
from mosalsalat.images import (Pictures, clarity, distance, fingerprint, main_colour, merge_same_uploads,
                               same_uploads, small_version)


def scene(seed: int, size=(480, 360), bars=True) -> Image.Image:
    rnd = random.Random(seed)
    img = Image.new("RGB", size, (0, 0, 0))
    d = ImageDraw.Draw(img)
    top = 45 if bars else 0
    for _ in range(25):
        x, y = rnd.randrange(size[0]), rnd.randrange(top, size[1] - top)
        d.rectangle([x, y, x + rnd.randrange(20, 160), min(size[1] - top, y + rnd.randrange(20, 120))],
                    fill=(rnd.randrange(256), rnd.randrange(256), rnd.randrange(256)))
    return img


def jpeg(img: Image.Image, quality=90) -> bytes:
    buf = io.BytesIO()
    img.save(buf, "JPEG", quality=quality)
    return buf.getvalue()


def test_fingerprint_same_picture_recompressed():
    a = scene(1)
    b = Image.open(io.BytesIO(jpeg(a, 40)))
    assert distance(fingerprint(a), fingerprint(b)) <= 6
    assert distance(fingerprint(a), fingerprint(scene(2))) > 12


def test_main_colour_skips_black_bars():
    img = Image.new("RGB", (480, 360), (0, 0, 0))
    ImageDraw.Draw(img).rectangle([0, 45, 480, 315], fill=(200, 30, 40))
    c = main_colour(img)
    r, g, b = c >> 16, (c >> 8) & 255, c & 255
    assert r > 150 and g < 80 and b < 80


def test_clarity_prefers_busy_frame_to_black():
    assert clarity(scene(3)) > clarity(Image.new("RGB", (480, 360), (5, 5, 5)))


def test_small_version_of_tmdb_poster():
    assert small_version("https://image.tmdb.org/t/p/w342/abc.jpg") == "https://image.tmdb.org/t/p/w92/abc.jpg"
    assert small_version("https://x.org/a.jpg") == "https://x.org/a.jpg"


class FakeResponse:
    def __init__(self, status, content=b""):
        self.status_code, self.content = status, content


class FakeSession:
    def __init__(self, pages):
        self.pages, self.headers, self.asked = pages, {}, []

    def get(self, url, timeout=None):
        self.asked.append(url)
        return FakeResponse(200, self.pages[url]) if url in self.pages else FakeResponse(404)


def series(sid, vids, title="t", views=0, poster=None, kind="series", d=2400):
    return {"id": sid, "title": title, "kind": kind, "views": views, "poster": poster,
            "thumb": f"https://i.ytimg.com/vi/{vids[0]}/hqdefault.jpg",
            "seasons": [{"n": 1, "episodes": [{"v": v, "n": i, "d": d + i} for i, v in enumerate(vids, 1)]}]}


def test_pictures_art_backdrop_colour_and_memory():
    yt = "https://i.ytimg.com/vi/{}/{}.jpg"
    pages = {yt.format("a1", "hqdefault"): jpeg(Image.new("RGB", (480, 360), (3, 3, 3))),   # dark thumbnail
             yt.format("a1", "hq1"): jpeg(scene(5)),
             yt.format("a1", "hq2"): jpeg(Image.new("RGB", (480, 360), (240, 240, 240))),
             yt.format("a1", "maxresdefault"): jpeg(scene(6, (1280, 720), bars=False))}
    state = {}
    s = series("s1", ["a1", "a2"])
    pics = Pictures(state, session=FakeSession(pages))
    assert pics.fetch_for([s]) > 0
    n = pics.apply([s])
    assert s["art"] == yt.format("a1", "hq1")
    assert s["backdrop"] == yt.format("a1", "maxresdefault")
    assert "color" in s and n == {"colour": 1, "art": 1, "backdrop": 1}
    # Everything is remembered: a second run asks for nothing.
    again = FakeSession(pages)
    Pictures(state, session=again).fetch_for([series("s1", ["a1", "a2"])])
    assert again.asked == []
    # A quick run (no fetching) still paints from memory.
    s2 = series("s1", ["a1", "a2"])
    Pictures(state, session=FakeSession({}), limit=0).apply([s2])
    assert s2["art"] == s["art"] and s2["color"] == s["color"]


def test_same_video_uploaded_twice_is_merged():
    yt = "https://i.ytimg.com/vi/{}/hq1.jpg"
    f1, f2 = jpeg(scene(10)), jpeg(scene(11))
    pages = {yt.format("a1"): f1, yt.format("a2"): f2,
             yt.format("b1"): jpeg(Image.open(io.BytesIO(f1)), 50), yt.format("b2"): jpeg(Image.open(io.BytesIO(f2)), 50),
             yt.format("c1"): jpeg(scene(12)), yt.format("c2"): jpeg(scene(13))}
    a = series("A", ["a1", "a2", "a3"], "باب الحارة", views=100, poster="p")
    b = series("B", ["b1", "b2"], "Bab Al Hara", views=10)
    c = series("C", ["c1", "c2"], "other")
    pics = Pictures({}, session=FakeSession(pages))
    pics.fetch_for([a, b, c])
    pairs = same_uploads([a, b, c], pics)
    assert [(x["id"], y["id"]) for x, y in pairs] in ([("A", "B")], [("B", "A")])
    report = []
    out = merge_same_uploads([a, b, c], pairs, report)
    assert [s["id"] for s in out] == ["A", "C"]
    assert a["seasons"][0]["episodes"][0]["a"] == ["b1"] and "a" not in a["seasons"][0]["episodes"][2]
    assert len(report) == 1


def test_different_lengths_are_not_merged():
    yt = "https://i.ytimg.com/vi/{}/hq1.jpg"
    f1, f2 = jpeg(scene(10)), jpeg(scene(11))
    pages = {yt.format("a1"): f1, yt.format("a2"): f2, yt.format("b1"): f1, yt.format("b2"): f2}
    a, b = series("A", ["a1", "a2"]), series("B", ["b1", "b2"], d=1800)
    pics = Pictures({}, session=FakeSession(pages))
    pics.fetch_for([a, b])
    assert same_uploads([a, b], pics) == []


def test_made_for_kids_genre():
    eps = [{"v": f"v{i}"} for i in range(10)]
    kids = {f"v{i}": 1 for i in range(7)}
    share = made_for_kids_share(eps, kids)
    assert share == 0.7
    assert with_kids_genre(["comedy"], "series", share) == ["comedy", "kids"]
    assert with_kids_genre(["talk"], "show", share) == ["talk", "kidsshow"]
    assert with_kids_genre(["comedy"], "series", made_for_kids_share(eps, {"v1": 1})) == ["comedy"]
