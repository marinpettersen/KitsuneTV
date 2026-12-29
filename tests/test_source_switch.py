"""Pindah sumber video: sumber pilihan yang gagal tidak boleh diam-diam diganti HiAnime,
pilihan sumber baru menang atas failover per-judul, dan lookup ani.pm mencoba judul alternatif.
Semua jaringan di-mock (tes ini harus jalan tanpa internet)."""
import os
import sys

import pytest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "backend"))

from api import anichan, aniskip, anipm  # noqa: E402
from api import hianime as hi  # noqa: E402
from api import otakudesu as otaku  # noqa: E402
from database import init_db, set_setting  # noqa: E402
import main  # noqa: E402

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")


def _stream(server):
    return {"master": "https://cdn.example/master.m3u8",
            "variants": [{"q": "720p", "url": "https://cdn.example/720.m3u8"}],
            "subtitles": [{"label": "English", "lang": "en", "url": "https://cdn.example/en.vtt", "default": True}],
            "sub": "https://cdn.example/en.vtt", "sub_lang": "English",
            "referer": "", "server": server, "mode": "sub"}


@pytest.fixture
def offline(monkeypatch):
    async def no_mal(**_):
        return ""
    monkeypatch.setattr(main, "_resolve_mal_id", no_mal)

    async def playable(got):  # pemeriksaan video diuji di test_video_rejected_by_upstream.py
        return got
    monkeypatch.setattr(main, "_ensure_playable", playable)
    monkeypatch.setattr(aniskip, "get_cached_skip_times", lambda **_: None)
    monkeypatch.setattr(aniskip, "store_skip_times", lambda **_: None)
    monkeypatch.setattr(hi, "hianime_episodes", lambda s: [{"ep": 1, "ep_id": "1"}])
    monkeypatch.setattr(hi, "hianime_m3u8", lambda maps, ep, m, s: _stream("HD-1"))


@pytest.mark.asyncio
async def test_preferred_source_fallback_is_reported(offline, monkeypatch):
    """Aplikasi Android tidak mengirim `source`: bila Otakudesu (pilihan) gagal dan backend
    memakai HiAnime, respons wajib menandainya agar aplikasi bisa memberi tahu pengguna."""
    await init_db()
    slug = "switch-test-fallback-1"
    main._ANIME_FAILOVER_CACHE.pop(slug, None)
    await set_setting("preferred_source", "otakudesu")

    def otaku_fail(s, e):
        raise RuntimeError("tidak ditemukan di Otakudesu")
    monkeypatch.setattr(otaku, "resolve_stream", otaku_fail)
    try:
        res = await main.resolve(slug=slug, ep=1, mode="sub", q="best", source="", force=True)
    finally:
        await set_setting("preferred_source", "hianime")
    assert res["success"] is True
    assert res["data"]["source"] == "hianime"
    assert res["data"]["is_failover"] is True
    assert res["data"]["failover_from"] == "otakudesu"


@pytest.mark.asyncio
async def test_explicit_source_success_has_no_failover_flag(offline, monkeypatch):
    await init_db()
    monkeypatch.setattr(otaku, "resolve_stream", lambda s, e: _stream("Otakudesu (Sub Indo)"))
    res = await main.resolve(slug="switch-test-ok-1", ep=1, mode="sub", q="best", source="otakudesu", force=True)
    assert res["success"] is True
    assert res["data"]["source"] == "otakudesu"
    assert not res["data"].get("is_failover")


@pytest.mark.asyncio
async def test_new_preferred_source_beats_per_title_failover(offline, monkeypatch):
    """Judul yang pernah failover ke AniChan tetap memakai AniChan sampai pengguna memilih sumber lain."""
    await init_db()
    await set_setting("preferred_source", "hianime")
    slug = "switch-test-failover-1"
    main._set_failover(slug, "anichan")
    monkeypatch.setattr(otaku, "resolve_stream", lambda s, e: _stream("Otakudesu (Sub Indo)"))
    try:
        await main.set_set({"preferred_source": "otakudesu"})
        assert slug not in main._ANIME_FAILOVER_CACHE
        res = await main.resolve(slug=slug, ep=1, mode="sub", q="best", source="", force=True)
    finally:
        await set_setting("preferred_source", "hianime")
    assert res["data"]["source"] == "otakudesu"


