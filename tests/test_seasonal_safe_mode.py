"""Filter safe_mode `/api/seasonal`, data baru maupun dari cache (offline, tanpa jaringan)."""
import copy
import os
import sys

from fastapi.testclient import TestClient

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "backend"))
import main as m  # noqa: E402

client = TestClient(m.app)


def _fake_cache(monkeypatch, store):
    async def get_cache(key, ttl=None):
        return copy.deepcopy(store.get(key))

    async def set_cache(key, payload):
        store[key] = copy.deepcopy(payload)

    monkeypatch.setattr(m, "get_browse_cache", get_cache)
    monkeypatch.setattr(m, "set_browse_cache", set_cache)


def _get(query):
    return client.get("/api/seasonal?" + query).json()["data"]


def _ids(items):
    return [it["id"] for it in items]


def test_season_list_fresh_and_cached(monkeypatch):
    store, scrapes = {}, []
    _fake_cache(monkeypatch, store)

    def season_page(*a, **k):
        scrapes.append(1)
        media = [{"id": n, "status": "RELEASING", "title": {"english": t}, "genres": g}
                 for n, (t, g) in enumerate([("Clean", ["Action"]), ("Sneaky", ["Comedy", "Ecchi"]),
                                             ("Ecchi Diary", [])])]
        return {"media": media, "pageInfo": {}}

    async def match(pairs):
        return [(t, t.lower().replace(" ", "-")) for t, _ in pairs]

    async def total(*a):
        return 3

    monkeypatch.setattr(m.al, "season_page", season_page)
    monkeypatch.setattr(m, "_match_slug_batch", match)
    monkeypatch.setattr(m, "_season_total", total)

    for _ in range(2):  # data baru, lalu cache hit
        data = _get("which=now&safe_mode=1")
        assert _ids(data["items"]) == ["clean"]
        assert data["total_items"] == 1
    # cache tetap tanpa filter
    assert _ids(_get("which=now&safe_mode=0")["items"]) == ["clean", "sneaky", "ecchi-diary"]
    assert len(scrapes) == 1


def test_airing_lanes_and_headers(monkeypatch):
    _fake_cache(monkeypatch, {})
    seasonal = [{"id": "clean", "title": "Clean", "genres": ["Action"]}]
    longrun = [{"id": "ecchi-forever", "title": "Forever", "genres": []}]

    async def build(page, safe_mode_int):
        return copy.deepcopy({
            "which": "airing", "seasonal": seasonal, "long_running": longrun,
            "items": [{"is_header": True, "id": "header-seasonal", "title": "A", "lane": "seasonal"},
                      {**seasonal[0], "lane": "seasonal"},
                      {"is_header": True, "id": "header-long-running", "title": "B", "lane": "long_running"},
                      {**longrun[0], "lane": "long_running"}],
            "cached": False})

    monkeypatch.setattr(m, "_build_airing_payload", build)

    for cached in (False, True):
        data = _get("which=airing&safe_mode=1")
        assert data["cached"] is cached
        # header lajur yang jadi kosong ikut hilang
        assert _ids(data["items"]) == ["header-seasonal", "clean"]
        assert _ids(data["seasonal"]) == ["clean"]
        assert data["long_running"] == []
    data = _get("which=airing&safe_mode=0")
    assert _ids(data["items"]) == ["header-seasonal", "clean", "header-long-running", "ecchi-forever"]
