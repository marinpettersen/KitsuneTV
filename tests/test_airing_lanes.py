import asyncio
import os
import sys
import pytest

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if ROOT_DIR not in sys.path:
    sys.path.insert(0, ROOT_DIR)

from backend.main import _is_long_running, seasonal

def test_is_long_running_classification():
    # Long running anime
    assert _is_long_running("One Piece", None, 1999, 1180, "one-piece-100") is True
    assert _is_long_running("Case Closed", None, 1996, 1216, "case-closed-323") is True
    assert _is_long_running("Detective Conan", 0, 1996, 1200, "detective-conan") is True
    assert _is_long_running("Pokemon Horizons: The Series", None, 2023, 75, "pokemon-horizons") is True
    assert _is_long_running("Crayon Shin-chan", 0, 1992, 1100, "crayon-shin-chan") is True
    assert _is_long_running("Doraemon (2005)", None, 2005, 700, "doraemon-2005") is True
    assert _is_long_running("Boruto: Naruto Next Generations", 293, 2017, 293, "boruto") is True

    # Seasonal anime
    assert _is_long_running("Re:ZERO -Starting Life in Another World- Season 4", 19, 2026, 19, "re-zero-s4") is False
    assert _is_long_running("The Elusive Samurai Season 2", 12, 2026, 12, "elusive-samurai-s2") is False
    assert _is_long_running("BLEACH: Thousand-Year Blood War - The Calamity", 10, 2026, 10, "bleach-tybw-3") is False
    assert _is_long_running("Dan Da Dan", 12, 2024, 12, "dandadan") is False
    assert _is_long_running("Solo Leveling Season 2", 13, 2025, 13, "solo-leveling-s2") is False


@pytest.mark.asyncio
async def test_seasonal_airing_dual_lane_structure():
    res = await seasonal(which="airing", page=1)
    assert isinstance(res, dict)
    assert res.get("success") is True
    
    data = res.get("data", {})
    assert data.get("which") == "airing"
    assert "seasonal" in data
    assert "long_running" in data
    assert "items" in data

    seasonal_items = data.get("seasonal", [])
    long_running_items = data.get("long_running", [])
    items_with_headers = data.get("items", [])

    assert len(seasonal_items) > 0
    assert len(seasonal_items) <= 8, "Anime musiman wajib dibatasi maksimal 8 kartu per halaman"
    assert len(long_running_items) > 0
    assert len(long_running_items) <= 8, "Anime serial panjang wajib dibatasi maksimal 8 kartu per halaman"
    assert len(items_with_headers) >= len(seasonal_items) + len(long_running_items) + 2

    # Verifikasi header ada di items
    headers = [x for x in items_with_headers if x.get("is_header")]
    assert len(headers) == 2
    assert "MUSIMAN" in headers[0].get("header_title", "").upper()
    assert "PANJANG" in headers[1].get("header_title", "").upper()

    # Verifikasi seasonal anime pertama memuat badge TAMAT (terakhir tamat di atas)
    tamat_items = [x for x in seasonal_items if x.get("badge") == "TAMAT"]
    assert len(tamat_items) > 0
    assert tamat_items[0].get("is_finished") is True

    # Verifikasi serial panjang memuat badge SERIAL PANJANG
    assert all(x.get("is_long_running") is True for x in long_running_items)


@pytest.mark.asyncio
async def test_yani_neko_classified_as_seasonal():
    # Pastikan Yani Neko tidak masuk ke long_running
    assert _is_long_running("Yani Neko", 0, 0, 12, "chainsmoker-cat-121") is False
    assert _is_long_running("Yani Neko", 170, 0, 12, "chainsmoker-cat-121") is False

    res = await seasonal(which="airing", page=1)
    data = res.get("data", {})
    seasonal_items = data.get("seasonal", [])
    long_running_items = data.get("long_running", [])

    # Jika Yani Neko ada di respons, pastikan berada di seasonal, bukan long_running
    yani_in_long = [x for x in long_running_items if "yani" in x.get("title", "").lower() or "chainsmoker" in x.get("id", "").lower()]
    assert len(yani_in_long) == 0, f"Yani Neko bocor ke long_running: {yani_in_long}"

    yani_in_seasonal = [x for x in seasonal_items if "yani" in x.get("title", "").lower() or "chainsmoker" in x.get("id", "").lower()]
    if yani_in_seasonal:
        it = yani_in_seasonal[0]
        assert it.get("lane") == "seasonal"
        assert it.get("is_long_running") is False

