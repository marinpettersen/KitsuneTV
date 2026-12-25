"""Playlist yang ditolak karena header Origin (cache 404 basi di CDN) dicoba ulang tanpa Origin."""
import asyncio
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "backend"))

import api.desync as desync  # noqa: E402
import main  # noqa: E402

URL = "https://hls.dramahot.top/s2/12/720p/index.m3u8"
REFERER = "https://zokoanime.video/"
PLAYLIST = "#EXTM3U\n#EXTINF:5,\nseg-0.ts\n"
STALE_404 = b'{"error":"upstream","status":404}'


class _Resp:
    def __init__(self, status, body):
        self.status_code = status
        self.content = body
        self.text = body.decode()
        self.headers = {}


def _run(monkeypatch, upstream, direct=None):
    """upstream(headers) -> bytes; direct(headers) -> _Resp. Kembalikan (hasil, Origin tiap permintaan)."""
    origins = []

    def fake_desync(url, headers=None, timeout=0):
        origins.append(headers.get("Origin"))
        return upstream(headers)

    class _Client:
        async def get(self, url, headers=None):
            origins.append(headers.get("Origin"))
            if direct:
                return direct(headers)
            body = upstream(headers)
            return _Resp(200 if b"#EXTM3U" in body else 404, body)

    monkeypatch.setattr(desync, "tls_desync_request", fake_desync)
    monkeypatch.setattr(main, "_get_video_client", lambda url: _Client())
    monkeypatch.setattr(main, "_master_cache_get", lambda url: None)
    monkeypatch.setattr(main, "_master_cache_set", lambda url, txt: None)
    return asyncio.run(main._get_m3u8_manifest_bytes(URL, REFERER)), origins


def test_stale_404_keyed_on_origin_is_retried_without_origin(monkeypatch):
    out, origins = _run(monkeypatch, lambda h: STALE_404 if "Origin" in h else PLAYLIST.encode())
    assert out and b"#EXTM3U" in out and b"/api/player/video?url=" in out
    assert origins[0] == "https://zokoanime.video"
    assert origins[-1] is None


def test_healthy_playlist_keeps_origin_and_single_request(monkeypatch):
    out, origins = _run(monkeypatch, lambda h: PLAYLIST.encode())
    assert out
    assert origins == ["https://zokoanime.video"]


def test_playlist_missing_everywhere_still_fails(monkeypatch):
    out, origins = _run(monkeypatch, lambda h: STALE_404)
    assert out is None
    assert None in origins


def test_network_failure_does_not_double_the_wait(monkeypatch):
    def down(_headers):
        raise OSError("connection reset")

    out, origins = _run(monkeypatch, down, direct=down)
    assert out is None
    assert None not in origins
