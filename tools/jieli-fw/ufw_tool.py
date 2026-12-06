#!/usr/bin/env python3
"""Inspect and extract a JieLi `.ufw` update image (EyeVue glasses' Bluetooth chip).

Read-only: this script never writes back into an image and never talks to the glasses.

    python3 -I ufw_tool.py inspect firmware.ufw
    python3 -I ufw_tool.py extract firmware.ufw out_dir/

What it looks for, from the public JieLi notes (kagaimiq/jielie, datafmt/jlfs and misc/cipher):
- JLFS v2 file entries: 32 bytes, little-endian
    0x00 u16 hdr_crc  CRC-16/XMODEM of bytes 0x02..0x1F
    0x02 u16 data_crc CRC-16/XMODEM of the data (0xFFFF for variable-length files)
    0x04 u32 offset   data offset, relative to this entry (or to its directory's entry)
    0x08 u32 size
    0x0C u8  attr     low nibble: 0 uboot.boot, 1 app_dir_head, 2 file, 3 directory
    0x0D u8  reserved
    0x0E u16 index
    0x10 char name[16]
  Entries are found by their header CRC, both in plain form and after the "CrcDecode"
  cipher (key 0xFFFFFFFF), which JieLi uses on some areas.
- A `tone.idx` ("TIDX") table naming the prompt tones.
- Known audio payloads (MP3, WAV, and JieLi's .wtg/.wts/.msbc tone files by name).

It prints what it finds; nothing here assumes a layout it did not check against a CRC.
"""
import hashlib
import os
import struct
import sys

CRC_MAGIC = bytes.fromhex("C3CFC0E8CED2B0AEC4E3A3ACD3F1C1D6")
TYPES = {0: "uboot.boot", 1: "app_dir_head", 2: "file", 3: "dir"}


def _make_table():
    table = []
    for n in range(256):
        c = n << 8
        for _ in range(8):
            c = ((c << 1) ^ 0x1021) if c & 0x8000 else (c << 1)
            c &= 0xFFFF
        table.append(c)
    return table


_TABLE = _make_table()


def crc16(data, crc=0):
    """CRC-16/CCITT, poly 0x1021, no reflection (XMODEM when crc=0)."""
    for b in data:
        crc = ((crc << 8) & 0xFFFF) ^ _TABLE[((crc >> 8) ^ b) & 0xFF]
    return crc


def _crc_step(val, crc):
    crc ^= (val & 0xFF) << 8
    for _ in range(8):
        crc = ((crc << 1) ^ 0x1021) if crc & 0x8000 else (crc << 1)
        crc &= 0xFFFF
    return crc


_STREAM = bytearray()


def _keystream(n, key=0xFFFFFFFF):
    global _STREAM
    if len(_STREAM) < n:
        crc = key & 0xFFFF
        crc = _crc_step(key >> 16, crc)
        crc = _crc_step(key >> 24, crc)
        out = bytearray()
        for i in range(max(n, 4096)):
            crc = _crc_step(CRC_MAGIC[i % 16], crc)
            out.append(crc & 0xFF)
        _STREAM = out
    return _STREAM


def crc_decode(data, key=0xFFFFFFFF):
    """JieLi CrcDecode cipher (symmetric). The keystream restarts at the start of [data]."""
    ks = _keystream(len(data), key)
    return bytes(a ^ b for a, b in zip(data, ks))


def parse_entry(raw):
    hdr_crc, data_crc, offset, size, attr, _res, index = struct.unpack_from("<HHIIBBH", raw, 0)
    name_raw = raw[16:32].split(b"\0", 1)[0]
    return {
        "hdr_crc": hdr_crc, "data_crc": data_crc, "offset": offset, "size": size,
        "attr": attr, "type": TYPES.get(attr & 0x0F, "?%d" % (attr & 0x0F)), "index": index,
        "name": name_raw.decode("latin-1"),
    }


def plausible(e):
    n = e["name"]
    if not n or len(n) > 15 or (e["attr"] & 0x0F) > 3:
        return False
    return all(32 < ord(c) < 127 for c in n)


