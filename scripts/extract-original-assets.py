#!/usr/bin/env python3
"""Extract original v1.8.1 PDF.js, fonts, and HTML files from the user's APK.
No reverse-engineering dependency or Android SDK required.
Usage: python scripts/extract-original-assets.py /path/to/Medprep-1.8.1.apk
"""
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / "app" / "src" / "main" / "assets"
ALLOWED = {"index.html", "pdf.min.js", "pdf.worker.min.js"}

def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: python scripts/extract-original-assets.py PATH_TO_ORIGINAL_APK")
    with zipfile.ZipFile(sys.argv[1]) as apk:
        names = [name for name in apk.namelist()
                 if name.startswith("assets/") and (
                     name[7:] in ALLOWED or name[7:].startswith("fonts/"))]
        if not {"assets/index.html", "assets/pdf.min.js", "assets/pdf.worker.min.js"} <= set(names):
            raise SystemExit("This APK is missing Medprep's expected HTML or PDF.js assets.")
        for name in names:
            relative = Path(name).relative_to("assets")
            if ".." in relative.parts or relative.is_absolute():
                raise SystemExit("Unsafe asset name")
            output = TARGET / relative
            output.parent.mkdir(parents=True, exist_ok=True)
            output.write_bytes(apk.read(name))
            print("Extracted", relative)
    print("Done. Gradle will package these resources offline.")

if __name__ == "__main__":
    main()
