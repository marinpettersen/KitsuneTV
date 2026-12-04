"""Perbaikan hasil uji redesign KitsuneTV di TV asli dan web (PR #2)."""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "android" / "app" / "src" / "main"
PLAYER = (APP / "java" / "id" / "tatap" / "app" / "PlayerActivity.java").read_text(encoding="utf-8")
ADAPTER = (APP / "java" / "id" / "tatap" / "app" / "AnimeAdapter.java").read_text(encoding="utf-8")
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
    assert "restore.isAttachedToWindow()" in PLAYER


def test_old_copy_replaced():
    assert "Pangkas Skala Layar Lebar" not in PLAYER
    assert 'holder.tvTitle.setText("Serial panjang")' in ADAPTER
    assert 'holder.tvTitle.setText("Musiman")' in ADAPTER


def test_web_detail_close_pill_and_mobile_switch():
    m = re.search(r"#detail-page \.detail-close-hint\{[^}]*\}", CSS)
    assert m and "var(--text-secondary)" not in m.group(0)
    assert ".set-row > .set-label { flex: 1 1 200px; }" in CSS
