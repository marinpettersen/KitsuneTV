"""Sinkron riwayat, progres dan favorit antar perangkat lewat Supabase (REST/PostgREST).

Tanpa akun: semua perangkat memakai satu kode sinkron acak (header `x-sync-code`).
Server hanya menampilkan baris milik kode itu (RLS, lihat supabase/migrations/*_sync_items.sql).
SQLite lokal tetap sumber utama; sinkron berjalan di belakang dan aman saat offline.

Pengaturan AI (API key, model, endpoint, prompt) ikut hanya bila diaktifkan per perangkat
(setting `sync_ai`). Isinya dienkripsi di perangkat dengan kunci turunan kode sinkron, jadi
server cuma menyimpan teks acak.
"""
import asyncio
import base64
import hashlib
import hmac
import json
import os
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
AI_KEYS = ("translate_apikey", "translate_model", "translate_apiurl", "translate_custom_prompt")


def new_code() -> str:
    return secrets.token_urlsafe(24)  # 32 karakter, 192 bit


def _ts_iso(ts: str) -> str:
    return (ts or "").replace(" ", "T")[:19] + "Z"


def _utc_now() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%S")


# ---- Enkripsi pengaturan AI (stdlib saja: HMAC-SHA256 sebagai stream cipher + tag) ----
def _ai_keys(code: str):
    k = code.encode()
    return (hmac.new(k, b"kitsunetv-sync-ai-enc", hashlib.sha256).digest(),
            hmac.new(k, b"kitsunetv-sync-ai-mac", hashlib.sha256).digest())


def _stream(key: bytes, nonce: bytes, n: int) -> bytes:
    out = b""
    i = 0
    while len(out) < n:
        out += hmac.new(key, nonce + i.to_bytes(4, "big"), hashlib.sha256).digest()
        i += 1
    return out[:n]


def seal(code: str, obj: dict) -> str:
    ek, mk = _ai_keys(code)
    nonce = os.urandom(16)
    pt = json.dumps(obj, separators=(",", ":")).encode()
    ct = bytes(a ^ b for a, b in zip(pt, _stream(ek, nonce, len(pt))))
    tag = hmac.new(mk, nonce + ct, hashlib.sha256).digest()
    return base64.urlsafe_b64encode(b"\x01" + nonce + ct + tag).decode()


def unseal(code: str, token: str):
    """Kembalikan dict, atau None bila token rusak / bukan dari kode yang sama."""
    try:
        raw = base64.urlsafe_b64decode(token.encode())
        if raw[:1] != b"\x01" or len(raw) < 1 + 16 + 32:
            return None
        nonce, ct, tag = raw[1:17], raw[17:-32], raw[-32:]
        ek, mk = _ai_keys(code)
        if not hmac.compare_digest(tag, hmac.new(mk, nonce + ct, hashlib.sha256).digest()):
            return None
        obj = json.loads(bytes(a ^ b for a, b in zip(ct, _stream(ek, nonce, len(ct)))))
        return obj if isinstance(obj, dict) else None
    except Exception:
        return None


async def set_code(code: str):
    """Pasang/ganti kode. Kursor direset supaya semua data lokal terkirim dan semua data server ditarik."""
    await set_setting("sync_code", code)
    await set_setting("sync_push_since", "")
    await set_setting("sync_pull_cursor", "")
    await set_setting("sync_ai_ts", "")  # pengaturan AI di server (bila ada) menang saat bergabung
    STATE.update(last_ok=0, last_error="", pushed=0, pulled=0)


async def set_ai(enabled: bool):
    """Nyalakan/matikan sinkron pengaturan AI di perangkat ini. Saat dinyalakan, milik server
    (bila sudah ada) dipakai dulu; kalau belum ada, pengaturan perangkat ini yang dikirim."""
    await set_setting("sync_ai", "1" if enabled else "")
    await set_setting("sync_ai_ts", "")
    if enabled:
        await set_setting("sync_pull_cursor", "")


async def mark_ai_changed():
    """Dipanggil saat pengaturan AI diubah di perangkat ini."""
    if await get_setting("sync_ai", ""):
        await set_setting("sync_ai_ts", _utc_now())


async def _ai_item(code: str, ts: str):
    vals = {k: await get_setting(k, "") or "" for k in AI_KEYS}
    return ("settings", "ai", {"enc": seal(code, vals)}, False, ts)


async def _apply_ai(code: str, rows) -> int:
    from database import _sync_ts_local
    changed = 0
    for r in rows:
        if r.get("item_key") != "ai" or r.get("deleted"):
            continue
        try:
            ts = _sync_ts_local(r.get("updated_at"))
        except Exception:
            continue
        local = await get_setting("sync_ai_ts", "")
        if local and local >= ts:
            continue
        vals = unseal(code, str((r.get("data") or {}).get("enc") or ""))
        if vals is None:
            continue
        for k in AI_KEYS:
            if k in vals and isinstance(vals[k], str):
                await set_setting(k, vals[k])
        await set_setting("sync_ai_ts", ts)
        changed += 1
    return changed


async def status() -> dict:
    code = await get_setting("sync_code", "")
    return {"enabled": bool(code), "code": code, "configured": bool(SYNC_URL and SYNC_KEY),
            "ai": bool(await get_setting("sync_ai", "")), "running": _lock.locked(), **STATE}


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
                since = await get_setting("sync_push_since", "")
                items = await sync_collect(since)
                ai_on = bool(await get_setting("sync_ai", ""))
                ai_ts = await get_setting("sync_ai_ts", "") if ai_on else ""
                if ai_ts and ai_ts >= since:
                    items.append(await _ai_item(code, ai_ts))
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
                    pulled += await sync_apply([x for x in rows if x.get("kind") != "settings"])
                    if ai_on:
                        pulled += await _apply_ai(code, [x for x in rows if x.get("kind") == "settings"])
                    cursor = rows[-1]["synced_at"]
                    await set_setting("sync_pull_cursor", cursor)
                    if len(rows) < _PAGE:
                        break

                # Baru dinyalakan dan server belum punya pengaturan AI: kirim milik perangkat ini.
                if ai_on and not await get_setting("sync_ai_ts", "") and await get_setting("translate_apikey", ""):
                    ai_ts = _utc_now()
                    await set_setting("sync_ai_ts", ai_ts)
                    r = await c.post(base, params={"on_conflict": "owner,kind,item_key"},
                                     json=[{"kind": "settings", "item_key": "ai",
                                            "data": (await _ai_item(code, ai_ts))[2], "deleted": False,
                                            "updated_at": _ts_iso(ai_ts)}],
                                     headers={**h, "Prefer": "resolution=merge-duplicates,return=minimal"})
                    if r.status_code >= 300:
                        await set_setting("sync_ai_ts", "")
                        raise RuntimeError(f"kirim {r.status_code}: {r.text[:160]}")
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
