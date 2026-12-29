"""Server video yang menolak (mis. 403) harus terlihat sebagai galat, dan sumber rusak harus diganti."""
import asyncio
import os
import sys

import pytest
from fastapi import HTTPException

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "backend"))

import api.desync as desync  # noqa: E402
import api.hianime as hianime  # noqa: E402
import main  # noqa: E402

BASE = "https://video.example.com/ep12"
HTML_403 = b"<html><h1>403 Forbidden</h1></html>"
MASTER = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1200000\nv/index.m3u8\n"
VARIANT = '#EXTM3U\n#EXT-X-MAP:URI="init_2.mp4"\n#EXTINF:5,\nseg-0.m4s\n'


class _TlsPassthrough:
    """Pengganti SSLObject dan MemoryBIO: byte dari socket langsung terbaca apa adanya."""

    def __init__(self, response):
        self.response, self.buf, self.closed = response, b"", False

    def settimeout(self, t): pass
    def sendall(self, b): pass
    def recv(self, n):
        out, self.response = self.response, b""
        return out
    def close(self): self.closed = True
    def write(self, b):
        self.buf += b if b.startswith(b"HTTP/") else b""
    def read(self, n=None):
        out, self.buf = self.buf, b""
        return out


@pytest.fixture(autouse=True)
def _clean_state(monkeypatch):
    monkeypatch.setattr(main, "_validate_external_proxy_url", lambda url: None)
    main._SEGMENT_CACHE.clear()
    main._MASTER_CACHE.clear()
    blocked = set(hianime._BLOCKED_DPI_HOSTS)
    yield
    main._SEGMENT_CACHE.clear()
    main._MASTER_CACHE.clear()
    hianime._BLOCKED_DPI_HOSTS.clear()
    hianime._BLOCKED_DPI_HOSTS.update(blocked)


def _upstream(monkeypatch, status, body):
    """Upstream menjawab sama lewat jalur langsung maupun jalur desync."""
    class _Resp:
        status_code = status
        headers = {"content-type": "text/html" if status >= 400 else "video/mp4"}
        async def __aenter__(self): return self
        async def __aexit__(self, *a): return False
        async def aiter_bytes(self, n): yield body

    class _Client:
        def stream(self, method, url, headers=None): return _Resp()

    def _connect(host, port, timeout=10.0):
        t = _TlsPassthrough(b"HTTP/1.1 %d X\r\nContent-Type: x\r\n\r\n" % status + body)
        return t, t, t, t

    monkeypatch.setattr(main, "_get_video_client", lambda url: _Client())
    monkeypatch.setattr(desync, "tls_desync_connect", _connect)


async def _fetch(url):
    resp = await main.proxy_video(url=url, referer="https://putarin.xyz/", range="")
    if hasattr(resp, "body_iterator"):
        return b"".join([c async for c in resp.body_iterator])
    return resp.body


@pytest.mark.parametrize("dpi_blocked", [False, True])
def test_rejected_segment_is_502_and_not_cached(monkeypatch, dpi_blocked):
    _upstream(monkeypatch, 403, HTML_403)
    monkeypatch.setattr(hianime, "_is_dpi_blocked_host", lambda host: dpi_blocked)
    for _ in range(2):  # permintaan kedua dulu dijawab halaman 403 dari cache
        with pytest.raises(HTTPException) as e:
            asyncio.run(_fetch(BASE + "/v/init_2.mp4"))
        assert e.value.status_code == 502
    assert not main._SEGMENT_CACHE


@pytest.mark.parametrize("dpi_blocked", [False, True])
def test_healthy_segment_passes_through(monkeypatch, dpi_blocked):
    _upstream(monkeypatch, 200, b"video-bytes")
    monkeypatch.setattr(hianime, "_is_dpi_blocked_host", lambda host: dpi_blocked)
    assert asyncio.run(_fetch(BASE + "/v/init_2.mp4")) == b"video-bytes"
    assert main._segment_cache_get(BASE + "/v/init_2.mp4")[1] == b"video-bytes"


def _stream(server):
    return {"master": BASE + "/master.m3u8", "variants": [{"q": "720p", "url": BASE + "/master.m3u8"}],
            "referer": "https://putarin.xyz/", "server": server, "sub": None, "sub_lang": None,
            "subtitles": [{"url": "https://x/en.vtt", "label": "English", "lang": "en"}],
            "intro": {"start": 1, "end": 2}, "outro": {"start": 3, "end": 4}, "mal_id": "61967"}


def _resolve(monkeypatch, source=""):
    main._master_cache_set(BASE + "/master.m3u8", MASTER)
    main._master_cache_set(BASE + "/v/index.m3u8", VARIANT)

    async def _setting(key, default=None):
        return "otakudesu" if key == "preferred_source" else default

    async def _none(*a, **k): return None
    async def _empty(*a, **k): return {}
    async def _mal(*a, **k): return "61967"

    monkeypatch.setattr(main, "get_setting", _setting)
    monkeypatch.setattr(main, "get_episode_cache_modes", _empty)
    monkeypatch.setattr(main, "set_episode_cache", _none)
    monkeypatch.setattr(main, "_resolve_mal_id", _mal)
    monkeypatch.setattr(main.aniskip, "get_skip_times", lambda *a, **k: {})
    monkeypatch.setattr(main.otaku, "resolve_stream", lambda slug, ep: _stream("Otakudesu"))
    monkeypatch.setattr(main.hi, "hianime_episodes", lambda slug: {})
    monkeypatch.setattr(main.hi, "hianime_m3u8", lambda maps, ep, mode, slug: _stream("HiAnime"))
    return asyncio.run(main.resolve(slug="black-clover-season-2-1-10492", ep=12, mode="sub", q="best",
                                    source=source, force=False, refresh=False, title="", mal_id="", anilist_id=""))


def _payload(result):
    import json
    return result if isinstance(result, dict) else json.loads(result.body)


def test_broken_otakudesu_falls_back_to_hianime(monkeypatch):
    _upstream(monkeypatch, 403, HTML_403)
    data = _payload(_resolve(monkeypatch))["data"]
    assert (data["server"], data["source"]) == ("HiAnime", "hianime")
    assert data["is_failover"] and data["failover_from"] == "otakudesu"


def test_working_otakudesu_is_kept(monkeypatch):
    _upstream(monkeypatch, 200, b"video-bytes")
    data = _payload(_resolve(monkeypatch))["data"]
    assert (data["server"], data["source"]) == ("Otakudesu", "otakudesu")
    assert not data.get("is_failover")


def test_explicit_otakudesu_reports_the_rejection(monkeypatch):
    _upstream(monkeypatch, 403, HTML_403)
    result = _payload(_resolve(monkeypatch, source="otakudesu"))
    assert not result.get("data")
    assert "ditolak servernya" in str(result)