def find_entries(img, step=4):
    """Every 32-byte window whose stored header CRC matches, plain or CrcDecode'd."""
    found = []
    for pos in range(0, len(img) - 32 + 1, step):
        win = img[pos:pos + 32]
        if win == b"\xff" * 32 or win == b"\0" * 32:
            continue
        for mode, w in (("plain", win), ("crcdecode", None)):
            if w is None:
                w = crc_decode(win)
            stored = struct.unpack_from("<H", w, 0)[0]
            if crc16(w[2:32]) != stored:
                continue
            e = parse_entry(w)
            if plausible(e):
                e.update(pos=pos, mode=mode)
                found.append(e)
    return found


def data_of(img, e):
    if e["size"] in (0, 0xFFFFFFFF):
        return None
    start = e["pos"] + e["offset"]
    if start + e["size"] > len(img):
        return None
    data = img[start:start + e["size"]]
    return crc_decode(data) if e["mode"] == "crcdecode" else data


def audio_kind(name, data):
    lower = name.lower()
    for ext in (".mp3", ".wav", ".wtg", ".wts", ".msbc", ".sbc", ".adp", ".pcm", ".opus", ".aac"):
        if lower.endswith(ext):
            return ext[1:]
    if data:
        if data[:3] == b"ID3" or (len(data) > 1 and data[0] == 0xFF and data[1] & 0xE0 == 0xE0):
            return "mp3?"
        if data[:4] == b"RIFF":
            return "wav?"
    return None


def inspect(path):
    img = open(path, "rb").read()
    print("file    %s" % path)
    print("size    %d bytes" % len(img))
    print("sha256  %s" % hashlib.sha256(img).hexdigest())
    tail = img[-16:]
    print("trailer %s  %r" % (tail.hex(), tail))
    print("JLUFW trailer: %s" % ("yes" if img[-16:-11] == b"JLUFW" else "NO"))
    print("first 64 bytes: %s" % img[:64].hex())
    print()

    entries = find_entries(img)
    print("JLFS entries with a valid header CRC: %d" % len(entries))
    print("%-9s %-9s %-12s %-16s %9s %9s %6s %s" % ("pos", "mode", "type", "name", "offset", "size", "idx", "data_crc"))
    for e in entries:
        data = data_of(img, e)
        if e["data_crc"] == 0xFFFF or data is None:
            check = "-"
        else:
            check = "ok" if crc16(data) == e["data_crc"] else "MISMATCH"
        kind = audio_kind(e["name"], data)
        print("%-9s %-9s %-12s %-16s %9d %9d %6d %s%s" % (
            hex(e["pos"]), e["mode"], e["type"], e["name"], e["offset"], e["size"], e["index"], check,
            ("  [audio: %s]" % kind) if kind else ""))
    print()

    for label, blob in (("plain", img),):
        at = blob.find(b"TIDX")
        while at >= 0:
            print("TIDX (tone index) signature at %s (%s)" % (hex(at), label))
            print("  next 96 bytes: %s" % blob[at:at + 96].hex())
            at = blob.find(b"TIDX", at + 1)
    for needle in (b"tone", b"shutter", b"photo", b"camera", b"take_pic", b"capture", b"click"):
        hits = []
        at = img.find(needle)
        while at >= 0 and len(hits) < 8:
            hits.append(hex(at))
            at = img.find(needle, at + 1)
        if hits:
            print("plain text %-10r at %s" % (needle.decode(), ", ".join(hits)))
    return entries


def extract(path, out_dir):
    img = open(path, "rb").read()
    os.makedirs(out_dir, exist_ok=True)
    n = 0
    for e in find_entries(img):
        data = data_of(img, e)
        if data is None:
            continue
        safe = "".join(c if c.isalnum() or c in "._-" else "_" for c in e["name"])
        dest = os.path.join(out_dir, "%08x_%s" % (e["pos"], safe))
        with open(dest, "wb") as f:
            f.write(data)
        n += 1
        print("wrote %s (%d bytes)" % (dest, len(data)))
    print("%d files extracted" % n)


def main(argv):
    if len(argv) >= 3 and argv[1] == "inspect":
        inspect(argv[2])
    elif len(argv) >= 4 and argv[1] == "extract":
        extract(argv[2], argv[3])
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
