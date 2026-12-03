#!/usr/bin/env python3
"""Menyisipkan entri versi baru ke bagian ## Changelog di README.md.
Dipanggil dari GitHub Actions setelah build sukses:
    python3 scripts/update_readme.py v1.0.12 2026-12-03 "catatan rilis"
"""
import sys
from pathlib import Path

def main():
    if len(sys.argv) < 4:
        print("Usage: update_readme.py <version> <date> <notes>")
        sys.exit(1)

    version, date, notes = sys.argv[1], sys.argv[2], sys.argv[3]
    readme_path = Path(__file__).resolve().parent.parent / "README.md"
    content = readme_path.read_text(encoding="utf-8")

    marker = "## Changelog"
    entry = f"- **{version}** ({date}) — {notes}\n"

    if marker not in content:
        content = content.rstrip() + f"\n\n{marker}\n{entry}"
    else:
        before, after = content.split(marker, 1)
        after = after.lstrip("\n")
        # Entri terbaru ditaruh paling atas, tepat setelah heading "## Changelog"
        content = f"{before}{marker}\n{entry}{after}"

    readme_path.write_text(content, encoding="utf-8")
    print(f"README diperbarui untuk {version}")

if __name__ == "__main__":
    main()
