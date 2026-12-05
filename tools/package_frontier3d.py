#!/usr/bin/env python3
"""Build the self-contained Frontier 3D GeniOS .MDC package."""
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile
import sys
ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "games" / "frontier3d"
OUTPUT = ROOT / "dist" / "Frontier3D.MDC"
REQUIRED = ("manifest.txt", "index.html")
def main():
    for name in REQUIRED:
        path = SOURCE / name
        if not path.is_file() or path.stat().st_size == 0:
            raise SystemExit(f"Missing required game file: {path}")
    html = (SOURCE / "index.html").read_text(encoding="utf-8")
    if "getContext('webgl'" not in html or "requestAnimationFrame" not in html:
        raise SystemExit("WebGL renderer or game loop missing")
    if "https://" in html or "http://" in html:
        raise SystemExit("The game must not depend on remote assets")
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(OUTPUT, "w", ZIP_DEFLATED, compresslevel=8) as archive:
        for name in REQUIRED:
            archive.write(SOURCE / name, arcname=name)
    with ZipFile(OUTPUT) as archive:
        assert archive.testzip() is None
        assert set(archive.namelist()) == set(REQUIRED)
    print(f"Built {OUTPUT} ({OUTPUT.stat().st_size} bytes)")
    return 0
if __name__ == "__main__":
    sys.exit(main())
