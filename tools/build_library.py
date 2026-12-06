#!/usr/bin/env python3
"""
Builds the explanation library that the Verse Alarm app downloads.

For every chapter of the Bible (in the order set in plans.json) it asks Google
Gemini (free tier) to write, for each verse:
  - Context, Meaning, Impact today, Prayer
  - 0-2 theme tags (faith, love, peace, ...)

Output (committed to the repo and served free by GitHub / jsDelivr):
  library/explanations/<BOOK>/<chapter>.json   {"16": {"c":..,"m":..,"i":..,"p":..,"t":["love"]}, ...}
  library/themes.json                           {"love": [verse indexes...], ...}
  library/status.json                           progress, list of finished chapters

It's safe to run again and again: finished chapters are skipped. When the free
daily quota runs out it stops, and the next scheduled run carries on.

Env: GEMINI_API_KEY (required), MAX_MINUTES (default 100)
Usage: python tools/build_library.py [--limit-chapters N]
"""
import argparse
import json
import subprocess
import os
import random
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"
LIB = ROOT / "library"
EXPL = LIB / "explanations"
API = "https://generativelanguage.googleapis.com/v1beta"
CHUNK = 20  # verses per request
FALLBACK_MODELS = ["gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-lite-latest",
                   "gemini-3.8-flash", "gemini-flash-latest", "gemini-2.5-flash-lite", "gemini-2.5-flash"]


# ----------------------------------------------------------------------------- Bible data
def load_bible():
    books, verses = [], []
    for line in (ASSETS / "books.txt").read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        usfm, name, counts = line.split("|")
        books.append({"usfm": usfm, "name": name, "counts": [int(c) for c in counts.split(",")]})
    texts = (ASSETS / "kjv.txt").read_text(encoding="utf-8").split("\n")
    i = 0
    for b in books:
        b["start"] = i
        for ch, n in enumerate(b["counts"], start=1):
            for v in range(1, n + 1):
                verses.append((b["usfm"], ch, v, texts[i]))
                i += 1
    assert i == 31102, i
    return books, verses


def chapter_order(books):
    plans = json.loads((ASSETS / "plans.json").read_text())
    by_id = {s["id"]: s for s in plans["sections"]}
    by_usfm = {b["usfm"]: b for b in books}
    order = []
    for sid in plans["generation_order"]:
        for usfm in by_id[sid]["books"]:
            b = by_usfm[usfm]
            for ch in range(1, len(b["counts"]) + 1):
                order.append((b, ch))
    return order, [t["id"] for t in plans["themes"]]


# ----------------------------------------------------------------------------- Gemini
class QuotaExhausted(Exception):
    pass


class Gemini:
    def __init__(self, key):
        self.key = key
        self.models = self._list_models()
        self.dead = set()
        self.last_call = 0.0
        self.min_gap = 4.5  # seconds between calls (free tier allows ~15 per minute on lite models)
        print("Models to try:", ", ".join(self.models))

    def _req(self, method, path, body=None, timeout=180):
        data = json.dumps(body).encode() if body is not None else None
        req = urllib.request.Request(API + path, data=data, method=method, headers={
            "x-goog-api-key": self.key, "content-type": "application/json"})
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return json.loads(r.read().decode())

    def _list_models(self):
        lite, flash = [], []
        try:
            res = self._req("GET", "/models?pageSize=1000")
            for m in res.get("models", []):
                name = m.get("name", "").replace("models/", "")
                if "generateContent" not in m.get("supportedGenerationMethods", []):
                    continue
                if not name.startswith("gemini-") or "flash" not in name:
                    continue
                if re.search(r"(preview|exp|tts|image|live|audio|embedding|thinking|8b|-\d{3}$)", name):
                    continue
                (lite if "lite" in name else flash).append(name)
        except Exception as e:
            print("[warn] could not list models:", e)
        lite.sort(reverse=True)
        flash.sort(reverse=True)
        out = lite + flash
        for m in FALLBACK_MODELS:
            if m not in out:
                out.append(m)
        return out

    def generate(self, prompt, schema):
        for model in self.models:
            if model in self.dead:
                continue
            for attempt in range(4):
                wait = self.min_gap - (time.time() - self.last_call)
                if wait > 0:
                    time.sleep(wait)
                self.last_call = time.time()
                try:
                    res = self._req("POST", f"/models/{model}:generateContent", {
                        "contents": [{"role": "user", "parts": [{"text": prompt}]}],
                        "generationConfig": {
                            "temperature": 0.7,
                            "maxOutputTokens": 16000,
                            "responseMimeType": "application/json",
                            "responseSchema": schema,
                        },
                    })
                    parts = res["candidates"][0]["content"]["parts"]
                    text = "".join(p.get("text", "") for p in parts if not p.get("thought"))
                    return json.loads(text)
                except urllib.error.HTTPError as e:
                    body = e.read().decode(errors="replace")
                    if e.code == 429:
                        if "PerDay" in body or "per day" in body.lower():
                            print(f"  {model}: daily free quota used up")
                            self.dead.add(model)
                            break
                        delay = 60
                        m = re.search(r'"retryDelay":\s*"(\d+)', body)
                        if m:
                            delay = int(m.group(1)) + 2
                        print(f"  {model}: rate limited, waiting {delay}s")
                        time.sleep(delay)
                        continue
                    if e.code in (400, 404) and ("not found" in body.lower() or "not supported" in body.lower()):
                        print(f"  {model}: not available ({e.code})")
                        self.dead.add(model)
                        break
                    if e.code in (401, 403) or "API_KEY_INVALID" in body:
                        sys.exit(f"Gemini rejected the API key ({e.code}): {body[:300]}")
                    print(f"  {model}: HTTP {e.code}: {body[:200]}")
                    time.sleep(10 * (attempt + 1))
                except (KeyError, IndexError, json.JSONDecodeError) as e:
                    print(f"  {model}: unusable reply ({e}), retrying")
                    time.sleep(5)
                except Exception as e:
                    print(f"  {model}: {e}, retrying")
                    time.sleep(10 * (attempt + 1))
        raise QuotaExhausted("all models are out of free quota for today")


