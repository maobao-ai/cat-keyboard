#!/usr/bin/env python3
"""Builds app/src/main/assets/zhuyin_dict.bin from McBopomofo's compiled language model.

The lexicon is Traditional Chinese with toned Zhuyin readings and log10 unigram
probabilities, from https://github.com/openvanilla/McBopomofo (MIT License).

    git clone https://github.com/openvanilla/McBopomofo
    git -C McBopomofo checkout 1a76b1976c68812dc641aa1d414138fc537f29d7
    make -C McBopomofo/Source/Data data.txt
    python3 tools/build_zhuyin_dict.py McBopomofo/Source/Data/data.txt

File format (little endian), read by ZhuyinDictionary.kt:
    "CATZ", u16 version, u16 syllableCount, u32 entryCount, u32 syllableTotal, u32 charTotal
    syllables:  u8 length, then that many u16 Zhuyin symbols (tone mark last, none = first tone)
    entries:    u8[entryCount] syllables per entry, u8[entryCount] UTF-16 units per entry,
                u16[entryCount] cost (-1000 * log10 probability),
                u16[syllableTotal] syllable ids, u16[charTotal] UTF-16 text
Entries are sorted by (first symbol of each syllable, cost), so all words that match
an abbreviation such as ㄋㄏ are one contiguous, best-first run.
"""
import argparse
import re
import struct
import sys
from pathlib import Path

MAX_SYLLABLES = 6
READING = re.compile(r"^[ㄅ-ㄩ]{1,3}[ˊˇˋ˙]?$")
COMMON_PHRASES = Path(__file__).resolve().parent / "zhuyin_common_phrases.txt"
COMMON_BOOST = 1200  # about 16 times as likely
NEW_PHRASE_COST = 5500
DEFAULT_OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/zhuyin_dict.bin"


def read_entries(path):
    best = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        parts = line.split(" ")
        if line.startswith(("#", "_")) or len(parts) != 3:
            continue
        reading, word, score = parts
        syllables = tuple(reading.split("-"))
        if len(syllables) > MAX_SYLLABLES or not all(READING.match(s) for s in syllables):
            continue
        if word.startswith("MACRO@"):  # dates and times, computed by McBopomofo at run time
            continue
        # Skip entries that spell Zhuyin itself (the keyboard offers the raw symbols on its own).
        if any("\u3100" <= c <= "\u312f" or c in "ˊˇˋ˙" for c in word):
            continue
        cost = min(65535, max(0, round(-float(score) * 1000)))
        key = (syllables, word)
        best[key] = min(cost, best.get(key, 65535))
    return best


def raise_common_phrases(best):
    """Makes the words in zhuyin_common_phrases.txt COMMON_BOOST cheaper."""
    lines = COMMON_PHRASES.read_text(encoding="utf-8").splitlines()
    common = set()
    for item in (w for line in lines if not line.startswith("#") for w in line.split()):
        word, _, reading = item.partition("=")
        common.add(word)
        if reading:
            best.setdefault((tuple(reading.split("-")), word), NEW_PHRASE_COST)
    missing = common - {word for _, word in best}
    if missing:
        print("not in the lexicon:", *sorted(missing))
    # A word with several readings (好, 會) only gets its usual one raised.
    usual = {}
    for (reading, word), cost in best.items():
        if word in common and cost < usual.get(word, (65536,))[0]:
            usual[word] = (cost, reading)
    for word, (cost, reading) in usual.items():
        best[reading, word] = max(0, cost - COMMON_BOOST)


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("data_txt", type=Path)
    ap.add_argument("-o", "--output", type=Path, default=DEFAULT_OUT)
    args = ap.parse_args()

    best = read_entries(args.data_txt)
    if not best:
        sys.exit("no entries found: is this McBopomofo's compiled data.txt?")
    raise_common_phrases(best)
    syllables = sorted({s for key, _ in best for s in key})
    ids = {s: i for i, s in enumerate(syllables)}
    entries = sorted(best.items(), key=lambda e: (len(e[0][0]), [s[0] for s in e[0][0]], e[1], e[0]))

    u16 = lambda values: struct.pack(f"<{len(values)}H", *values)
    flat_ids = [ids[s] for (key, _), _ in entries for s in key]
    texts = [word.encode("utf-16-le") for (_, word), _ in entries]
    out = bytearray(b"CATZ")
    out += struct.pack("<HHIII", 1, len(syllables), len(entries), len(flat_ids), sum(map(len, texts)) // 2)
    for s in syllables:
        out += bytes([len(s)]) + s.encode("utf-16-le")
    out += bytes(len(key) for (key, _), _ in entries)
    out += bytes(len(t) // 2 for t in texts)
    out += u16([cost for _, cost in entries]) + u16(flat_ids) + b"".join(texts)
    args.output.write_bytes(out)
    print(f"{args.output}: {len(syllables)} syllables, {len(entries)} entries, {len(out)} bytes")


if __name__ == "__main__":
    main()
