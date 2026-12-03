from mosalsalat.chapters import SKIP_INTRO, SKIP_RECAP, parse, timestamps


def test_recap_titles_credits():
    d = "مسلسل باب الحارة\n00:00 ملخص الحلقة السابقة\n01:10 شارة البداية\n03:05 بداية الحلقة\n41:20 شارة النهاية"
    assert parse(d, 2600) == {"k": [[0, 70, SKIP_RECAP], [70, 185, SKIP_INTRO]], "cr": 2480, "ch": [0, 70, 185, 2480]}


def test_episode_starts_here():
    assert parse("0:00 المقدمة\n1:30 الحلقة", 2600) == {"k": [[0, 90, SKIP_INTRO]]}
    assert parse("0:00 Intro\n2:05 Start of the episode\n1:02:10 End credits", 4000)["cr"] == 3730


def test_not_chapters():
    assert parse("شاهد الحلقة 5 الساعة 10:00 مساء غداً على القناة", 2600) is None
    assert parse("01:00 شارة البداية\n03:00 الحلقة", 2600) is None          # must start at 0:00
    assert parse("0:00 a\n5:00 b\n3:00 c", 2600) is None                   # must rise
    assert parse("0:00 a\n50:00 النهاية", 2600) is None                    # beyond the video
    assert timestamps("الحلقة 3:20 من 40") == []


def test_best_episodes_for_programmes_only():
    from mosalsalat.build import best_episodes
    eps = [{"v": f"v{i}"} for i in range(40)]
    views = {f"v{i}": i * 10 for i in range(40)}
    show = {"kind": "show", "seasons": [{"episodes": eps}]}
    assert best_episodes(show, views)[:3] == ["v39", "v38", "v37"]
    assert best_episodes({**show, "kind": "series"}, views) == []
    assert best_episodes({"kind": "show", "seasons": [{"episodes": eps[:10]}]}, views) == []
