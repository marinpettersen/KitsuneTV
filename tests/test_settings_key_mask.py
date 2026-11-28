"""API key AI tidak boleh keluar utuh dari GET /api/settings, dan nilai tersamar
yang dikirim balik oleh form web tidak boleh menimpa key asli."""
import os
import sys
import pytest
from httpx import AsyncClient, ASGITransport

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "backend"))
import main

KEY = "AIzaSyDUMMYKEY1234567890abcd"


@pytest.fixture
def store(monkeypatch):
    db = {}

    async def get_setting(k, default=None):
        return db.get(k, default)

    async def set_setting(k, v):
        db[k] = v

    async def get_settings_bulk():
        return dict(db)

    monkeypatch.setattr(main, "get_setting", get_setting)
    monkeypatch.setattr(main, "set_setting", set_setting)
    monkeypatch.setattr(main, "get_settings_bulk", get_settings_bulk)
    return db


@pytest.mark.asyncio
async def test_key_is_masked_and_masked_echo_is_ignored(store):
    async with AsyncClient(transport=ASGITransport(app=main.app), base_url="http://test") as c:
        r = await c.post("/api/settings", json={"translate_apikey": KEY})
        shown = r.json()["data"]["translate_apikey"]
        assert KEY not in r.text
        assert shown.startswith(KEY[:8]) and shown.endswith(KEY[-4:])
        assert store["translate_apikey"] == KEY

        # form web menyimpan ulang tanpa mengubah field key
        await c.post("/api/settings", json={"translate_apikey": shown, "translate_model": "m2"})
        assert store["translate_apikey"] == KEY
        assert store["translate_model"] == "m2"

        r = await c.get("/api/settings")
        assert KEY not in r.text

        await c.post("/api/settings", json={"translate_apikey": "gsk_newkey_0987654321zz"})
        assert store["translate_apikey"] == "gsk_newkey_0987654321zz"

        await c.post("/api/settings", json={"translate_apikey": ""})
        assert store["translate_apikey"] == ""
        assert (await c.get("/api/settings")).json()["data"]["translate_apikey"] == ""


def test_mask_short_key():
    assert main._mask_key("") == ""
    assert main._mask_key("abc") == "****"
