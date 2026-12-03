"""Filter safe_mode `/api/browse` harus berlaku juga saat cache hit (offline, tanpa jaringan)."""
import asyncio
import copy
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "backend"))
import main as m  # noqa: E402

ALL_IDS = ["naruto-1", "ecchi-academy-2", "plain-slug-3", "magical-sex-shift-4"]


def test_browse_cache_hit_applies_safe_mode(monkeypatch):
    store = {}
    scrapes = []

    async def get_cache(key, ttl=None):
        return copy.deepcopy(store.get(key))

    async def set_cache(key, payload):
        store[key] = copy.deepcopy(payload)

    def browse(params, page):
        scrapes.append(page)
        titles = ["Naruto", "Academy", "Erotica Diary", "Shift"]
        return {"items": [{"id": i, "title": t} for i, t in zip(ALL_IDS, titles)], "page": 1, "total_pages": 1}

    async def total(params, res):
        return None

    monkeypatch.setattr(m, "get_browse_cache", get_cache)
    monkeypatch.setattr(m, "set_browse_cache", set_cache)
    monkeypatch.setattr(m.hi, "browse", browse)
    monkeypatch.setattr(m, "_hi_total", total)

    def ids(safe_mode):
        data = asyncio.run(m.browse_ep(genre="action", page=1, safe_mode=safe_mode))["data"]
        return data["cached"], [it["id"] for it in data["items"]]

    assert ids(1) == (False, ["naruto-1"])
    assert ids(1) == (True, ["naruto-1"])
    # cache tetap tanpa filter, jadi safe_mode=0 masih melihat semuanya
    assert ids(0) == (True, ALL_IDS)
    assert len(scrapes) == 1
