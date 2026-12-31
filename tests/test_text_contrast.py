"""Teks paling redup harus tetap terbaca: kontras minimal 4,5:1 (WCAG AA)."""

import re
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
CSS = (ROOT / "frontend/css/style.css").read_text(encoding="utf-8")
THEMES = (ROOT / "android/app/src/main/res/values/themes.xml").read_text(encoding="utf-8")
PALETTE = (ROOT / "android/app/src/main/java/id/kitsunetv/app/Palette.java").read_text(encoding="utf-8")


def _luminance(color):
    channels = [int(color[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    r, g, b = [c / 12.92 if c <= 0.03928 else ((c + 0.055) / 1.055) ** 2.4 for c in channels]
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def _contrast(a, b):
    high, low = sorted((_luminance(a), _luminance(b)), reverse=True)
    return (high + 0.05) / (low + 0.05)


def _css_tokens(selector):
    """Token hex dari blok pertama milik selector."""
    block = re.search(r"^" + re.escape(selector) + r"\s*\{(.*?)\}", CSS, re.S | re.M).group(1)
    return dict(re.findall(r"--([a-z-]+):\s*(#[0-9a-fA-F]{6})\b", block))


def _android_themes():
    """Tiga tema sesuai urutan di themes.xml: gelap, AMOLED (mewarisi gelap), terang."""
    styles = [dict(re.findall(r'<item name="(kit\w+)">(#[0-9A-Fa-f]{6})</item>', body))
              for body in re.findall(r"<style [^>]*>(.*?)</style>", THEMES, re.S)]
    dark, amoled, light = [s for s in styles if "kitBgRoot" in s]
    return {"gelap": dark, "amoled": {**dark, **amoled}, "terang": light}


@pytest.mark.parametrize("selector", [":root", '[data-theme="light"]'])
@pytest.mark.parametrize("text", ["text-muted", "text-faint"])
@pytest.mark.parametrize("background", ["bg", "surface", "surface-hover"])
def test_web_dim_text_contrast(selector, text, background):
    tokens = _css_tokens(selector)
    assert _contrast(tokens[text], tokens[background]) >= 4.5


@pytest.mark.parametrize("theme", ["gelap", "amoled", "terang"])
@pytest.mark.parametrize("text", ["kitTextMuted", "kitTextDim", "kitTextHint"])
@pytest.mark.parametrize("background", ["kitBgRoot", "kitSurface", "kitSurfaceElevated"])
def test_android_dim_text_contrast(theme, text, background):
    tokens = _android_themes()[theme]
    assert _contrast(tokens[text], tokens[background]) >= 4.5


@pytest.mark.parametrize("background", ["bg", "surface", "surface-hover", "surface-active"])
def test_web_light_accent_text_contrast(background):
    tokens = _css_tokens('[data-theme="light"]')
    assert _contrast(tokens["accent-text"], tokens[background]) >= 4.5


@pytest.mark.parametrize("name", ["Amber", "Putih", "Sakura", "Biru", "Hijau", "Ungu"])
@pytest.mark.parametrize("background", ["kitBgRoot", "kitSurface", "kitSurfaceElevated"])
def test_android_light_accent_text_contrast(name, background):
    style = re.search(rf'<style name="Accent.{name}.Light".*?</style>', THEMES).group(0)
    color = re.search(r'"kitAccentText">(#[0-9A-F]{6})', style).group(1)
    assert _contrast(color, _android_themes()["terang"][background]) >= 4.5


def test_palette_default_matches_dark_theme():
    default = re.search(r"int textHint = 0xFF([0-9A-F]{6})", PALETTE).group(1)
    assert f"#{default}" == _android_themes()["gelap"]["kitTextHint"].upper()


def test_tv_watched_episode_is_not_faded():
    """Alpha di atas token redup menurunkan kontras nomor episode di bawah 4,5:1."""
    source = (ROOT / "android/app/src/main/java/id/kitsunetv/app/DetailActivity.java").read_text(encoding="utf-8")
    body = source.split("void bindTvEpisodeState(", 1)[1].split("void bindPhoneEpisodeState(", 1)[0]
    assert "Palette.textMuted" in body
    assert "tvTitle.setAlpha" not in body


def test_web_placeholder_uses_faint_token():
    """Tanpa aturan ini petunjuk kolom memakai abu-abu bawaan browser (3,9:1 di mode gelap)."""
    assert re.search(r"^input::placeholder, textarea::placeholder \{ color: var\(--text-faint\); \}", CSS, re.M)
