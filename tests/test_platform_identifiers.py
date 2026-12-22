"""Contract tests for active platform identifiers."""

from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def test_active_platform_identifiers():
    """Check current Android, web, desktop, and launcher identifiers."""
    gradle = (ROOT / "android/app/build.gradle").read_text(encoding="utf-8")
    assert "namespace 'id.kitsunetv.app'" in gradle
    assert "applicationId \"id.kitsunetv.app\"" in gradle
    java_dir = ROOT / "android/app/src/main/java/id/kitsunetv/app"
    assert (java_dir / "MainActivity.java").is_file()

    api_js = (ROOT / "frontend/js/api.js").read_text(encoding="utf-8")
    app_js = (ROOT / "frontend/js/app.js").read_text(encoding="utf-8")
    term_js = (ROOT / "frontend/js/term.js").read_text(encoding="utf-8")
    assert "window.KitsuneTV={" in api_js
    assert "window.KitsuneTVSfx" in app_js
    assert '"kitsunetv_watched_"' in app_js
    assert '"kitsunetv_sidebar_collapsed"' in app_js
    assert '"kitsunetv_recent"' in term_js

    config = (ROOT / "backend/config.py").read_text(encoding="utf-8")
    database = (ROOT / "backend/database/__init__.py").read_text(encoding="utf-8")
    for name in ("KITSUNETV_DATABASE_PATH", "KITSUNETV_CACHE_DIR", "KITSUNETV_SYNC_URL", "KITSUNETV_SYNC_KEY"):
        assert name in config
    assert "KITSUNETV_IS_TV" in database

    launcher = (ROOT / "launcher/main.go").read_text(encoding="utf-8")
    assert r"Local\KitsuneTVSingleInstance_v2" in launcher
    assert 'w.Bind("kitsunetv_set_fullscreen"' in launcher
    assert 'w.Bind("kitsunetv_set_pinned_mini"' in launcher

    apprun = (ROOT / "linux/AppRun").read_text(encoding="utf-8")
    assert "--class=KitsuneTV" in apprun
    assert "KITSUNETV_DATABASE_PATH" in apprun
    assert (ROOT / "launcher/winres/kitsunetv.manifest").is_file()

    manage = (ROOT / "manage.sh").read_text(encoding="utf-8")
    assert 'LOG_DIR="$STATE_HOME/kitsunetv"' in manage
    assert 'LOG="$LOG_DIR/kitsunetv.log"' in manage

    windows_builder = (ROOT / "tools/build_windows_portable.py").read_text(encoding="utf-8")
    linux_builder = (ROOT / "tools/build_linux_appimage.py").read_text(encoding="utf-8")
    assert '"kitsune-windows-x64-portable.zip"' in windows_builder
    assert '"Kitsune-x86_64.AppImage"' in linux_builder
