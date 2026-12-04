"""Sinkron antar perangkat: data lokal -> server -> perangkat lain, termasuk hapus (tombstone)."""
import asyncio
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


class _FakeServer:
    """Server sinkron palsu di memori: upsert last-write-wins + kursor synced_at."""

    def __init__(self):
        self.rows = {}
        self.seq = 0

    def client(self):
        srv = self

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
                owner = headers["x-sync-code"]
                for r in json:
                    k = (owner, r["kind"], r["item_key"])
                    old = srv.rows.get(k)
                    if old and old["updated_at"] >= r["updated_at"]:
                        continue
                    srv.seq += 1
                    srv.rows[k] = {**r, "synced_at": f"2026-01-01T00:00:{srv.seq:02d}+00:00"}
                return _Resp(201)

            async def get(self, url, params=None, headers=None):
                owner = headers["x-sync-code"]
                cur = (params.get("synced_at") or "gt.")[3:]
                out = sorted((v for (o, _, _), v in srv.rows.items() if o == owner and v["synced_at"] > cur),
                             key=lambda v: v["synced_at"])
                return _Resp(200, [{**v, "updated_at": v["updated_at"].replace("Z", "+00:00")} for v in out])

        return _Client


@pytest.mark.asyncio
async def test_ai_settings_sync_is_opt_in_and_encrypted(tmp_path, monkeypatch):
    srv = _FakeServer()
    monkeypatch.setattr(sync.httpx, "AsyncClient", srv.client())
    KEY = "sk-or-v1-REALKEY0123456789"
    try:
        async with AsyncClient(transport=ASGITransport(app=main.app), base_url="http://test") as c:
            # Perangkat A (laptop) punya key, sinkron AI dinyalakan.
            await _use_db(monkeypatch, str(tmp_path / "laptop.db"))
            await c.post("/api/settings", json={"translate_apikey": KEY, "translate_model": "google/gemma-4-31b-it:free"})
            code = (await c.post("/api/sync", json={"action": "new"})).json()["data"]["code"]
            st = (await c.post("/api/sync", json={"action": "ai", "enabled": True})).json()["data"]
            assert st["ai"] is True and st["last_error"] == ""
            stored = [v for (_, k, _), v in srv.rows.items() if k == "settings"]
            assert len(stored) == 1 and KEY not in str(stored) and "gemma" not in str(stored)

            # Perangkat B (TV) tanpa sinkron AI: key tidak ikut.
            await _use_db(monkeypatch, str(tmp_path / "tv.db"))
            await c.post("/api/sync", json={"action": "join", "code": code})
            assert await db_mod.get_setting("translate_apikey", "") == ""

            # Dinyalakan di TV: key dari laptop masuk.
            await c.post("/api/sync", json={"action": "ai", "enabled": True})
            assert await db_mod.get_setting("translate_apikey", "") == KEY
            assert await db_mod.get_setting("translate_model", "") == "google/gemma-4-31b-it:free"

            # Model diganti di TV -> kembali ke laptop.
            await asyncio.sleep(1.1)  # cap waktu beresolusi detik
            await c.post("/api/settings", json={"translate_model": "nvidia/nemotron-3.5-lightning:free"})
            await sync.sync_now()
            await _use_db(monkeypatch, str(tmp_path / "laptop.db"))
            await sync.sync_now()
            assert await db_mod.get_setting("translate_model", "") == "nvidia/nemotron-3.5-lightning:free"
            assert await db_mod.get_setting("translate_apikey", "") == KEY
    finally:
        await db_mod.close_db_pool()


@pytest.mark.asyncio
async def test_remove_single_history_item_syncs_as_tombstone(tmp_path, monkeypatch):
    try:
        await _use_db(monkeypatch, str(tmp_path / "a.db"))
        await db_mod.add_history("frieren", "Frieren", 5)
        await db_mod.add_history("dandadan", "Dandadan", 2)
        await db_mod.save_progress("dandadan", 2, 300, 1400)
        transport = ASGITransport(app=main.app)
        async with AsyncClient(transport=transport, base_url="http://test") as c:
            r = await c.delete("/api/history/dandadan")
            assert r.json()["success"] is True
        assert [h["slug"] for h in await db_mod.get_history()] == ["frieren"]
        # Progres episode tetap ada supaya bisa lanjut nonton dari detail.
        assert (await db_mod.get_progress("dandadan", 2))["progress"] == 300
        items = await db_mod.sync_collect("")
        assert ("history", "dandadan", True) in {(k, key, dl) for (k, key, _, dl, _) in items}

        await _use_db(monkeypatch, str(tmp_path / "b.db"))
        await db_mod.add_history("dandadan", "Dandadan", 2)
        async with db_mod._write_db() as db:
            await db.execute("UPDATE watch_history SET played_at='2000-01-01 00:00:00'")
            await db.commit()
        await db_mod.sync_apply(_as_server_rows(items))
        assert [h["slug"] for h in await db_mod.get_history()] == ["frieren"]
    finally:
        await db_mod.close_db_pool()
