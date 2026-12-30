"""AnimeTosho Subtitle Engine for KitsuneTV.

Mengambil dan mengekstrak attachment subtitle khusus anime langsung dari rilis
resmi (Crunchyroll, Netflix, Bstation, Muse) dan fansub (Judas, SubsPlease, Erai-raws, DKB, dll.)
melalui AnimeTosho.

Fitur:
  - Khusus menyaring dan mengambil subtitle yang pasti berbahasa Indonesia ([ind, ASS], [ind, SRT]).
  - Dekompresi instan format XZ (.xz) menggunakan pustaka bawaan `lzma`.
  - Konversi format fansub ASS / SRT presisi tinggi ke cue WebVTT.
  - Bypass DNS & DPI via DoH Cloudflare / Google dan TLS Record desynchronization.
"""
import html
import json
import lzma
import re
import threading
import time
import urllib.parse
from concurrent.futures import ThreadPoolExecutor

import httpx

from config import HI_UA
from api.desync import tls_desync_request, _resolve_host

_AT_SEARCH_CACHE = {}
_AT_TEXT_CACHE = {}

# Jumlah permintaan AnimeTosho yang boleh berjalan bersamaan dalam satu pencarian
_AT_WORKERS = 6
_at_client = None
_at_client_lock = threading.Lock()

# Daftar hostname resmi & IP CDN fallback
_AT_HOSTS = ["feed.animetosho.net", "animetosho.net"]


def _clean_anime_title(title: str, slug: str = "") -> list:
    """Bersihkan judul anime dari embel-embel episode/season dan kembalikan daftar variasi judul untuk pencarian."""
    titles = []
    t = (title or "").strip()
    if t:
        t_clean = re.sub(r"\b(?:season\s*\d+|\d+(?:nd|rd|th|st)\s*season|part\s*\d+|cour\s*\d+|s\d+)\b", "", t, flags=re.I)
        t_clean = re.sub(r"\([^)]*\)", " ", t_clean)
        t_clean = re.sub(r"\[[^\]]*\]", " ", t_clean)
        t_clean = re.sub(r"\s+", " ", t_clean).strip(" -:")
        if t_clean and t_clean not in titles:
            titles.append(t_clean)

    if slug:
        s = slug.split(":", 1)[1] if ":" in slug else slug
        s = re.sub(r"-\d+$", "", s)
        s = s.replace("-sub-indo", "").replace("-episode", "")
        slug_title = re.sub(r"\s+", " ", s.replace("-", " ")).strip()
        slug_clean = re.sub(r"\b(?:season\s*\d+|\d+(?:nd|rd|th|st)\s*season|part\s*\d+|cour\s*\d+|s\d+)\b", "", slug_title, flags=re.I)
        slug_clean = re.sub(r"\s+", " ", slug_clean).strip(" -:")
        if slug_clean and slug_clean not in titles:
            titles.append(slug_clean)

    return titles or ["Anime"]


def _get_client():
    """Client httpx bersama agar koneksi TLS dipakai ulang antar permintaan."""
    global _at_client
    with _at_client_lock:
        if _at_client is None:
            _at_client = httpx.Client(follow_redirects=True)
        return _at_client


def _http_get_raw(url: str, headers: dict = None, timeout: float = 8.0) -> bytes:
    """Ambil response bytes via httpx dengan fallback ke tls_desync_request."""
    hdrs = {"User-Agent": HI_UA}
    if headers:
        hdrs.update(headers)

    try:
        r = _get_client().get(url, headers=hdrs, timeout=timeout)
        if r.status_code == 200 and r.content:
            return r.content
    except Exception:
        pass

    try:
        raw = tls_desync_request(url, headers=hdrs, timeout=timeout)
        if raw:
            return raw
    except Exception:
        pass

    return b""


def _is_indonesian_subtitle_label(label: str) -> bool:
    """True jika label track subtitle mengindikasikan Bahasa Indonesia.
    Mengecualikan Bahasa Melayu / Malaysia ([may, malay) agar tidak tertukar."""
    if not label:
        return False
    low = label.lower()
    if any(m in low for m in ("[may,", "malay", "(may)", "(ms)", "[ms,")):
        return False
    return any(k in low for k in (
        "[ind,",
        "[ind ",
        "(ind)",
        "indonesian",
        "bahasa indonesia",
        "cr [ind",
        "cr (ind",
    ))