# ----------------------------------------------------------------------------- Prompt
def schema_for(theme_ids):
    return {
        "type": "ARRAY",
        "items": {
            "type": "OBJECT",
            "properties": {
                "verse": {"type": "INTEGER"},
                "context": {"type": "STRING"},
                "meaning": {"type": "STRING"},
                "impact": {"type": "STRING"},
                "prayer": {"type": "STRING"},
                "themes": {"type": "ARRAY", "items": {"type": "STRING", "enum": theme_ids}},
            },
            "required": ["verse", "context", "meaning", "impact", "prayer", "themes"],
        },
    }


def build_prompt(book, ch, chapter_lines, targets, theme_ids):
    chapter_text = "\n".join(f"{n}. {t}" for n, t in chapter_lines)
    return f"""You are writing short morning devotionals for a Bible alarm-clock app. Each one is read aloud
by text-to-speech to a Christian waking up, and shown on screen.

Here is {book} chapter {ch} (King James Version), for context:
{chapter_text}

For EACH of these verses: {", ".join(str(v) for v in targets)}
write:
- context: 1-2 sentences on where the verse sits and what is happening around it.
- meaning: 1-2 sentences on what the verse is saying.
- impact: 1-2 sentences on how this word can shape the listener's life, choices or faith today. Concrete and practical.
- prayer: one sentence prayer in response, addressed to God.
- themes: 0 to 2 of these tags, ONLY if the verse is clearly and directly about that theme
  (most narrative, genealogy and law verses get none): {", ".join(theme_ids)}.

Rules: about 90 words per verse in total. Warm, faithful to the text, not preachy. If a verse is a genealogy,
list, law detail or similar, still draw out an honest, meaningful lesson without exaggerating. Plain sentences
only: no markdown, no emojis, no abbreviations like "v." or "cf.", and don't start with the verse number.
Return one object per requested verse."""


# ----------------------------------------------------------------------------- Library files
def chapter_path(usfm, ch):
    return EXPL / usfm / f"{ch}.json"


def rebuild_indexes(books, theme_ids):
    themes = {t: [] for t in theme_ids}
    done, verses_done = [], 0
    for b in books:
        for ch in range(1, len(b["counts"]) + 1):
            p = chapter_path(b["usfm"], ch)
            if not p.exists():
                continue
            data = json.loads(p.read_text(encoding="utf-8"))
            if len(data) < b["counts"][ch - 1]:
                continue  # partial chapter
            done.append(f"{b['usfm']}.{ch}")
            verses_done += len(data)
            base = b["start"] + sum(b["counts"][:ch - 1])
            for vs, entry in data.items():
                for t in entry.get("t", []):
                    if t in themes:
                        themes[t].append(base + int(vs) - 1)
    for t in themes:
        themes[t].sort()
    (LIB / "themes.json").write_text(json.dumps(themes, separators=(",", ":")))
    status = {
        "updated": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "verses_done": verses_done,
        "verses_total": 31102,
        "chapters_done": len(done),
        "chapters_total": sum(len(b["counts"]) for b in books),
        "chapters": done,
    }
    (LIB / "status.json").write_text(json.dumps(status, separators=(",", ":")))
    return status


