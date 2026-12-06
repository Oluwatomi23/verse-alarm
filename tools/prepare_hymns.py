#!/usr/bin/env python3
"""
Prepares hymn recordings for the Verse Alarm app.

Put audio files (mp3, m4a, wav, ogg, aac, flac) in the `hymns/` folder, named after the hymn,
e.g. `hymns/Blessed Assurance.mp3`. This script:
  - converts each one to a small, evenly-loud mono MP3 in `hymns/ready/`
  - writes `hymns/hymns.json`, which the app downloads to pick a random hymn each morning
  - removes prepared files whose original was deleted

Needs ffmpeg (installed on GitHub's machines).
"""
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HYMNS = ROOT / "hymns"
READY = HYMNS / "ready"
AUDIO = {".mp3", ".m4a", ".wav", ".ogg", ".aac", ".flac", ".opus", ".wma"}


def slug(name):
    s = re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")
    return s or "hymn"


def title_from(path):
    t = path.stem
    t = re.sub(r"^\d+[\s._-]+", "", t)          # "01 - Amazing Grace" -> "Amazing Grace"
    t = re.sub(r"[_]+", " ", t)
    t = re.sub(r"\s*[\(\[].*?(official|lyric|audio|video|hd).*?[\)\]]", "", t, flags=re.I)
    return re.sub(r"\s+", " ", t).strip() or path.stem


def duration(path):
    try:
        out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration",
                              "-of", "default=nw=1:nk=1", str(path)], capture_output=True, text=True, check=True)
        return int(float(out.stdout.strip()))
    except Exception:
        return 0


def convert(src, dst):
    dst.parent.mkdir(parents=True, exist_ok=True)
    cmd = ["ffmpeg", "-y", "-v", "error", "-i", str(src), "-vn", "-map_metadata", "-1",
           "-af", "loudnorm=I=-16:TP=-1.5:LRA=11", "-ac", "1", "-ar", "44100",
           "-codec:a", "libmp3lame", "-b:a", "64k", str(dst)]
    subprocess.run(cmd, check=True)


def main():
    HYMNS.mkdir(exist_ok=True)
    sources = sorted(p for p in HYMNS.iterdir() if p.is_file() and p.suffix.lower() in AUDIO)
    if not sources:
        print("No hymn files in hymns/ yet.")
    entries, keep = [], set()
    used = set()
    for src in sources:
        title = title_from(src)
        s = slug(title)
        base = s
        n = 2
        while s in used:
            s = f"{base}-{n}"
            n += 1
        used.add(s)
        dst = READY / f"{s}.mp3"
        keep.add(dst.name)
        if not dst.exists() or dst.stat().st_mtime < src.stat().st_mtime:
            print(f"Preparing: {src.name} -> ready/{dst.name}")
            try:
                convert(src, dst)
            except subprocess.CalledProcessError as e:
                print(f"  could not convert {src.name}: {e}", file=sys.stderr)
                keep.discard(dst.name)
                continue
        entries.append({
            "id": s,
            "title": title,
            "file": f"ready/{dst.name}",
            "seconds": duration(dst),
            "kb": round(dst.stat().st_size / 1024),
        })
    if READY.exists():
        for old in READY.iterdir():
            if old.name not in keep:
                print(f"Removing old file: ready/{old.name}")
                old.unlink()
    (HYMNS / "hymns.json").write_text(json.dumps({"hymns": entries}, indent=1, ensure_ascii=False) + "\n")
    total = sum(e["kb"] for e in entries)
    print(f"{len(entries)} hymns ready ({total / 1024:.1f} MB in total).")


if __name__ == "__main__":
    main()
