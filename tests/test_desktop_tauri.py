"""Uji statis untuk aplikasi desktop Tauri (desktop/). Tanpa jaringan, tanpa build."""
import json
import os
import re

import yaml

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TAURI = os.path.join(ROOT, "desktop", "src-tauri")


def _read(*p):
    with open(os.path.join(ROOT, *p), encoding="utf-8") as f:
        return f.read()


def test_tauri_version_matches_root_version():
    v = _read("VERSION").strip()
    conf = json.loads(_read("desktop", "src-tauri", "tauri.conf.json"))
    assert conf["version"] == v
    assert re.search(rf'(?m)^version\s*=\s*"{re.escape(v)}"', _read("desktop", "src-tauri", "Cargo.toml"))
    assert re.search(rf'name = "kitsunetv-desktop"\nversion = "{re.escape(v)}"', _read("desktop", "src-tauri", "Cargo.lock"))


def test_tauri_bundles_sidecar_and_icons():
    conf = json.loads(_read("desktop", "src-tauri", "tauri.conf.json"))
    assert conf["bundle"]["resources"] == ["backend"]
    assert {"nsis", "msi"} <= set(conf["bundle"]["targets"])
    for icon in conf["bundle"]["icon"]:
        assert os.path.isfile(os.path.join(TAURI, icon)), icon
    # Halaman KitsuneTV (http://127.0.0.1) tidak boleh dapat IPC: hanya jendela lokal.
    cap = json.loads(_read("desktop", "src-tauri", "capabilities", "default.json"))
    assert "remote" not in cap


def test_sidecar_builder_is_onedir_without_upx():
    src = _read("tools", "build_desktop_sidecar.py")
    assert '"--onedir"' in src and '"--noupx"' in src
    assert "--onefile" not in src.replace("bukan --onefile", "")


def test_backend_frontend_dir_override_keeps_android_parity():
    a = _read("backend", "main.py")
    b = _read("android", "app", "src", "main", "python", "backend", "main.py")
    assert 'os.getenv("KITSUNETV_FRONTEND_DIR")' in a and 'os.getenv("TATAP_FRONTEND_DIR")' in a
    assert a == b


def test_desktop_workflow_triggers_on_tags_and_android_workflow_intact():
    wf = yaml.safe_load(_read(".github", "workflows", "desktop.yml"))
    triggers = wf.get("on") or wf.get(True)
    assert triggers["push"]["tags"] == ["v*"]
    steps = wf["jobs"]["build-windows-installer"]["steps"]
    text = json.dumps(steps)
    assert "build_desktop_sidecar.py" in text and "tauri-apps/cli" in text
    assert "softprops/action-gh-release" in text

    android = yaml.safe_load(_read(".github", "workflows", "android.yml"))
    a_trig = android.get("on") or android.get(True)
    assert a_trig["push"]["tags"] == ["v*"]
    assert "build-apk" in android["jobs"]
