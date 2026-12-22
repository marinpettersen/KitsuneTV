"""Perbaikan hasil uji redesign KitsuneTV di TV asli dan web (PR #2)."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "android" / "app" / "src" / "main"
PLAYER = (APP / "java" / "id" / "kitsunetv" / "app" / "PlayerActivity.java").read_text(encoding="utf-8")
ADAPTER = (APP / "java" / "id" / "kitsunetv" / "app" / "AnimeAdapter.java").read_text(encoding="utf-8")
CSS = (ROOT / "frontend" / "css" / "style.css").read_text(encoding="utf-8")


def test_engine_id_not_shown_to_user():
    # Id mesin internal (os_merge/ai/raw) tidak boleh dirangkai ke teks yang tampil.
    assert '" [" + activeEngine' not in PLAYER
    assert '" · " + activeEngine' not in PLAYER
    assert "private String engineLabelShort()" in PLAYER


def test_tv_settings_sheet_matches_figma():
    for name in ("hd", "gauge", "subtitles", "style", "clock"):
        icon = APP / "res" / "drawable" / f"ic_sheet_{name}.xml"
        assert icon.exists(), icon
        assert f"R.drawable.ic_sheet_{name}" in PLAYER
    assert '"Subtitle & terjemahan", subLabel' in PLAYER
    assert '"Gaya subtitle", styleLabel' in PLAYER
    assert '"Gaya subtitle", "",' not in PLAYER
    assert "formatSpeedLabel(currentPlaybackSpeed).replace('x', '\\u00d7')" in PLAYER


def test_tv_focus_returns_to_opener():
    assert "final View keepFocus = isTv ? getCurrentFocus() : null;" in PLAYER
    assert "private void guardFocus(View v, long ms)" in PLAYER or "private void guardFocus(View v,long ms)" in PLAYER
    assert "restoreSheetOpenerFocus();" in PLAYER


def test_old_copy_replaced():
    assert "Pangkas Skala Layar Lebar" not in PLAYER
    assert 'holder.tvTitle.setText("Serial panjang")' in ADAPTER
    assert 'holder.tvTitle.setText("Musiman")' in ADAPTER


def test_web_detail_close_pill_and_mobile_switch():
    m = re.search(r"#detail-page \.detail-close-hint\{[^}]*\}", CSS)
    assert m and "var(--text-secondary)" not in m.group(0)
    assert ".set-row > .set-label { flex: 1 1 200px; }" in CSS


MAIN = (APP / "java" / "id" / "kitsunetv" / "app" / "MainActivity.java").read_text(encoding="utf-8")
DETAIL = (APP / "java" / "id" / "kitsunetv" / "app" / "DetailActivity.java").read_text(encoding="utf-8")
PALETTE = (APP / "java" / "id" / "kitsunetv" / "app" / "Palette.java").read_text(encoding="utf-8")


def test_round2_watched_only_near_end():
    # Tanda Ditonton tidak boleh dipasang saat episode mulai diputar.
    assert '.putBoolean("watched_" + slug + "_" + ep, true)' not in DETAIL
    assert '.putBoolean("watched_" + slug + "_" + ep, true)' not in PLAYER
    assert "static boolean isNearEnd(long posMs, long durMs)" in PLAYER
    assert "if (nearEnd) markEpisodeWatched(curSlug, curEp);" in PLAYER


def test_round2_style_sheet_matches_figma():
    assert '"Sangat bawah · 10dp", "Bawah · 22dp", "Sedang · 40dp", "Tinggi · 58dp"' in PLAYER
    assert '"Tipis · 15%", "Transparan sedang · 30%", "Gelap · 70%", "Tanpa kotak · 0%"' in PLAYER
    # Ukuran huruf TV sengaja lebih besar daripada Figma (14–22sp terlalu kecil dari sofa).
    assert '"Kecil · 18sp", "Sedang · 22sp", "Besar · 26sp", "Sangat besar · 30sp",' in PLAYER
    assert '"Ekstra besar · 34sp", "Jumbo · 38sp", "Maksimal · 42sp"};' in PLAYER
    assert '"Ukuran huruf", "Dilihat dari jarak sofa", "sub_size", "large"' in PLAYER
    for sp in (18, 22, 26, 30, 34, 38, 42):
        assert f"sizeSp = {sp}f;" in PLAYER
    assert 'it.header("Lebar maksimal")' in PLAYER and 'it.header("Jumlah baris")' in PLAYER
    assert "pendingSheetFocusLabel" in PLAYER


def test_round2_light_sheets_and_copy():
    assert "static void restyle(Activity a, boolean light)" in PALETTE
    assert "Palette.restyle(this, true);" in PLAYER
    assert '"Lewati opening"' in PLAYER and '"Lewati Opening"' not in PLAYER
    assert 'return "Pas";' in PLAYER and 'return "Fill";' not in PLAYER
    assert "FLAG_DIM_BEHIND" in PLAYER


def test_round3_focus_resume_preview():
    assert "lastOkControl = f;" in PLAYER
    assert "keyCode != KeyEvent.KEYCODE_BACK) focusGuardView = null;" in PLAYER
    assert "lastSheetDismissAt < 400" in PLAYER
    assert "player.addListener(resumeHoldListener);" in PLAYER
    assert "private void holdForResumePrompt()" in PLAYER
    assert "pw.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);" in PLAYER