def search_animetosho_indonesian(title: str, slug: str = "", ep: int = 1, season: int = 1) -> list:
    """Cari daftar track subtitle khusus Bahasa Indonesia dari AnimeTosho untuk episode anime aktif."""
    from api.opensubtitles import (
        clean_anime_title_variations,
        _extract_file_season_num,
        _extract_file_episode_num,
        is_accurate_sub_title_match,
    )
    clean_titles = clean_anime_title_variations(title, slug)
    ep = max(1, int(ep or 1))
    season = max(1, int(season or 1))

    if season <= 1:
        # Ekstrak nomor season dari title atau slug jika ada indikasi Season 2+
        combined_text = f"{title or ''} {slug or ''}"
        s_extracted = _extract_file_season_num(combined_text)
        if s_extracted > 1:
            season = s_extracted

    primary_title = clean_titles[0]
    cache_key = f"{primary_title.lower()}|s{season}|e{ep}|id"
    cached = _AT_SEARCH_CACHE.get(cache_key)
    if cached and (time.time() - cached[1] < 1800):
        return cached[0]

    # Bangun beberapa pola kueri pencarian AnimeTosho
    queries = []
    for c_title in clean_titles:
        if season > 1:
            queries.append(f"{c_title} S{season:02d}E{ep:02d}")
            queries.append(f"{c_title} Season {season} {ep:02d}")
            queries.append(f"{c_title} S{season} {ep:02d}")
        else:
            queries.append(f"{c_title} S{season:02d}E{ep:02d}")
            queries.append(f"{c_title} {ep:02d}")
            queries.append(f"{c_title} E{ep:02d}")

    # Titik dua dan huruf besar tidak memengaruhi hasil AnimeTosho, jadi kueri kembar cukup dikirim sekali
    unique = {}
    for q in queries:
        unique.setdefault(re.sub(r"[\s:]+", " ", q).lower(), q)
    queries = list(unique.values())

    results = []
    seen_urls = set()
    seen_ids = set()
    complete = True

    pool = ThreadPoolExecutor(max_workers=_AT_WORKERS)
    try:
        feeds = [
            pool.submit(_http_get_raw, f"https://feed.animetosho.net/json?q={urllib.parse.quote(q)}", timeout=7.0)
            for q in queries
        ]
        for feed in feeds:
            try:
                items = json.loads(feed.result().decode("utf-8", errors="replace"))
            except Exception:
                complete = False
                continue

            if not isinstance(items, list):
                continue

            # Periksa rilis torrent teratas yang paling relevan (hingga 12 item)
            views = []
            for item in items[:12]:
                t_title = item.get("title") or item.get("torrent_name") or ""
                t_id = item.get("id")
                # Rilis yang sama muncul di banyak kueri; halamannya cukup dibuka sekali
                if not t_id or not t_title or t_id in seen_ids:
                    continue

                # Verifikasi kecocokan nomor season jika terdeteksi di torrent
                t_season = _extract_file_season_num(t_title)
                if t_season > 0 and t_season != season:
                    continue

                # Verifikasi kecocokan nomor episode eksplisit di torrent
                t_ep = _extract_file_episode_num(t_title)
                if t_ep > 0 and t_ep != ep:
                    continue

                # Verifikasi ketat kecocokan judul anime agar subtitle tidak tertukar
                if not any(is_accurate_sub_title_match(c_title, t_title, target_season=season, target_ep=ep) for c_title in clean_titles):
                    continue

                seen_ids.add(t_id)
                views.append((t_title, pool.submit(_http_get_raw, f"https://animetosho.net/view/{t_id}", timeout=6.0)))

            for t_title, view in views:
                v_html = view.result().decode("utf-8", errors="replace")
                if not v_html:
                    complete = False
                    continue

                # Ekstrak semua link subtitle attachment
                matches = re.findall(
                    r'<a[^>]+href=[\"\'](/download/\d+/subs/file/(\d+))[\"\'][^>]*>([^<]+)</a>',
                    v_html,
                )

                for href, file_id, label in matches:
                    clean_lbl = html.unescape(label).strip()
                    if not _is_indonesian_subtitle_label(clean_lbl):
                        continue

                    full_url = f"https://animetosho.net{href}"
                    if full_url in seen_urls:
                        continue
                    seen_urls.add(full_url)

                    # Ekstrak nama fansub / rilis
                    m_group = re.match(r"^\[([^\]]+)\]", t_title)
                    group_name = m_group.group(1) if m_group else "Fansub"

                    is_ass = "ass" in clean_lbl.lower()
                    results.append({
                        "id": f"at_{file_id}",
                        "file_id": file_id,
                        "filename": f"{group_name} - {primary_title} S{season:02d}E{ep:02d} ({clean_lbl})",
                        "label": f"[{group_name}] {clean_lbl}",
                        "lang": "id",
                        "format": "ass" if is_ass else "srt",
                        "url": full_url,
                        "torrent_title": t_title,
                        "source": "AnimeTosho",
                        "score": 150 + (20 if is_ass else 0) + (10 if "judas" in group_name.lower() or "subsplease" in group_name.lower() or "erai" in group_name.lower() else 0),
                    })

            if results:
                break
    finally:
        pool.shutdown(wait=False, cancel_futures=True)

    results.sort(key=lambda x: x["score"], reverse=True)
    # Hasil kosong hanya disimpan bila semua permintaan berhasil, supaya gangguan jaringan tidak ikut tersimpan
    if results or complete:
        _AT_SEARCH_CACHE[cache_key] = (results, time.time())
    return results


def download_animetosho_sub_text(url: str, file_id: str = "") -> str:
    """Unduh subtitle dari AnimeTosho (.xz), dekompresi, dan kembalikan teks utuh (.ass / .srt)."""
    target_url = url
    if not target_url and file_id:
        target_url = f"https://animetosho.net/download/subs/file/{file_id}"

    if not target_url:
        raise ValueError("URL AnimeTosho tidak valid")

    if target_url in _AT_TEXT_CACHE:
        txt, ts = _AT_TEXT_CACHE[target_url]
        if time.time() - ts < 3600:
            return txt

    raw_bytes = _http_get_raw(target_url, timeout=10.0)
    if not raw_bytes:
        raise RuntimeError("Gagal mengunduh subtitle dari AnimeTosho")

    # Konten dari AnimeTosho selalu dikompresi dengan format XZ (.xz)
    if raw_bytes[:5] == b"\xfd7zXZ" or raw_bytes[:2] == b"\xfd7":
        try:
            decompressed = lzma.decompress(raw_bytes)
            raw_bytes = decompressed
        except Exception as e:
            raise RuntimeError(f"Gagal dekompresi XZ AnimeTosho: {e}")

    text = raw_bytes.decode("utf-8", errors="replace").lstrip("\ufeff")
    _AT_TEXT_CACHE[target_url] = (text, time.time())
    return text
