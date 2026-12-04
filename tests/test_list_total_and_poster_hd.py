"""`total` pada daftar berhalaman dan `poster_hd` pada item AniList (offline, tanpa jaringan)."""
import os, sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "backend"))
from api import anilist as al, hianime as hi


def _cards(n):
    return [{"id": str(i)} for i in range(n)]


def test_browse_total_uses_last_page(monkeypatch):
    monkeypatch.setattr(hi, "browse", lambda params, page: {"items": _cards(18), "page": page, "total_pages": page - 1})
    assert hi.browse_total({}, {"items": _cards(30), "page": 1, "total_pages": 365}) == 364 * 30 + 18
    # halaman terakhir: markup hanya menautkan halaman sebelumnya, tidak perlu fetch lagi
    assert hi.browse_total({}, {"items": _cards(18), "page": 365, "total_pages": 364}) == 364 * 30 + 18
    assert hi.browse_total({}, {"items": _cards(7), "page": 1, "total_pages": 1}) == 7
    assert hi.browse_total({}, {"items": [], "page": 1, "total_pages": 1}) is None


class _Resp:
    def __init__(self, code, media):
        self.status_code, self._media, self.headers = code, media, {}

    def json(self):
        return {"data": {"Page": {"media": self._media}}}


def test_season_total_counts_pages(monkeypatch):
    sizes = [50, 45]
    class C:
        def post(self, url, json):
            return _Resp(200, _cards(sizes[json["variables"]["page"] - 1]))
    monkeypatch.setattr(al, "_get_al_client", lambda: C())
    monkeypatch.setattr(al, "_al_rate_limit_until", 0.0)
    assert al.season_total("fall", 2026, ["RELEASING"]) == 95


def test_season_total_unknown_on_error(monkeypatch):
    class C:
        def post(self, url, json):
            return _Resp(500, [])
    monkeypatch.setattr(al, "_get_al_client", lambda: C())
    monkeypatch.setattr(al, "_al_rate_limit_until", 0.0)
    assert al.season_total("fall", 2026) is None


def test_similar_items_carry_poster_hd(monkeypatch):
    def rec(i, cover):
        return {"mediaRecommendation": {"id": i, "title": {"english": f"T{i}"}, "coverImage": cover}}
    media = {"id": 1, "recommendations": {"nodes": [
        rec(2, {"extraLarge": "xl", "large": "l"}), rec(3, {"large": "l"}), rec(4, {}), rec(5, {})]}}
    class R:
        status_code = 200
        def json(self):
            return {"data": {"Media": media}}
    class C:
        def post(self, url, json):
            return R()
    monkeypatch.setattr(al, "_get_al_client", lambda: C())
    monkeypatch.setattr(al, "_al_rate_limit_until", 0.0)
    items = al.anime_similar("x")["items"]
    assert [(i["poster"], i["poster_hd"]) for i in items[:2]] == [("l", "xl"), ("l", "l")]


def test_history_rows_carry_duration(monkeypatch):
    import asyncio, main as m

    async def prog(slugs):
        return {("a", 2): (100, 1440), ("b", 1): (1, 1)}  # (1, 1) = tanda manual tanpa durasi

    async def no_cache(*a, **k):
        return None

    monkeypatch.setattr(m, "get_progress_map", prog)
    monkeypatch.setattr(m, "get_browse_cache", no_cache)

    async def no_art(rows):
        return None

    monkeypatch.setattr(m, "_refresh_history_art", no_art)
    rows = asyncio.run(m._enrich_history([{"slug": "a", "episode": 2}, {"slug": "b", "episode": 1}, {"slug": "c", "episode": 1}]))
    assert [r["duration"] for r in rows] == [1440, 0, 0]


def test_history_rows_carry_cached_art(monkeypatch):
    import asyncio, main as m

    async def prog(slugs):
        return {}

    async def cache(key, ttl=0):
        return {"banner": "b.jpg", "cover": "xl.jpg"} if key == "art_v1|a" else None

    fetched = []

    async def refresh(rows):
        fetched.extend(r["slug"] for r in rows)

    monkeypatch.setattr(m, "get_progress_map", prog)
    monkeypatch.setattr(m, "get_browse_cache", cache)
    monkeypatch.setattr(m, "_refresh_history_art", refresh)

    async def run():
        rows = await m._enrich_history([{"slug": "a", "episode": 1}, {"slug": "c", "episode": 1}])
        await asyncio.sleep(0)
        return rows

    rows = asyncio.run(run())
    assert (rows[0]["banner"], rows[0]["poster_hd"]) == ("b.jpg", "xl.jpg")
    assert "banner" not in rows[1] and fetched == ["c"]