@pytest.mark.asyncio
async def test_anipm_embed_tries_alt_title(monkeypatch):
    await init_db()
    seen = []

    def fake_find(q):
        seen.append(q)
        return 21 if q == "Kitsune Test Alt Judul 9137" else 0
    monkeypatch.setattr(anipm, "find_anilist_id", fake_find)

    async def no_cache(*a, **k):
        return None
    monkeypatch.setattr(main, "get_browse_cache", no_cache)
    monkeypatch.setattr(main, "set_browse_cache", no_cache)
    res = await main.anipm_embed(slug="x-1", title="Wan Pisu Test Judul Lokal", ep=3, mode="sub",
                                 sub="id", t=0, alt="Kitsune Test Alt Judul 9137")
    assert res["success"] is True
    assert seen == ["Wan Pisu Test Judul Lokal", "Kitsune Test Alt Judul 9137"]
    assert res["data"]["url"].startswith(anipm.ANIPM_BASE + "/embed/ani/21/3/sub?")
    assert res["data"]["origin"] == anipm.ANIPM_BASE


def test_anipm_uses_new_canonical_domain():
    # ani.pm kini hanya mengarahkan ke anipm.pk
    if not os.getenv("ANIPM_BASE"):
        assert anipm.ANIPM_BASE == "https://anipm.pk"


def test_backend_parity_with_android_copy():
    for rel in ("main.py", os.path.join("api", "anipm.py")):
        a = open(os.path.join(ROOT, "backend", rel), encoding="utf-8").read()
        b = open(os.path.join(ROOT, "android", "app", "src", "main", "python", "backend", rel), encoding="utf-8").read()
        assert a == b, rel


def test_web_switch_pauses_old_stream_and_uses_artplayer_time():
    js = open(os.path.join(ROOT, "frontend", "js", "app.js"), encoding="utf-8").read()
    body = js[js.index("function switchSource(targetSource){"):]
    body = body[:body.index("\nfunction ")]
    assert "window.art.video" in body
    assert "window.art.pause()" in body


def test_anipm_prefers_main_series_over_mini_anime_synonym():
    """Frieren: AniList menaruh mini anime (189513) sebelum S1 (154587) dan sinonimnya ikut cocok."""
    media = [
        {"id": 189513, "isAdult": False, "genres": ["Comedy"], "format": "ONA", "popularity": 4000,
         "title": {"romaji": "Sousou no Frieren: ●● no Mahou Part 2", "english": None},
         "synonyms": ["Frieren"]},
        {"id": 154587, "isAdult": False, "genres": ["Adventure"], "format": "TV", "popularity": 600000,
         "title": {"romaji": "Sousou no Frieren", "english": "Frieren: Beyond Journey's End"},
         "synonyms": ["Frieren"]},
    ]
    assert anipm.pick_anilist_id("Frieren: Beyond Journey's End", media) == 154587
    assert anipm.pick_anilist_id("Frieren", media) == 154587


def test_anipm_never_picks_adult_entries():
    media = [{"id": 1, "isAdult": True, "genres": [], "format": "TV", "popularity": 9,
              "title": {"romaji": "Frieren", "english": "Frieren"}, "synonyms": []}]
    assert anipm.pick_anilist_id("Frieren", media) == 0


def test_web_failed_source_tries_hianime_before_anipm():
    js = open(os.path.join(ROOT, "frontend", "js", "app.js"), encoding="utf-8").read()
    i_fb = js.index("if(_fallbackToHianime(ep, resumeTime, src)) return;")
    i_anipm = js.index('"semua sumber gagal, mencoba cadangan ani.pm..."')
    assert i_fb < i_anipm
    assert 'cur.activeSub = (cur.source === "otakudesu") ? null' in js