@pytest.mark.asyncio
async def test_airing_serves_stale_immediately_and_refreshes_in_background(monkeypatch):
    """Cache kedaluwarsa harus dilayani instan (SWR), lalu disegarkan di latar belakang."""
    import backend.main as bm

    key = "airing_lanes_v6|page=1|safe=1"
    stale_payload = {
        "which": "airing", "page": 1, "total_pages": 5,
        "seasonal": [{"id": "x", "title": "X"}], "long_running": [],
        "items": [{"id": "x", "title": "X"}], "cached": False,
    }
    fresh_payload = dict(stale_payload, seasonal=[{"id": "y", "title": "Y"}])

    calls = {"build": 0}

    async def fake_get_browse_cache(k, ttl=6 * 3600):
        if ttl == 3600:
            return None            # cache utama dianggap kedaluwarsa
        return stale_payload       # versi basi masih ada (stale window)

    async def fake_set_browse_cache(k, payload):
        calls["set"] = payload

    async def fake_build(page, safe_mode_int):
        calls["build"] += 1
        return fresh_payload

    monkeypatch.setattr(bm, "get_browse_cache", fake_get_browse_cache)
    monkeypatch.setattr(bm, "set_browse_cache", fake_set_browse_cache)
    monkeypatch.setattr(bm, "_build_airing_payload", fake_build)
    monkeypatch.setattr(bm, "_AIRING_REFRESH_INFLIGHT", set())
    monkeypatch.setattr(bm, "_schedule_airing_totals", lambda: None)

    res = await bm.seasonal(which="airing", page=1)
    data = res.get("data", {})

    # Dilayani seketika dari data basi (tanpa blocking scrape)
    assert res.get("success") is True
    assert data.get("stale") is True
    assert data.get("cached") is True
    assert data.get("seasonal") == stale_payload["seasonal"]

    # Background refresh dijalankan (tidak blocking request)
    for _ in range(50):
        if calls.get("build", 0) > 0:
            break
        await asyncio.sleep(0.02)
    assert calls.get("build", 0) == 1, "Refresh latar belakang harus berjalan"

@pytest.mark.asyncio
async def test_airing_cold_path_builds_payload_and_caches(monkeypatch):
    """Cache kosong → payload dibangun, ditulis ke cache, dan ditandai bukan stale."""
    import backend.main as bm

    async def fake_get_browse_cache(k, ttl=6 * 3600):
        return None

    written = {}

    async def fake_set_browse_cache(k, payload):
        written["key"] = k
        written["payload"] = payload

    async def fake_build(page, safe_mode_int):
        return {"which": "airing", "page": page, "total_pages": 5,
                "seasonal": [], "long_running": [], "items": [], "cached": False}

    monkeypatch.setattr(bm, "get_browse_cache", fake_get_browse_cache)
    monkeypatch.setattr(bm, "set_browse_cache", fake_set_browse_cache)
    monkeypatch.setattr(bm, "_build_airing_payload", fake_build)
    monkeypatch.setattr(bm, "_schedule_airing_totals", lambda: None)

    res = await bm.seasonal(which="airing", page=1)
    data = res.get("data", {})

    assert res.get("success") is True
    assert data.get("stale") is None
    assert written["key"].startswith("airing_lanes_v6|page=1")
    assert written["payload"]["which"] == "airing"


def _fake_page(page, seasonal_ids, long_ids, total_pages=3):
    def it(i, lane):
        return {"id": i, "title": i, "lane": lane}
    return {
        "which": "airing", "page": page, "total_pages": total_pages,
        "seasonal": [it(i, "seasonal") for i in seasonal_ids],
        "long_running": [it(i, "long_running") for i in long_ids],
        "items": [{"is_header": True, "id": "header-seasonal", "lane": "seasonal"}]
                 + [it(i, "seasonal") for i in seasonal_ids]
                 + [{"is_header": True, "id": "header-long-running", "lane": "long_running"}]
                 + [it(i, "long_running") for i in long_ids],
        "cached": False,
    }


