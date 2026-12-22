from mosalsalat.quality import check, report


def _s(id, title, **kw):
    base = {"id": id, "title": title, "kind": "series", "year": 2005, "views": 10,
            "seasons": [{"n": 1, "playlistId": "PL" + id, "episodes": [{"n": i} for i in range(1, 31)]}]}
    base.update(kw)
    return base


def test_check_finds_each_kind_of_problem():
    catalog = {"series": [
        _s("s1", "باب الحارة"),
        _s("s2", "باب الحارة", year=2006),                  # same title, a year apart
        _s("s3", "باب الحارة", year=2020),                  # (s1/s2 already make the group)
        _s("s4", "مرايا", year=2031),
        _s("s5", "الحلقة 5 مسلسل ما"),
        _s("s6", "قصير", seasons=[{"n": 1, "playlistId": "PLs1", "episodes": [{"n": 1}]}]),
        _s("s7", "بلا سنة", year=None),
        _s("s8", "برنامج", kind="show", seasons=[{"n": 1, "episodes": [{"n": 1}]}]),
    ]}
    p = check(catalog, this_year=2026)
    ids = {k: [s["id"] for s, _ in v] for k, v in p.items()}
    assert set(ids["Same title twice"]) == {"s1", "s2", "s3"}
    assert ids["Year looks wrong"] == ["s4"]
    assert ids["Title looks like a video title"] == ["s5"]
    assert ids["Series with fewer than 3 episodes"] == ["s6"]   # programmes may be short
    assert ids["No year"] == ["s7"]
    assert set(ids["Playlist in two series"]) == {"s1", "s6"}
    text = report(p, len(catalog["series"]))
    assert "### Same title twice (3)" in text and "`s4`" in text


def test_clean_catalog_reports_nothing():
    text = report(check({"series": [_s("s1", "مرايا", poster="p", overview="o")]}, this_year=2026), 1)
    assert "Nothing found this week" in text
