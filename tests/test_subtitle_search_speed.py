"""Subtitle Indonesia harus cepat muncul: pencarian tidak boleh mengulang halaman atau menahan terjemahan."""
import asyncio
import json
import os
import sys
import threading
import time

import pytest

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "backend"))

import main
from api import animetosho

TITLE = "Nia Liston: The Merciless Maiden"
SLUG = "nia-liston-the-merciless-maiden"
IND = '<a href="/download/9/subs/file/{}">Indonesian [ind, ASS]</a>'


@pytest.fixture(autouse=True)
def _empty_search_cache():
    animetosho._AT_SEARCH_CACHE.clear()
    yield
    animetosho._AT_SEARCH_CACHE.clear()


def _site(monkeypatch, view_html="", feed=None, delay=0.0):
    """AnimeTosho tiruan: tiap kueri menjawab tujuh rilis yang sama."""
    calls, running, peak, lock = [], [0], [0], threading.Lock()
    if feed is None:
        feed = json.dumps([
            {"id": i, "title": f"[Grup{i}] Nia Liston The Merciless Maiden - S01E01 [1080p]"} for i in range(1, 8)
        ]).encode()

    def get(url, **_kw):
        with lock:
            calls.append(url)
            running[0] += 1
            peak[0] = max(peak[0], running[0])
        time.sleep(delay)
        with lock:
            running[0] -= 1
        if "/json" in url:
            return feed
        return view_html.format(url.rsplit("/", 1)[1]).encode() if view_html else b"<html></html>"

    monkeypatch.setattr(animetosho, "_http_get_raw", get)
    return calls, peak


def test_each_page_is_requested_once_and_in_parallel(monkeypatch):
    calls, peak = _site(monkeypatch, delay=0.02)
    assert animetosho.search_animetosho_indonesian(TITLE, SLUG, ep=1) == []
    assert len(calls) == len({c.lower() for c in calls})
    assert sum("/view/" in c for c in calls) == 7
    assert 1 < peak[0] <= animetosho._AT_WORKERS


def test_results_keep_release_order(monkeypatch):
    _site(monkeypatch, view_html=IND, delay=0.01)
    found = animetosho.search_animetosho_indonesian(TITLE, SLUG, ep=1)
    assert [f["file_id"] for f in found] == [str(i) for i in range(1, 8)]


def test_empty_result_is_cached_only_when_every_request_worked(monkeypatch):
    calls, _ = _site(monkeypatch)
    animetosho.search_animetosho_indonesian(TITLE, SLUG, ep=1)
    first = len(calls)
    animetosho.search_animetosho_indonesian(TITLE, SLUG, ep=1)
    assert len(calls) == first

    animetosho._AT_SEARCH_CACHE.clear()
    calls, _ = _site(monkeypatch, feed=b"")
    animetosho.search_animetosho_indonesian(TITLE, SLUG, ep=1)
    first = len(calls)
    animetosho.search_animetosho_indonesian(TITLE, SLUG, ep=1)
    assert len(calls) == 2 * first


EN = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHello\n\n00:00:10.000 --> 00:00:12.000\nSign\n"
ID = "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHalo, ini fansub\n"


def _job(monkeypatch, at=None, osb=None, at_delay=0.0):
    async def fetch(url, ref):
        return EN

    async def translate(cues, src, tgt, requested_mode="gtx+"):
        await asyncio.sleep(0.05)
        return {"cues": [{**c, "text": "Terjemahan ini " + c["text"]} for c in cues], "level": "tier2"}

    def at_search(**_kw):
        time.sleep(at_delay)
        return at or []

    monkeypatch.setattr(main, "_fetch_sub_text", fetch)
    monkeypatch.setattr(main, "_translate_with_fallback", translate)
    monkeypatch.setattr("api.animetosho.search_animetosho_indonesian", at_search)
    monkeypatch.setattr("api.animetosho.download_animetosho_sub_text", lambda *a, **k: ID)
    monkeypatch.setattr("api.opensubtitles.search_opensubtitles", lambda **_kw: osb or [])
    monkeypatch.setattr("api.opensubtitles.download_opensubtitle_text", lambda **_kw: ID.replace("fansub", "opensub"))
    return asyncio.run(main._opensubtitles_merge_sub_job(
        url="http://example.com/a.vtt", referer="", src="en", lang="id", title="Naruto", slug="naruto", ep=8,
        os_file_id="", is_dual=False, cache_key="", fallback_key_gtxplus="", season=1,
    ))


AT_HIT = [{"source": "AnimeTosho", "filename": "[Judas] Naruto - 08", "file_id": "1", "url": "u"}]
OS_HIT = [{"source": "OpenSubtitles", "filename": "Naruto - 08.srt", "file_id": "2", "url": "u", "lang": "id"}]


def test_animetosho_wins_and_gaps_use_the_builtin_translation(monkeypatch):
    text, tier = _job(monkeypatch, at=AT_HIT, osb=OS_HIT, at_delay=0.1)
    assert tier["level"] == "os_merge" and tier["source"] == "AnimeTosho"
    assert "fansub" in text and "opensub" not in text
    assert "Terjemahan ini Sign" in text


def test_opensubtitles_used_when_animetosho_is_empty(monkeypatch):
    text, tier = _job(monkeypatch, osb=OS_HIT)
    assert tier["level"] == "os_merge" and "opensub" in text


def test_slow_search_does_not_hold_back_the_translation(monkeypatch):
    monkeypatch.setattr(main, "_EXT_SUB_SEARCH_TIMEOUT", 0.2)
    marks = []
    monkeypatch.setattr("api.translate.log_translate", lambda m: marks.append((time.monotonic(), m)))
    start = time.monotonic()
    text, tier = _job(monkeypatch, at=AT_HIT, at_delay=1.5)
    waited = next(t for t, m in marks if "AnimeTosho belum selesai" in m) - start
    assert waited < 1.0
    assert tier["level"] == "os_fallback_gtx+" and "Terjemahan ini Hello" in text