def checkpoint(books, theme_ids):
    """Saves progress to the repository part-way through a run, so nothing is lost if the run stops."""
    status = rebuild_indexes(books, theme_ids)
    if os.environ.get("GIT_CHECKPOINT") != "1":
        return
    try:
        subprocess.run(["git", "add", "library"], cwd=ROOT, check=True)
        if subprocess.run(["git", "diff", "--cached", "--quiet"], cwd=ROOT).returncode == 0:
            return
        msg = f"Library: {status['verses_done']:,} of {status['verses_total']:,} verses"
        subprocess.run(["git", "commit", "-q", "-m", msg], cwd=ROOT, check=True)
        subprocess.run(["git", "pull", "-q", "--rebase"], cwd=ROOT, check=True)
        subprocess.run(["git", "push", "-q"], cwd=ROOT, check=True)
        print("  saved progress:", msg)
    except Exception as e:
        print("  [warn] could not save progress yet:", e)


def clean(s):
    s = re.sub(r"[*#_`]", "", str(s or "")).strip()
    return re.sub(r"\s+", " ", s)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--limit-chapters", type=int, default=0)
    args = ap.parse_args()
    key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not key:
        sys.exit("Set the GEMINI_API_KEY secret in the repository settings.")
    deadline = time.time() + float(os.environ.get("MAX_MINUTES", "100")) * 60

    books, verses = load_bible()
    order, theme_ids = chapter_order(books)
    schema = schema_for(theme_ids)
    gem = Gemini(key)
    done_now = 0
    last_save = time.time()

    try:
        for b, ch in order:
            if time.time() > deadline:
                print("Time limit reached; the next run will continue.")
                break
            if args.limit_chapters and done_now >= args.limit_chapters:
                break
            n = b["counts"][ch - 1]
            path = chapter_path(b["usfm"], ch)
            data = json.loads(path.read_text(encoding="utf-8")) if path.exists() else {}
            missing = [v for v in range(1, n + 1) if str(v) not in data]
            if not missing:
                continue
            base = b["start"] + sum(b["counts"][:ch - 1])
            lines = [(v, verses[base + v - 1][3]) for v in range(1, n + 1)]
            print(f"{b['name']} {ch}: {len(missing)} verses")
            for i in range(0, len(missing), CHUNK):
                targets = missing[i:i + CHUNK]
                for attempt in range(3):
                    items = gem.generate(build_prompt(b["name"], ch, lines, targets, theme_ids), schema)
                    got = 0
                    for it in items if isinstance(items, list) else []:
                        try:
                            v = int(it["verse"])
                        except (KeyError, TypeError, ValueError):
                            continue
                        if v not in targets or str(v) in data:
                            continue
                        entry = {"c": clean(it.get("context")), "m": clean(it.get("meaning")),
                                 "i": clean(it.get("impact")), "p": clean(it.get("prayer")),
                                 "t": [t for t in (it.get("themes") or []) if t in theme_ids][:2]}
                        if entry["c"] and entry["m"] and entry["i"] and entry["p"]:
                            data[str(v)] = entry
                            got += 1
                    targets = [v for v in targets if str(v) not in data]
                    if not targets:
                        break
                    print(f"  {len(targets)} verses missing from the reply, asking again")
                path.parent.mkdir(parents=True, exist_ok=True)
                ordered = {k: data[k] for k in sorted(data, key=int)}
                path.write_text(json.dumps(ordered, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
            if len(data) >= n:
                done_now += 1
            if time.time() - last_save > 10 * 60:  # save every 10 minutes
                checkpoint(books, theme_ids)
                last_save = time.time()
    except QuotaExhausted as e:
        print(f"Stopping: {e}. The next scheduled run will carry on.")
    finally:
        status = rebuild_indexes(books, theme_ids)
        pct = status["verses_done"] / status["verses_total"] * 100
        print(f"Library: {status['chapters_done']}/{status['chapters_total']} chapters, "
              f"{status['verses_done']:,} verses ({pct:.1f}%). Finished {done_now} chapters this run.")


if __name__ == "__main__":
    main()
