"""
ani.pm: sumber cadangan terakhir berupa embed player (iframe), dipakai bila HiAnime, Otakudesu
dan AniChan gagal. Embed dicari lewat id AniList; judul dewasa tidak pernah dipetakan
(AniList isAdult:false + genre Hentai ditolak) dan embed selalu memakai adult=0.
Dokumentasi: https://ani.pm/developers (tanpa key, tanpa akun).
"""
import os
import urllib.parse

from api.anilist import ANILIST_URL, _get_al_client, _is_rate_limited, _record_rate_limit
from api.otakudesu import _is_title_match

ANIPM_BASE = os.getenv("ANIPM_BASE", "https://ani.pm").rstrip("/")

_ID_QUERY = """
query ($search: String) {
  Page(page: 1, perPage: 8) {
    media(search: $search, type: ANIME, isAdult: false, genre_not_in: ["Hentai"], sort: SEARCH_MATCH) {
      id
      idMal
      isAdult
      genres
      title { romaji english }
      synonyms
    }
  }
}
"""


def find_anilist_id(title: str) -> int:
    """Id AniList untuk judul ini, hanya bila judul + nomor season cocok (tidak pernah res[0] buta)."""
    title = (title or "").strip()
    if not title or "hentai" in title.lower() or _is_rate_limited():
        return 0
    r = _get_al_client().post(ANILIST_URL, json={"query": _ID_QUERY, "variables": {"search": title}})
    if r.status_code != 200:
        _record_rate_limit(r)
        return 0
    for m in (r.json().get("data") or {}).get("Page", {}).get("media", []) or []:
        if m.get("isAdult") or "Hentai" in (m.get("genres") or []):
            continue
        t = m.get("title") or {}
        names = [t.get("english") or "", t.get("romaji") or ""] + list(m.get("synonyms") or [])
        if any(_is_title_match(title, n) for n in names if n):
            return int(m["id"])
    return 0


def embed_url(anilist_id: int, ep: int, mode: str = "sub", sub: str = "id", start: int = 0) -> str:
    """URL embed resmi: /embed/ani/{id}/{ep}/{sub|dub}. sub = bahasa subtitle awal, atau "off"."""
    lang = "dub" if mode == "dub" else "sub"
    q = {"adult": "0", "autoplay": "1", "sub": sub or "id"}
    if start > 0:
        q["start"] = str(int(start))
    return f"{ANIPM_BASE}/embed/ani/{int(anilist_id)}/{max(1, int(ep))}/{lang}?{urllib.parse.urlencode(q)}"
