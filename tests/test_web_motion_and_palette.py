"""Setelan "kurangi gerakan" harus menghapus gerakan pada semua animasi masuk."""
import re
from pathlib import Path

CSS = (Path(__file__).resolve().parent.parent / "frontend/css/style.css").read_text(encoding="utf-8")
MARK = "/* Kurangi gerakan (setelan OS)"


def test_moving_keyframes_have_reduced_variant():
    base, reduced = CSS.split(MARK)
    for name, body in re.findall(r"@keyframes (\w+)\s*\{((?:[^{}]*\{[^{}]*\})+)\s*\}", base):
        # spin = indikator memuat, hanya diperlambat
        if "transform" in body and name != "spin" and re.search(rf"animation:\s*{name}\b", base):
            assert f"@keyframes {name}{{" in reduced, name
    assert "transform" not in reduced


def test_command_palette_opens_without_animation():
    card = CSS.split(".spotlight-card {", 1)[1].split("}", 1)[0]
    assert "animation" not in card


def test_ctrl_k_has_one_toggle_handler():
    js = Path(__file__).resolve().parent.parent / "frontend/js"
    app = (js / "app.js").read_text(encoding="utf-8")
    term = (js / "term.js").read_text(encoding="utf-8")
    assert app.count("else openSpotlight();") == 1
    assert "else App.openSpotlight();" not in term
