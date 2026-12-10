"""Contract tests for the Tatap-to-KitsuneTV identifier migration."""

import json
import os
from pathlib import Path
import re
import sqlite3
import subprocess
import sys

import pytest

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))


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
    assert 'LEGACY_LOG_DIR="$STATE_HOME/tatap"' in manage
    assert 'LOG_DIR="$STATE_HOME/kitsunetv"' in manage
    assert '[ ! -e "$LOG_DIR" ] && [ ! -L "$LOG_DIR" ] && [ -d "$LEGACY_LOG_DIR" ]' in manage
    assert 'if ! mv "$LEGACY_LOG_DIR" "$LOG_DIR"; then' in manage
    assert 'LOG_DIR="$LEGACY_LOG_DIR"' in manage
    assert 'LOG="$LOG_DIR/kitsunetv.log"' in manage

    windows_builder = (ROOT / "tools/build_windows_portable.py").read_text(encoding="utf-8")
    linux_builder = (ROOT / "tools/build_linux_appimage.py").read_text(encoding="utf-8")
    assert '"kitsune-windows-x64-portable.zip"' in windows_builder
    assert '"Kitsune-x86_64.AppImage"' in linux_builder


def _run_web_migration(initial_storage, *, fail_first_copy=False):
    index = (ROOT / "frontend/index.html").read_text(encoding="utf-8")
    match = re.search(r"<script>\s*(\(function\(\)\{.*?\}\)\(\);)\s*</script>", index, re.DOTALL)
    assert match, "One-time localStorage migration script was not found"

    runner = r"""
const fs = require('fs');
const data = new Map(Object.entries(JSON.parse(process.env.INITIAL_STORAGE)));
let failWrites = process.env.FAIL_FIRST_COPY === '1';
const marker = 'kitsunetv_storage_migrated_v1';
global.localStorage = {
  get length() { return data.size; },
  key(i) { return Array.from(data.keys())[i] ?? null; },
  getItem(k) { return data.has(k) ? data.get(k) : null; },
  setItem(k, v) {
    if (failWrites && k.startsWith('kitsunetv_') && k !== marker) return;
    data.set(k, String(v));
  },
  removeItem(k) { data.delete(k); }
};
global.document = { documentElement: { setAttribute() {} } };
const source = fs.readFileSync(0, 'utf8');
eval(source);
const afterFirst = Object.fromEntries(data);
if (process.env.RETRY_AFTER_FAILURE === '1') {
  failWrites = false;
  eval(source);
}
eval(source);
console.log(JSON.stringify({ afterFirst, final: Object.fromEntries(data) }));
"""
    env = os.environ.copy()
    env["INITIAL_STORAGE"] = json.dumps(initial_storage)
    env["FAIL_FIRST_COPY"] = "1" if fail_first_copy else "0"
    env["RETRY_AFTER_FAILURE"] = "1" if fail_first_copy else "0"
    result = subprocess.run(
        ["node", "-e", runner],
        input=match.group(1),
        text=True,
        capture_output=True,
        cwd=ROOT,
        env=env,
        check=False,
    )
    assert result.returncode == 0, result.stderr
    return json.loads(result.stdout)


def test_local_storage_migration_is_idempotent_and_preserves_destination():
    initial = {
        "tatap_theme": "light",
        "tatap_last_ep_naruto": "3",
        "kitsunetv_theme": "dark",
    }
    result = _run_web_migration(initial)
    assert result["final"]["kitsunetv_theme"] == "dark"
    assert result["final"]["kitsunetv_last_ep_naruto"] == "3"
    assert "tatap_theme" not in result["final"]
    assert "tatap_last_ep_naruto" not in result["final"]
    assert result["final"]["kitsunetv_storage_migrated_v1"] == "1"
    assert result["final"] == result["afterFirst"]


def test_local_storage_keeps_source_until_copy_succeeds():
    result = _run_web_migration({"tatap_theme": "light"}, fail_first_copy=True)
    assert result["afterFirst"]["tatap_theme"] == "light"
    assert "kitsunetv_theme" not in result["afterFirst"]
    assert "kitsunetv_storage_migrated_v1" not in result["afterFirst"]
    assert result["final"]["kitsunetv_theme"] == "light"
    assert "tatap_theme" not in result["final"]
    assert result["final"]["kitsunetv_storage_migrated_v1"] == "1"


def _xdg_migration_block():
    source = (ROOT / "linux/AppRun").read_text(encoding="utf-8")
    start = source.index("DATA_HOME=")
    end = source.index('export KITSUNETV_CACHE_DIR=', start)
    return source[start:end]


