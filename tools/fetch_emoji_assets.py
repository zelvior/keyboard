#!/usr/bin/env python3
"""Bundle emoji assets so the picker can render the newest emojis on any
Android version, including Android 8 (API 26) and older.

Downloads (stdlib only, no pip installs needed):
  1. Twemoji 72x72 PNGs  -> app/src/main/assets/emoji/<codepoint-hex>.png
     e.g. assets/emoji/1f600.png, assets/emoji/1f468-200d-1f4bb.png
  2. Noto Color Emoji font -> app/src/main/assets/fonts/NotoColorEmoji.ttf

The picker prefers the bundled Noto font, then the PNGs, then the
system font.
Inserted text is always standard Unicode, so receiving apps render it
with their own emoji engine.

Licences: Twemoji graphics are CC-BY 4.0 (copied alongside as
LICENSE-GRAPHICS); Noto Color Emoji is OFL-1.1 (see NOTO-EMOJI-LICENSE.txt).

Usage:
    python3 tools/fetch_emoji_assets.py [--skip-font] [--skip-images] [--clean]
"""

from __future__ import annotations

import argparse
import io
import re
import shutil
import sys
import tempfile
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
EMOJI_DIR = ROOT / "app/src/main/assets/emoji"
FONT_DIR = ROOT / "app/src/main/assets/fonts"
FONT_PATH = FONT_DIR / "NotoColorEmoji.ttf"
# Deliberately legacy-looking: Google Fonts serves woff2 to modern
# browser agents, but a plain truetype file to legacy/unknown ones.
USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64)"


def download(url: str, user_agent: str = USER_AGENT) -> bytes:
    request = urllib.request.Request(
        url, headers={"User-Agent": user_agent}
    )
    with urllib.request.urlopen(request, timeout=120) as response:
        return response.read()


def fetch_twemoji() -> int:
    archive = None
    last_error: Exception | None = None
    for branch in ("master", "main"):
        url = f"https://codeload.github.com/twitter/twemoji/zip/refs/heads/{branch}"
        try:
            print(f"Downloading Twemoji archive ({branch}) ...")
            archive = zipfile.ZipFile(io.BytesIO(download(url)))
            break
        except Exception as error:  # noqa: BLE001 - try the next branch
            last_error = error
    if archive is None:
        print(f"WARNING: could not download Twemoji: {last_error}", file=sys.stderr)
        return 0

    EMOJI_DIR.mkdir(parents=True, exist_ok=True)
    count = 0
    total_bytes = 0
    for name in archive.namelist():
        if "/72x72/" in name and name.endswith(".png"):
            data = archive.read(name)
            target = EMOJI_DIR / Path(name).name
            target.write_bytes(data)
            count += 1
            total_bytes += len(data)
        elif name.endswith("LICENSE-GRAPHICS"):
            (EMOJI_DIR / "LICENSE-GRAPHICS").write_bytes(archive.read(name))
    print(f"Twemoji: {count} PNGs ({total_bytes / 1_000_000:.1f} MB) -> {EMOJI_DIR}")
    return count


NOTO_REPO_TTF = (
    "https://raw.githubusercontent.com/googlefonts/noto-emoji/"
    "main/2D/fonts/NotoColorEmoji.ttf"
)


def _is_sfnt(data: bytes) -> bool:
    return data[:4] in (b"\x00\x01\x00\x00", b"OTTO", b"true")


def fetch_noto_font() -> bool:
    # Primary source: the Noto Color Emoji TTF maintained in the
    # googlefonts/noto-emoji repo (always the newest emoji set, a single
    # ~10 MB CBDT font). Fall back to Google Fonts below.
    try:
        print("Downloading Noto Color Emoji font (noto-emoji repo) ...")
        candidate = download(NOTO_REPO_TTF)
        if _is_sfnt(candidate):
            FONT_DIR.mkdir(parents=True, exist_ok=True)
            FONT_PATH.write_bytes(candidate)
            print(
                f"Noto Color Emoji: {len(candidate) / 1_000_000:.1f} MB "
                f"-> {FONT_PATH}"
            )
            _write_font_license()
            return True
        print("WARNING: repo font is not TTF; falling back", file=sys.stderr)
    except Exception as error:  # noqa: BLE001
        print(
            f"WARNING: could not download repo font ({error}); "
            "falling back to Google Fonts",
            file=sys.stderr,
        )

    # Google Fonts serves woff2 subsets to modern browser UAs and a single
    # TTF to old/no UAs. Android needs the TTF (sfnt) flavour, so ask with
    # legacy user agents and only accept a real .ttf URL.
    css_url = (
        "https://fonts.googleapis.com/css2?"
        "family=Noto+Color+Emoji&display=swap"
    )
    legacy_agents = (
        "",
        "Mozilla/5.0 (X11; U; Linux i686; en-US; rv:1.9.1.6) "
        "Gecko/20091201 Firefox/3.5.6",
    )
    data = None
    try:
        for agent in legacy_agents:
            css = download(css_url, agent).decode("utf-8", "replace")
            match = re.search(r"url\((https://[^)]+\.ttf)\)", css)
            if not match:
                continue
            print("Downloading Noto Color Emoji font ...")
            candidate = download(match.group(1), agent)
            # Reject woff2 ("wOF2") or anything that is not an sfnt font.
            if candidate[:4] in (b"\x00\x01\x00\x00", b"OTTO", b"true"):
                data = candidate
                break
            print("WARNING: downloaded font is not TTF; trying again",
                  file=sys.stderr)
    except Exception as error:  # noqa: BLE001
        print(f"WARNING: could not download Noto Color Emoji: {error}", file=sys.stderr)
        return False
    if data is None:
        print("WARNING: no TTF font URL found in Google Fonts CSS",
              file=sys.stderr)
        return False

    FONT_DIR.mkdir(parents=True, exist_ok=True)
    FONT_PATH.write_bytes(data)
    print(f"Noto Color Emoji: {len(data) / 1_000_000:.1f} MB -> {FONT_PATH}")
    _write_font_license()
    return True


def _write_font_license() -> None:

    # Best effort: fetch the OFL licence text to ship next to the font.
    licence = None
    for url in (
        "https://raw.githubusercontent.com/google/fonts/main/ofl/"
        "notocoloremoji/OFL.txt",
        "https://openfontlicense.org/open-font-license-official-text.txt",
    ):
        try:
            licence = download(url)
            break
        except Exception:  # noqa: BLE001
            continue
    if licence:
        (FONT_DIR / "NOTO-EMOJI-LICENSE.txt").write_bytes(licence)
    return True


def clean() -> None:
    for path in (EMOJI_DIR, FONT_DIR):
        if path.exists():
            for child in path.iterdir():
                if child.name != ".gitkeep":
                    child.unlink()
    print("Cleaned generated emoji assets")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--skip-font", action="store_true")
    parser.add_argument("--skip-images", action="store_true")
    parser.add_argument("--clean", action="store_true")
    args = parser.parse_args()

    if args.clean:
        clean()
        return 0

    ok = True
    if not args.skip_images:
        ok = fetch_twemoji() > 0 and ok
    if not args.skip_font:
        ok = fetch_noto_font() and ok
    if not ok:
        print(
            "WARNING: some emoji assets could not be fetched; the build "
            "will continue with fallbacks.",
            file=sys.stderr,
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
