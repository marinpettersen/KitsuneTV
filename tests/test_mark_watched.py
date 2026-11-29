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
