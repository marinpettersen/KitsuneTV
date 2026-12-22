import os
import sys
import pytest

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if ROOT_DIR not in sys.path:
    sys.path.insert(0, ROOT_DIR)

from backend.database import (
    _is_watched_row, clear_progress, close_db_pool, init_db, get_progress, get_watched_episodes,
    save_progress, set_episodes_watched,
)

SLUG = "test-mark-watched-zz"


def test_watched_rule():
    assert _is_watched_row(1, 1)            # tanda manual
    assert _is_watched_row(1410, 1440)      # sisa 30 dtk
    assert not _is_watched_row(1000, 1440)  # masih di tengah
    assert not _is_watched_row(0, 0)        # durasi belum diketahui
    assert _is_watched_row(90, 100)         # episode pendek: sisa 10%


@pytest.mark.asyncio
async def test_mark_and_unmark_keeps_known_duration():
    await init_db()
    await clear_progress(SLUG)
    try:
        await save_progress(SLUG, 2, 300, 1440)  # setengah jalan
        assert await get_watched_episodes(SLUG) == []

        assert await set_episodes_watched(SLUG, [1, 2, 3, 2, 0], True) == 3
        assert await get_watched_episodes(SLUG) == [1, 2, 3]
        row = await get_progress(SLUG, 2)
        assert row["progress"] == row["duration"] == 1440

        await set_episodes_watched(SLUG, [2], False)
        assert await get_watched_episodes(SLUG) == [1, 3]
        assert await get_progress(SLUG, 2) is None
    finally:
        await clear_progress(SLUG)
        await close_db_pool()


@pytest.mark.asyncio
async def test_history_flags_new_episode(monkeypatch):
    import backend.main as m

    await init_db()
    await clear_progress(SLUG)
    try:
        await save_progress(SLUG, 3, 1440, 1440)
        await save_progress(SLUG + "-b", 3, 200, 1440)

        async def fake_cache(key, ttl=0):
            return {"episodes": [{"ep": i} for i in range(1, 6)]}

        monkeypatch.setattr(m, "get_browse_cache", fake_cache)
        rows = await m._enrich_history([
            {"slug": SLUG, "episode": 3},          # selesai, ada Ep 4-5
            {"slug": SLUG + "-b", "episode": 3},   # belum selesai
            {"slug": SLUG + "-c", "episode": 5},   # sudah episode terakhir
        ])
        assert [r["new_episode"] for r in rows] == [True, False, False]
        assert rows[0]["latest_ep"] == 5 and rows[0]["ep_done"] is True
    finally:
        await clear_progress(SLUG)
        await clear_progress(SLUG + "-b")
        await close_db_pool()
        db_mod = sys.modules.get("database")  # main.py mengimpor modul ini dengan nama pendek
        if db_mod is not None:
            await db_mod.close_db_pool()


@pytest.mark.asyncio
async def test_watched_titles_lists_finished_titles_only():
    from backend.database import get_watched_titles
    await init_db()
    await clear_progress(SLUG)
    try:
        await save_progress(SLUG, 1, 300, 1440)  # belum selesai
        assert not [t for t in await get_watched_titles() if t["slug"] == SLUG]
        await set_episodes_watched(SLUG, [1, 2], True)
        row = next(t for t in await get_watched_titles() if t["slug"] == SLUG)
        assert row["watched"] == 2 and row["last_episode"] == 2 and row["sub"] == "2 ep ditonton"
    finally:
        await clear_progress(SLUG)
        await close_db_pool()


@pytest.mark.asyncio
async def test_watched_endpoint_returns_history_episode():
    import backend.main as m
    from backend.database import add_history, remove_history
    await m.init_db()
    db_mod = sys.modules.get("database")  # main.py mengimpor modul ini dengan nama pendek
    try:
        await remove_history(SLUG)
        assert (await m.list_watched_episodes(SLUG))["data"]["history_episode"] == 0
        await add_history(SLUG, "Judul", 7)
        assert (await m.list_watched_episodes(SLUG))["data"]["history_episode"] == 7
    finally:
        await remove_history(SLUG)
        await close_db_pool()
        if db_mod is not None:
            await db_mod.close_db_pool()
