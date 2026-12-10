"""Petunjuk pintasan: ⌘ hanya untuk Mac, Windows/Linux memakai Ctrl. Uji statis tanpa jaringan."""
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def _read(*p):
    with open(os.path.join(ROOT, *p), encoding="utf-8") as f:
        return f.read()


def test_hints_are_localized_for_non_mac():
    js = _read("frontend", "js", "app.js")
    assert "localizeShortcutHints" in js
    assert "/mac|iphone|ipad|ipod/i" in js
    assert 'replace(/⌘/g, "Ctrl+")' in js


def test_shortcut_handlers_accept_ctrl_as_well_as_meta():
    js = _read("frontend", "js", "app.js")
    for key in ('"k"', '"b"', '"t"'):
        assert f"(e.metaKey || e.ctrlKey) && " in js and key in js
    assert "(e.metaKey || e.ctrlKey) && e.key.toLowerCase() === \"t\"" in js


def test_no_hint_for_shortcuts_without_handlers():
    html = _read("frontend", "index.html")
    assert "⌘F" not in html and "⌘G" not in html
