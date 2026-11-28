"""Sinkron riwayat, progres dan favorit antar perangkat lewat Supabase (REST/PostgREST).

Tanpa akun: semua perangkat memakai satu kode sinkron acak (header `x-sync-code`).
Server hanya menampilkan baris milik kode itu (RLS, lihat supabase/migrations/*_sync_items.sql).
SQLite lokal tetap sumber utama; sinkron berjalan di belakang dan aman saat offline.
"""
import asyncio
import re
import secrets
import time
from datetime import datetime, timezone

import httpx

from config import SYNC_URL, SYNC_KEY
from database import get_setting, set_setting, sync_collect, sync_apply

CODE_RE = re.compile(r"^[A-Za-z0-9_-]{32,128}$")
STATE = {"last_ok": 0, "last_error": "", "pushed": 0, "pulled": 0}
_lock = asyncio.Lock()
_poke_task = None
_PAGE = 500


def new_code() -> str:
    return secrets.token_urlsafe(24)  # 32 karakter, 192 bit


def _ts_iso(ts: str) -> str:
    return (ts or "").replace(" ", "T")[:19] + "Z"


def _utc_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%S")


async def set_code(code: str):
    """Pasang/ganti kode. Kursor direset supaya semua data lokal terkirim dan semua data server ditarik."""
    await set_setting("sync_code", code)
    await set_setting("sync_push_since", "")
    await set_setting("sync_pull_cursor", "")
    STATE.update(last_ok=0, last_error="", pushed=0, pulled=0)


async def status() -> dict:
    code = await get_setting("sync_code", "")
    return {"enabled": bool(code), "code": code, "configured": bool(SYNC_URL and SYNC_KEY),
            "running": _lock.locked(), **STATE}


async def sync_now() -> bool:
    code = await get_setting("sync_code", "")
    if not code or not SYNC_URL or not SYNC_KEY:
        return False
    async with _lock:
        base = SYNC_URL.rstrip("/") + "/rest/v1/sync_items"
        h = {"apikey": SYNC_KEY, "x-sync-code": code, "Content-Type": "application/json"}
        try:
            async with httpx.AsyncClient(timeout=15.0) as c:
                started = _utc_now()
                items = await sync_collect(await get_setting("sync_push_since", ""))
                for i in range(0, len(items), 200):
                    payload = [{"kind": k, "item_key": key, "data": d, "deleted": dl, "updated_at": _ts_iso(ts)}
                               for (k, key, d, dl, ts) in items[i:i + 200]]
                    r = await c.post(base, params={"on_conflict": "owner,kind,item_key"}, json=payload,
                                     headers={**h, "Prefer": "resolution=merge-duplicates,return=minimal"})
                    if r.status_code >= 300:
                        raise RuntimeError(f"kirim {r.status_code}: {r.text[:160]}")
                await set_setting("sync_push_since", started)

                cursor = await get_setting("sync_pull_cursor", "")
                pulled = 0
                while True:
                    params = {"select": "kind,item_key,data,deleted,updated_at,synced_at",
                              "order": "synced_at.asc", "limit": str(_PAGE)}
                    if cursor:
                        params["synced_at"] = "gt." + cursor
                    r = await c.get(base, params=params, headers=h)
                    if r.status_code >= 300:
                        raise RuntimeError(f"tarik {r.status_code}: {r.text[:160]}")
                    rows = r.json()
                    if not rows:
                        break
                    pulled += await sync_apply(rows)
                    cursor = rows[-1]["synced_at"]
                    await set_setting("sync_pull_cursor", cursor)
                    if len(rows) < _PAGE:
                        break
            STATE.update(last_ok=int(time.time()), last_error="", pushed=len(items), pulled=pulled)
            return True
        except Exception as e:
            STATE["last_error"] = str(e)[:200] or e.__class__.__name__
            return False


def poke(delay: float = 20.0):
    """Jadwalkan sinkron sebentar lagi setelah ada perubahan (digabung bila beruntun)."""
    global _poke_task
    if _poke_task and not _poke_task.done():
        return

    async def _later():
        await asyncio.sleep(delay)
        await sync_now()
    try:
        _poke_task = asyncio.create_task(_later())
    except RuntimeError:
        pass


async def run_forever(interval: float = 300.0):
    await asyncio.sleep(5)
    while True:
        try:
            await sync_now()
        except Exception:
            pass
        await asyncio.sleep(interval)