def test_xdg_migration_is_idempotent_and_does_not_replace_destination():
    block = _xdg_migration_block()
    assert 'LEGACY_DATA_DIR="${DATA_HOME}/tatap"' in block
    assert 'DATA_DIR="${DATA_HOME}/kitsunetv"' in block
    assert '[ ! -e "$DATA_DIR" ] && [ ! -L "$DATA_DIR" ] && [ -d "$LEGACY_DATA_DIR" ]' in block
    assert 'mv "$LEGACY_DATA_DIR" "$DATA_DIR"' in block


def test_xdg_migration_keeps_source_when_move_fails_and_cleans_only_by_move():
    block = _xdg_migration_block()
    assert 'if ! mv "$LEGACY_DATA_DIR" "$DATA_DIR"; then' in block
    assert 'keeping data at $LEGACY_DATA_DIR' in block
    # A failed move must keep using the legacy data, not a fresh empty directory.
    assert 'DATA_DIR="$LEGACY_DATA_DIR"' in block
    assert "rm " not in block


def _sqlite_preference_migration_sql():
    source = (ROOT / "backend/database/__init__.py").read_text(encoding="utf-8")
    copy = re.search(
        r'await db\.execute\("""(INSERT OR IGNORE INTO settings\(key, value\).*?)"""\)',
        source,
        re.DOTALL,
    )
    cleanup = re.search(r'await db\.execute\("(DELETE FROM settings WHERE key = \'tatap_translate\')"\)', source)
    assert copy and cleanup, "SQLite preference migration statements were not found"
    assert source.index(copy.group(0)) < source.index(cleanup.group(0))
    return copy.group(1), cleanup.group(1)


def _apply_sqlite_preference_migration(connection):
    copy_sql, cleanup_sql = _sqlite_preference_migration_sql()
    connection.execute(copy_sql)
    connection.execute(cleanup_sql)
    connection.commit()


def test_sqlite_translation_preference_migration_is_idempotent(tmp_path):
    db_path = tmp_path / "migration.db"
    with sqlite3.connect(db_path) as connection:
        connection.execute("CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT)")
        connection.execute("INSERT INTO settings(key, value) VALUES (?, ?)", ("tatap_translate", "1"))
        _apply_sqlite_preference_migration(connection)
        _apply_sqlite_preference_migration(connection)
        values = dict(connection.execute("SELECT key, value FROM settings"))
    assert values["kitsunetv_translate"] == "1"
    assert "tatap_translate" not in values


def test_sqlite_translation_migration_does_not_overwrite_destination(tmp_path):
    db_path = tmp_path / "migration-existing-target.db"
    with sqlite3.connect(db_path) as connection:
        connection.execute("CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT)")
        connection.executemany(
            "INSERT INTO settings(key, value) VALUES (?, ?)",
            [("tatap_translate", "1"), ("kitsunetv_translate", "0")],
        )
        _apply_sqlite_preference_migration(connection)
        values = dict(connection.execute("SELECT key, value FROM settings"))
    assert values["kitsunetv_translate"] == "0"
    assert "tatap_translate" not in values


def test_sqlite_keeps_legacy_preference_when_copy_fails(tmp_path):
    db_path = tmp_path / "migration-failed-copy.db"
    with sqlite3.connect(db_path) as connection:
        connection.execute("CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT)")
        connection.execute("INSERT INTO settings(key, value) VALUES (?, ?)", ("tatap_translate", "1"))
        connection.execute("""
            CREATE TRIGGER fail_kitsunetv_copy BEFORE INSERT ON settings
            WHEN NEW.key = 'kitsunetv_translate'
            BEGIN SELECT RAISE(ABORT, 'copy failed'); END
        """)
        copy_sql, cleanup_sql = _sqlite_preference_migration_sql()
        with pytest.raises(sqlite3.IntegrityError, match="copy failed"):
            connection.execute(copy_sql)
            connection.execute(cleanup_sql)
        values = dict(connection.execute("SELECT key, value FROM settings"))
    assert values["tatap_translate"] == "1"
    assert "kitsunetv_translate" not in values


def test_android_preferences_migrate_idempotently_and_clean_up_after_commit():
    source = (ROOT / "android/app/src/main/java/id/kitsunetv/app/KitsuneTVApplication.java").read_text(encoding="utf-8")
    assert 'LEGACY_PLAYER_PREFS = "tatap_player_prefs"' in source
    assert 'LEGACY_HISTORY_PREFS = "tatap_history"' in source
    assert 'migratePreferences(LEGACY_PLAYER_PREFS, "kitsunetv_player_prefs")' in source
    assert 'migratePreferences(LEGACY_HISTORY_PREFS, "kitsunetv_history")' in source
    assert "if (sharedPrefsFile(newName).exists()) return;" in source
    # Hidden SDK API breaks the release compile.
    assert "getSharedPreferencesPath" not in source
    assert "if (editor.commit()) deleteSharedPreferences(oldName);" in source
    assert source.index("if (editor.commit()) deleteSharedPreferences(oldName);") > source.index("for (Map.Entry<String, ?> entry")
