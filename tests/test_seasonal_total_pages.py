"""`total_pages`/`has_next` pada /api/seasonal mengikuti jumlah judul asli (offline, tanpa jaringan)."""
import asyncio, json, os, sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "backend"))
import main as m


def _run(monkeypatch, page, total, cached=None, anilist_media=True):
    media = [{"id": 1, "title": {"english": "T"}, "status": "RELEASING"}] if anilist_media else []

    async def get_cache(key, *a, **k):
        return dict(cached) if cached and key.startswith("seasonal_") else None

    async def noop(*a, **k):
        return None

    async def match(pairs):
        return [(t, "slug") for t, _ in pairs]

    async def season_total(*a):
        return total

    async def hi_total(*a):
        return None

    monkeypatch.setattr(m, "get_browse_cache", get_cache)
    monkeypatch.setattr(m, "set_browse_cache", noop)
    monkeypatch.setattr(m, "_match_slug_batch", match)
    monkeypatch.setattr(m, "_season_total", season_total)
    monkeypatch.setattr(m, "_hi_total", hi_total)
    monkeypatch.setattr(m.al, "season_page", lambda *a, **k: {
        "pageInfo": {"hasNextPage": True, "lastPage": 20}, "media": media})
    monkeypatch.setattr(m.hi, "browse", lambda f, p: {"items": [{"id": "hi"}], "total_pages": 7})
    res = asyncio.run(m.seasonal(which="now", season="", year=0, page=page, safe_mode=1))
    data = (res if isinstance(res, dict) else json.loads(res.body))["data"]
    return data["total_pages"], data["has_next"]


def test_pages_come_from_real_total(monkeypatch):
    assert _run(monkeypatch, 1, 95) == (4, True)
    assert _run(monkeypatch, 4, 95) == (4, False)
    assert _run(monkeypatch, 4, 100) == (4, False)


def test_unknown_total_keeps_page_info(monkeypatch):
    assert _run(monkeypatch, 1, None) == (20, True)


def test_old_cached_page_is_corrected(monkeypatch):
    cached = {"items": [{"anilist_id": 1}], "total": 95, "total_pages": 20, "has_next": True}
    assert _run(monkeypatch, 4, 95, cached=cached) == (4, False)


def test_hianime_fallback_untouched(monkeypatch):
    assert _run(monkeypatch, 1, 95, anilist_media=False) == (20, True)
    cached = {"items": [{"id": "hi"}], "total": 95, "total_pages": 7, "has_next": True}
    assert _run(monkeypatch, 1, 95, cached=cached) == (7, True)


def test_season_page_filters_adult_like_season_total():
    # kalau tidak sama, ceil(total/25) memotong ekor daftar
    assert "isAdult: false" in m.al.QUERY
