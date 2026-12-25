import os
import sys

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if ROOT_DIR not in sys.path:
    sys.path.insert(0, ROOT_DIR)

from backend.api import anilist as al


class _Resp:
    def __init__(self, status, data=None):
        self.status_code = status
        self._d = data

    def json(self):
        return self._d

    def raise_for_status(self):
        if self.status_code >= 400:
            raise RuntimeError(self.status_code)


def _use(monkeypatch, resp):
    class Client:
        def get(self, url, params=None):
            assert params == {"anilist_id": 1}
            return resp
    monkeypatch.setattr(al, "_get_al_client", lambda: Client())


def test_picks_https_fanart(monkeypatch):
    _use(monkeypatch, _Resp(200, {"images": [
        {"coverType": "Banner", "url": "https://img/banner.jpg"},
        {"coverType": "Fanart", "url": "http://img/insecure.jpg"},
        {"coverType": "Fanart", "url": "https://img/fanart.jpg"},
    ]}))
    assert al.hd_backdrop(1) == "https://img/fanart.jpg"


def test_empty_when_missing(monkeypatch):
    _use(monkeypatch, _Resp(404))
    assert al.hd_backdrop(1) == ""
    _use(monkeypatch, _Resp(200, {"images": None}))
    assert al.hd_backdrop(1) == ""


def test_lookup_not_queued_behind_busy_pool(monkeypatch):
    """Pencarian sumber video bisa memenuhi pool bawaan; gambar latar tidak boleh ikut mengantre."""
    import asyncio
    import threading
    from backend import main

    async def none(*a, **k):
        return None
    monkeypatch.setattr(main, "get_browse_cache", none)
    monkeypatch.setattr(main, "set_browse_cache", none)
    monkeypatch.setattr(main.anipm, "find_anilist_id", lambda q: 1)
    monkeypatch.setattr(main.al, "hd_backdrop", lambda i: "https://img/fanart.jpg")
    release = threading.Event()

    async def run():
        loop = asyncio.get_running_loop()
        busy = [loop.run_in_executor(None, release.wait, 10) for _ in range(64)]
        try:
            return await asyncio.wait_for(main.anime_backdrop_endpoint("x-1", title="X"), 2)
        finally:
            release.set()
            await asyncio.gather(*busy)

    r = asyncio.run(run())
    assert r["data"]["backdrop"] == "https://img/fanart.jpg"
