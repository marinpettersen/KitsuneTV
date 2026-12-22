"""Penomoran ulang KitsuneTV mulai 0.1.0 setelah rilis lama 2.12.8 sampai 4.0.0."""
import asyncio
import os
import re
import sys

import httpx
import pytest

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if ROOT_DIR not in sys.path:
    sys.path.insert(0, ROOT_DIR)

LEGACY = ["2.12.8", "3.0.0", "3.1.0", "4.0.0"]


def read(*parts):
    with open(os.path.join(ROOT_DIR, *parts), "r", encoding="utf-8") as f:
        return f.read()


def test_version_code_installs_over_every_legacy_release():
    from tools.bump_version import calculate_version_code

    # APK lama memakai major*10000 + minor*100 + patch; draft 4.0.0 = 40000.
    assert calculate_version_code("0.1.0") == 100100
    assert calculate_version_code("0.1.0") > 40000
    assert calculate_version_code("0.1.1") > calculate_version_code("0.1.0")
    assert calculate_version_code("1.0.0") > calculate_version_code("0.99.99")


def test_gradle_uses_the_same_offset_as_bump_version():
    from tools.bump_version import VERSION_CODE_OFFSET

    gradle = read("android", "app", "build.gradle")
    assert f"return {VERSION_CODE_OFFSET} + major * 10000 + minor * 100 + patch" in gradle


def check_with_latest(monkeypatch, tier, latest, current="0.1.0"):
    """Jalankan /api/update/check dengan jawaban GitHub tiruan dari satu tier."""
    import backend.main as main

    async def fake_get(self, url, *args, **kwargs):
        url = str(url)
        if tier == "api" and "api.github.com" in url:
            return httpx.Response(200, json={"tag_name": f"v{latest}", "assets": []})
        if tier == "web" and url.endswith("/releases/latest") and "api.github.com" not in url:
            return httpx.Response(200, text="", request=httpx.Request("GET", url.replace("latest", f"tag/v{latest}")))
        if tier == "raw" and "raw.githubusercontent.com" in url and url.endswith("VERSION"):
            return httpx.Response(200, text=latest)
        return httpx.Response(404)

    async def no_cache(*args, **kwargs):
        return None

    monkeypatch.setattr(httpx.AsyncClient, "get", fake_get)
    monkeypatch.setattr(main, "set_browse_cache", no_cache)
    monkeypatch.setattr(main, "CURRENT_VERSION", current)
    return asyncio.run(main.check_update(force=True))["data"]


@pytest.mark.parametrize("tier", ["api", "web", "raw"])
@pytest.mark.parametrize("latest", LEGACY)
def test_legacy_release_is_never_offered_as_update(monkeypatch, tier, latest):
    data = check_with_latest(monkeypatch, tier, latest)
    assert data["latest_version"] == latest
    assert data["has_update"] is False


@pytest.mark.parametrize("tier", ["api", "web", "raw"])
def test_newer_release_is_still_offered(monkeypatch, tier):
    assert check_with_latest(monkeypatch, tier, "0.2.0")["has_update"] is True


def test_android_fallback_check_ignores_legacy_releases():
    java = read("android", "app", "src", "main", "java", "id", "kitsunetv", "app", "AppUpdateManager.java")
    literal = ", ".join(f'"{v}"' for v in LEGACY)
    assert f"Arrays.asList({literal})" in java
    assert "!LEGACY_VERSIONS.contains(latestVer) && compareSemVer(latestVer, installedVer) > 0" in java
