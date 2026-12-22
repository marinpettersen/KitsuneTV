"""Daftar model AI mengikuti key pengguna (POST /api/translate/models -> fetch_live_models)."""
import os
import sys
import pytest
from httpx import AsyncClient, ASGITransport

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "backend"))
import main
from api import translate


class _Resp:
    def __init__(self, status, data):
        self.status_code = status
        self._data = data

    def json(self):
        return {"data": self._data}


def _fake_client(status, data, seen):
    class _Client:
        def __init__(self, *a, **kw):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, *a):
            return False

        async def get(self, url, headers=None):
            seen.append((url, headers))
            return _Resp(status, data)

    return _Client


@pytest.fixture(autouse=True)
def clear_cache():
    translate._LIVE_MODELS_CACHE.clear()
    yield
    translate._LIVE_MODELS_CACHE.clear()


@pytest.mark.asyncio
async def test_openrouter_keeps_only_free_chat_models(monkeypatch):
    seen = []
    data = [
        {"id": "openrouter/free", "pricing": {"prompt": "0", "completion": "0"}},
        {"id": "vendor/paid-model", "pricing": {"prompt": "0.000001", "completion": "0.000002"}},
        {"id": "vendor/embed-model:free", "pricing": {"prompt": "0", "completion": "0"}},
    ]
    monkeypatch.setattr(translate._httpx, "AsyncClient", _fake_client(200, data, seen))
    res = await translate.fetch_live_models("sk-or-v1-abcdef1234567890")
    assert res["source"] == "live" and res["provider"] == "openrouter"
    assert [m["id"] for m in res["models"]] == ["openrouter/free"]
    assert seen[0][0].endswith("/models")
    assert seen[0][1]["Authorization"].startswith("Bearer sk-or-")


@pytest.mark.asyncio
async def test_google_keeps_flash_and_gemma(monkeypatch):
    data = [{"id": "models/gemini-3.1-flash-lite"}, {"id": "models/gemini-3-pro"},
            {"id": "models/gemma-3-27b-it"}, {"id": "models/text-embedding-004"}]
    monkeypatch.setattr(translate._httpx, "AsyncClient", _fake_client(200, data, []))
    res = await translate.fetch_live_models("AIzaSyDUMMYKEY1234567890abcd")
    ids = [m["id"] for m in res["models"]]
    assert "gemini-3.1-flash-lite" in ids and "gemma-3-27b-it" in ids
    assert "gemini-3-pro" not in ids and not any("embed" in i for i in ids)


@pytest.mark.asyncio
async def test_error_falls_back_to_catalog(monkeypatch):
    monkeypatch.setattr(translate._httpx, "AsyncClient", _fake_client(401, [], []))
    res = await translate.fetch_live_models("gsk_badkey1234567890")
    assert res["source"] == "catalog" and res["models"]


@pytest.mark.asyncio
async def test_endpoint_uses_stored_key_for_masked_or_empty_input(monkeypatch):
    stored = "gsk_REALKEY1234567890abcd"
    got = []

    async def get_setting(k, default=None):
        return {"translate_apikey": stored}.get(k, default)

    async def fake_fetch(key, apiurl=""):
        got.append(key)
        return {"provider": "groq", "source": "live", "models": []}

    monkeypatch.setattr(main, "get_setting", get_setting)
    monkeypatch.setattr(translate, "fetch_live_models", fake_fetch)
    async with AsyncClient(transport=ASGITransport(app=main.app), base_url="http://test") as c:
        await c.post("/api/translate/models", json={})
        await c.post("/api/translate/models", json={"apikey": main._mask_key(stored)})
        await c.post("/api/translate/models", json={"apikey": "gsk_NEWTYPED0987654321"})
    assert got == [stored, stored, "gsk_NEWTYPED0987654321"]
