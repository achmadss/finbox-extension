#!/usr/bin/env python3
"""Regenerate repo/index.json from the APKs in repo/apk/.

Each APK is named finbox-<module>-v<version>.apk (written by the
gradle plugin's copyReleaseApk task).

Icons are published alongside: the app reads an installed extension's icon out
of its APK, but the "available" list has no APK yet, so the largest mipmap of
each module is copied to repo/icon/<module>.png and linked from the index.

`--targets` prints the assembleRelease tasks worth running, which is how
publish.sh avoids rebuilding an extension that was not changed.
"""
import hashlib
import json
import pathlib
import re
import shutil
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
APK_DIR = ROOT / "repo" / "apk"
ICON_DIR = ROOT / "repo" / "icon"
INDEX = ROOT / "repo" / "index.json"
BASE_URL = "https://raw.githubusercontent.com/achmadss/finbox-extension/main/repo"

def sha256(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def publish_icon(module: str) -> str | None:
    """Copy extensions/<module>'s launcher icon into repo/icon/, return its URL."""
    src = ROOT / "extensions" / module / "src" / "main" / "res" / "mipmap-xxxhdpi" / "ic_launcher.png"
    if not src.exists():
        print(f"warning: {module} has no {src.relative_to(ROOT)}", file=sys.stderr)
        return None
    ICON_DIR.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(src, ICON_DIR / f"{module}.png")
    return f"{BASE_URL}/icon/{module}.png"


def declared() -> dict[str, tuple[str, str, str, int]]:
    """module -> (name, country, versionName, versionCode), read from the build files.

    The `finbox {}` block names the APK every extension should have in repo/apk,
    since the gradle plugin builds it as
    `finbox-<module>-<libVersion>.<versionCode>.apk`. That name is the whole of
    the up-to-date check: raising either makes that one file missing, which is
    what a rebuild means.

    libVersion is read per extension, not from gradle.properties: an extension
    that still works against an older API is not rebuilt just because a newer
    one exists, which is the entire point of pinning a version to a commit.
    """
    modules = {}
    for module in sorted((ROOT / "extensions").iterdir()):
        build_file = module / "build.gradle.kts"
        if not build_file.exists():
            continue
        build = build_file.read_text()
        version_code = re.search(r"versionCode\s*=\s*(\d+)", build)
        # The display name comes from the same block the APK is named after, so
        # a new extension is listed correctly without being registered here too.
        name = re.search(r'^\s*name\s*=\s*"([^"]+)"', build, re.M)
        # The app filters the browse list on this, and an entry without one is a
        # bug here rather than an old file to tolerate: the index is regenerated
        # on every publish, so there are no old entries.
        country = re.search(r'^\s*country\s*=\s*"([^"]+)"', build, re.M)
        lib_version = re.search(r'^\s*libVersion\s*=\s*"([^"]+)"', build, re.M)
        if not version_code:
            print(f"warning: {module.name} declares no versionCode", file=sys.stderr)
            continue
        if not country:
            sys.exit(f"{module.name} declares no country in its finbox {{}} block")
        if not lib_version:
            sys.exit(f"{module.name} declares no libVersion in its finbox {{}} block")
        version_name = f"{lib_version[1]}.{version_code[1]}"
        modules[module.name] = (
            name[1] if name else module.name.title(),
            country[1],
            version_name,
            int(version_code[1]),
        )
    return modules


def apk_of(module: str, version_name: str) -> pathlib.Path:
    return APK_DIR / f"finbox-{module}-{version_name}.apk"


def targets() -> int:
    """Print the assembleRelease task of every extension whose APK is missing.

    A published version is final: the index carries its sha256, and two builds
    of the same extension are not byte-identical, so rebuilding one already in
    repo/apk would hand the app a new hash for a version it has.
    """
    for module, (_, _, version_name, _) in sorted(declared().items()):
        if not apk_of(module, version_name).exists():
            print(f":extensions:{module}:assembleRelease")
    return 0


def main() -> int:
    modules = declared()
    if not modules:
        print("No extensions found in extensions/.", file=sys.stderr)
        return 1

    current = {apk_of(module, version) for module, (_, _, version, _) in modules.items()}
    missing = sorted(apk.name for apk in current if not apk.exists())
    if missing:
        print(f"No APK for {', '.join(missing)}. Build first: ./tools/publish.sh", file=sys.stderr)
        return 1

    # The modules say what is current, so anything else in repo/apk is a version
    # that has been superseded. Leaving one behind would publish the same
    # extension twice, and the app keys its lists by pkg.
    for apk in sorted(APK_DIR.glob("*.apk")):
        if apk not in current:
            print(f"Dropping superseded {apk.name}")
            apk.unlink()

    entries = []
    for module, (name, country, version_name, version_code) in sorted(modules.items()):
        apk = apk_of(module, version_name)
        entry = {
            "name": name,
            "pkg": f"dev.achmad.finbox.extension.{module}",
            "version_code": version_code,
            "version_name": version_name,
            "lib_version": version_name.rsplit(".", 1)[0],
            "country": country,
            "apk": f"{BASE_URL}/apk/{apk.name}",
            "sha256": sha256(apk),
        }
        icon = publish_icon(module)
        if icon:
            entry["icon"] = icon
        entries.append(entry)

    INDEX.parent.mkdir(parents=True, exist_ok=True)
    INDEX.write_text(json.dumps({"extensions": entries}, indent=2) + "\n")
    print(f"Wrote {len(entries)} entries to {INDEX}")
    return 0


if __name__ == "__main__":
    sys.exit(targets() if "--targets" in sys.argv else main())
