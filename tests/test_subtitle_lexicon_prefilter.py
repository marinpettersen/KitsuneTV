"""Penyaring kata kunci kamus subtitle tidak boleh mengubah hasil dibanding menjalankan semua aturan."""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "backend"))

from api import translate as t

SAMPLES = [
    "Awak semua tengok tu, kerana dia orang tak guna.",
    "AKU BERMAIN GAME MEMUASKAN.\nPuaskan!",
    "Di atas tubuh matiku, Yang Mulia. Saya tidak tahu apa yang Anda bicarakan.",
    # IGNORECASE juga mencocokkan huruf non-ASCII ini dengan i dan s
    "K\u0130ta \u017fahaja, \u0131alah kerana bimbang.",
    "Turnamen badai senjata daring, teknologi penyelaman penuh, ledakan otak.",
]


def _unfiltered(text, rules):
    for rx, repl, _ in rules:
        text = rx.sub(lambda m, r=repl: t._replace_match(m, r), text)
    return text


def test_prefilter_same_output_as_running_every_rule():
    for rules in (t._COMPILED_UNIVERSAL, t._COMPILED_CASUAL, t._COMPILED_AIGTX_SMOOTH):
        for text in SAMPLES + ["\n".join(SAMPLES)]:
            assert t._apply_rules(text, rules) == _unfiltered(text, rules)


def test_every_rule_has_keywords():
    # Aturan tanpa kata kunci selalu dijalankan dan memperlambat setiap subtitle
    for rules in (t._COMPILED_UNIVERSAL, t._COMPILED_CASUAL, t._COMPILED_AIGTX_SMOOTH):
        assert [rx.pattern for rx, _, literals in rules if not literals] == []
