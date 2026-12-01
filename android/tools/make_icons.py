#!/usr/bin/env python3
"""Build Android launcher icons from the desktop aurorawhisper.ico.

Writes legacy mipmap PNGs plus adaptive-icon foreground layers at every
density. Run from anywhere, e.g.:  python3 -I android/tools/make_icons.py
"""

from __future__ import annotations

import site
import sys
from pathlib import Path

try:
    from PIL import Image
except ImportError:  # python3 -I drops the user site-packages directory
    sys.path.append(site.getusersitepackages())
    from PIL import Image

ANDROID_DIR = Path(__file__).resolve().parent.parent
REPO_DIR = ANDROID_DIR.parent
RES_DIR = ANDROID_DIR / "app" / "src" / "main" / "res"
SOURCE_ICO = REPO_DIR / "aurorawhisper.ico"

DENSITY_FACTORS = {
    "mdpi": 1.0,
    "hdpi": 1.5,
    "xhdpi": 2.0,
    "xxhdpi": 3.0,
    "xxxhdpi": 4.0,
}
LEGACY_SIZE_DP = 48
ADAPTIVE_SIZE_DP = 108
SAFE_FRACTION = 0.66


def load_master() -> Image.Image:
    image = Image.open(SOURCE_ICO)
    if hasattr(image, "ico"):
        sizes = image.ico.sizes()
        if sizes:
            largest = max(sizes, key=lambda size: size[0] * size[1])
            image = image.ico.getimage(largest)
    return image.convert("RGBA")


def main() -> None:
    if not SOURCE_ICO.is_file():
        raise SystemExit(f"source icon not found: {SOURCE_ICO}")

    master = load_master()
    print(f"source: {SOURCE_ICO} ({master.width}x{master.height})")

    for density, factor in DENSITY_FACTORS.items():
        legacy_px = round(LEGACY_SIZE_DP * factor)
        legacy = master.resize((legacy_px, legacy_px), Image.Resampling.LANCZOS)
        mipmap_dir = RES_DIR / f"mipmap-{density}"
        mipmap_dir.mkdir(parents=True, exist_ok=True)
        legacy.save(mipmap_dir / "ic_launcher.png")
        legacy.save(mipmap_dir / "ic_launcher_round.png")

        canvas_px = round(ADAPTIVE_SIZE_DP * factor)
        inner_px = round(canvas_px * SAFE_FRACTION)
        foreground = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
        scaled = master.resize((inner_px, inner_px), Image.Resampling.LANCZOS)
        offset = (canvas_px - inner_px) // 2
        foreground.paste(scaled, (offset, offset), scaled)
        drawable_dir = RES_DIR / f"drawable-{density}"
        drawable_dir.mkdir(parents=True, exist_ok=True)
        foreground.save(drawable_dir / "ic_launcher_foreground.png")

        print(
            f"{density}: legacy {legacy_px}px, adaptive foreground "
            f"{canvas_px}px (icon {inner_px}px)"
        )

    anydpi_dir = RES_DIR / "mipmap-anydpi-v26"
    anydpi_dir.mkdir(parents=True, exist_ok=True)
    adaptive_xml = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
"""
    (anydpi_dir / "ic_launcher.xml").write_text(adaptive_xml, encoding="utf-8")
    (anydpi_dir / "ic_launcher_round.xml").write_text(adaptive_xml, encoding="utf-8")
    print(f"adaptive icons: {anydpi_dir}")

    # Plain PNG logo for Compose's painterResource, which cannot load the adaptive
    # mipmap XML above (doing so crashes the setup screen on launch).
    logo_dir = RES_DIR / "drawable-nodpi"
    logo_dir.mkdir(parents=True, exist_ok=True)
    master.resize((192, 192), Image.Resampling.LANCZOS).save(logo_dir / "aurorawhisper_logo.png")
    print(f"setup-screen logo: {logo_dir / 'aurorawhisper_logo.png'}")


if __name__ == "__main__":
    main()
