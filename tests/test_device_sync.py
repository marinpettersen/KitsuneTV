"""Sinkron antar perangkat: data lokal -> server -> perangkat lain, termasuk hapus (tombstone)."""
import os
import sys
import pytest
from httpx import AsyncClient, ASGITransport

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "backend"))
import database as db_mod
import main
from api import sync


async def _use_db(monkeypatch, path):
    await db_mod.close_db_pool()
    monkeypatch.setattr(db_mod, "DB_PATH", path)
    db_mod._settings_cache.clear()
    db_mod._settings_cache_loaded = False
    await db_mod.init_db()


def _as_server_rows(items):
    """Bentuk baris seperti yang dikembalikan PostgREST."""
    return [{"kind": k, "item_key": key, "data": d, "deleted": dl,
             "updated_at": ts.replace(" ", "T") + "+00:00"} for (k, key, d, dl, ts) in items]


@pytest.mark.asyncio
async def test_round_trip_between_two_devices(tmp_path, monkeypatch):
    try:
        await _use_db(monkeypatch, str(tmp_path / "tv.db"))
        await db_mod.add_history("frieren", "Frieren", 5, poster="p.jpg")
        await db_mod.save_progress("frieren", 5, 610, 1420)
        await db_mod.add_bookmark("frieren", "Frieren", poster="p.jpg")
        await db_mod.add_bookmark("dandadan", "Dandadan")
        await db_mod.remove_bookmark("dandadan")
        tv_items = await db_mod.sync_collect("")
        kinds = {(k, key, dl) for (k, key, _, dl, _) in tv_items}
        assert ("history", "frieren", False) in kinds
        assert ("progress", "frieren|5", False) in kinds
        assert ("bookmark", "frieren", False) in kinds
        assert ("bookmark", "dandadan", True) in kinds

        await _use_db(monkeypatch, str(tmp_path / "phone.db"))
        await db_mod.add_bookmark("dandadan", "Dandadan")  # akan ditimpa jika hapus di TV lebih baru
        # Paksa favorit HP lebih lama dari hapus di TV.
        async with db_mod._write_db() as db:
            await db.execute("UPDATE bookmarks SET created_at='2000-01-01 00:00:00'")
            await db.commit()
        changed = await db_mod.sync_apply(_as_server_rows(tv_items))
        assert changed >= 4
        hist = await db_mod.get_history()
        assert hist[0]["slug"] == "frieren" and hist[0]["episode"] == 5
        assert (await db_mod.get_progress("frieren", 5))["progress"] == 610
        assert [b["slug"] for b in await db_mod.get_bookmarks()] == ["frieren"]

        # Data lokal yang lebih baru tidak ditimpa oleh data server yang lebih lama.
        old = _as_server_rows([("progress", "frieren|5", {"progress": 1, "duration": 1}, False, "2001-01-01 00:00:00")])
        assert await db_mod.sync_apply(old) == 0
        assert (await db_mod.get_progress("frieren", 5))["progress"] == 610
    finally:
        await db_mod.close_db_pool()


@pytest.mark.asyncio
async def test_sync_endpoint_validates_code_and_sends_header(tmp_path, monkeypatch):
    calls = []

    class _Resp:
        def __init__(self, status, data=None):
            self.status_code, self._d, self.text = status, data, ""

        def json(self):
            return self._d

    class _Client:
        def __init__(self, *a, **kw):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, *a):
            return False

        async def post(self, url, params=None, json=None, headers=None):
            calls.append(("post", headers.get("x-sync-code"), json))
            return _Resp(201)

        async def get(self, url, params=None, headers=None):
            calls.append(("get", headers.get("x-sync-code"), params))
            return _Resp(200, [])

    try:
        await _use_db(monkeypatch, str(tmp_path / "laptop.db"))
        monkeypatch.setattr(sync.httpx, "AsyncClient", _Client)
        await db_mod.add_bookmark("frieren", "Frieren")
        async with AsyncClient(transport=ASGITransport(app=main.app), base_url="http://test") as c:
            bad = await c.post("/api/sync", json={"action": "join", "code": "pendek"})
            assert bad.json()["success"] is False
            r = (await c.post("/api/sync", json={"action": "new"})).json()["data"]
            assert r["enabled"] and len(r["code"]) >= 32 and r["last_error"] == ""
            assert calls[0][0] == "post" and calls[0][1] == r["code"]
            assert calls[0][2][0]["kind"] == "bookmark" and calls[0][2][0]["updated_at"].endswith("Z")
            off = (await c.post("/api/sync", json={"action": "off"})).json()["data"]
            assert off["enabled"] is False
    finally:
        await db_mod.close_db_pool()