def test_airing_totals_count_unique_titles_across_all_pages(monkeypatch):
    """Total per jalur = judul unik di semua halaman releasing, bukan hanya halaman aktif."""
    import backend.main as bm

    def card(slug, title, sub=12):
        return {"id": slug, "title": title, "eps": 0, "sub": sub}

    pages = {
        1: [card("dandadan", "Dan Da Dan"), card("one-piece-100", "One Piece", 1150)],
        2: [card("dandadan", "Dan Da Dan"),            # bergeser antar halaman → dihitung sekali
            card("solo-s2", "Solo Leveling Season 2"), card("x-hentai", "X Hentai")],
        3: [card("conan", "Detective Conan", 1200), card("kaiju", "Kaiju No. 8")],
    }
    calls = []

    def fake_browse(params, page):
        calls.append(page)
        return {"items": pages.get(page, []), "page": page, "total_pages": 3}

    monkeypatch.setattr(bm.hi, "browse", fake_browse)
    totals = bm._crawl_airing_totals()
    assert totals["seasonal_total"] == 3        # dandadan, solo-s2, kaiju (hentai dibuang)
    assert totals["long_running_total"] == 2    # one piece, conan
    assert calls == [1, 2, 3]


@pytest.mark.asyncio
async def test_airing_response_carries_totals_and_keeps_old_shape(monkeypatch):
    """Field lama tetap; total ditambahkan di payload dan di header tiap jalur."""
    import time as _time
    import backend.main as bm

    page = _fake_page(1, ["a", "b"], ["one-piece"])
    totals = {"seasonal_total": 40, "long_running_total": 12, "computed_at": int(_time.time())}

    async def fake_get(k, ttl=6 * 3600):
        if k == bm._AIRING_TOTALS_KEY:
            return dict(totals)
        return _fake_page(1, ["a", "b"], ["one-piece"])

    scheduled = []
    monkeypatch.setattr(bm, "get_browse_cache", fake_get)
    monkeypatch.setattr(bm, "_schedule_airing_totals", lambda: scheduled.append(1))

    res = await bm.seasonal(which="airing", page=1)
    data = res["data"]
    for k in ("which", "page", "total_pages", "seasonal", "long_running", "items"):
        assert k in data
    assert data["seasonal"] == page["seasonal"]
    assert (data["seasonal_total"], data["long_running_total"]) == (40, 12)
    headers = {h["lane"]: h for h in data["items"] if h.get("is_header")}
    assert headers["seasonal"]["total"] == 40
    assert headers["long_running"]["total"] == 12
    assert scheduled == [], "Total masih segar, tidak perlu dihitung ulang"


@pytest.mark.asyncio
async def test_airing_without_totals_yet_schedules_crawl(monkeypatch):
    import backend.main as bm

    async def fake_get(k, ttl=6 * 3600):
        if k == bm._AIRING_TOTALS_KEY:
            return None
        return _fake_page(1, ["a"], [])

    scheduled = []
    monkeypatch.setattr(bm, "get_browse_cache", fake_get)
    monkeypatch.setattr(bm, "_schedule_airing_totals", lambda: scheduled.append(1))

    res = await bm.seasonal(which="airing", page=1)
    data = res["data"]
    assert "seasonal_total" not in data
    assert all("total" not in h for h in data["items"] if h.get("is_header"))
    assert scheduled == [1]


@pytest.mark.asyncio
async def test_releasing_titles_from_source_are_never_marked_finished(monkeypatch):
    """Sumber sudah menyaring status=releasing; episode 'penuh' di kartunya bukan tanda tamat."""
    import backend.main as bm

    items = [
        {"id": "new-show", "title": "New Show", "eps": 5, "sub": 5, "eps_released": 5, "eps_total": 5,
         "eps_counter": "5/5", "is_finished": True, "status": "finished", "badge": "TAMAT"},
        {"id": "one-piece-100", "title": "One Piece", "eps": 1150, "sub": 1150, "eps_released": 1150,
         "eps_total": 1150, "eps_counter": "1150/1150", "is_finished": True},
    ]
    monkeypatch.setattr(bm.hi, "browse", lambda params, page=1: {"items": items, "total_pages": 1})
    monkeypatch.setattr(bm.al, "recently_finished_page", lambda page, size: {"media": []})

    payload = await bm._build_airing_payload(1, 1)
    got = payload["seasonal"] + payload["long_running"]
    assert len(got) == 2
    for it in got:
        assert it["is_finished"] is False, it
        assert it["badge"] != "TAMAT", it
        assert it["eps_counter"].endswith("/?"), it
