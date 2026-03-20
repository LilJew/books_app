from __future__ import annotations

import os
from pathlib import Path

from PIL import Image


def main() -> None:
    src = Path(
        r"C:\Users\Kirill\.cursor\projects\d-Code-books-app\assets\c__Users_Kirill_AppData_Roaming_Cursor_User_workspaceStorage_beb11e89d3d1b868055093a5036756ce_images_ChatGPT_Image_17____._2026__.__17_13_34-229673e5-083b-4a4d-b11f-6706f04b89d1.png"
    )
    res = Path(r"d:\Code\books_app\app\src\main\res")

    if not src.exists():
        raise SystemExit(f"Source icon not found: {src}")
    if not res.exists():
        raise SystemExit(f"res folder not found: {res}")

    img = Image.open(src).convert("RGBA")

    # Legacy launcher icon sizes (px)
    sizes: dict[str, int] = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }

    for folder, px in sizes.items():
        out_dir = res / folder
        out_dir.mkdir(parents=True, exist_ok=True)

        (img.resize((px, px), Image.LANCZOS)).save(out_dir / "ic_launcher.png", optimize=True)
        (img.resize((px, px), Image.LANCZOS)).save(out_dir / "ic_launcher_round.png", optimize=True)

    # Adaptive icon foreground bitmap (recommended: 432x432, nodpi)
    nodpi = res / "drawable-nodpi"
    nodpi.mkdir(parents=True, exist_ok=True)
    (img.resize((432, 432), Image.LANCZOS)).save(nodpi / "ic_launcher_foreground_bitmap.png", optimize=True)

    print("OK. Generated launcher icons in:")
    print(res)


if __name__ == "__main__":
    main()

