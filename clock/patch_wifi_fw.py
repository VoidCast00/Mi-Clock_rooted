#!/usr/bin/env python3
"""Patches the clock's Wi-Fi firmware (WIFI_RAM_CODE_8167, version b.1.7f) against the
"Wi-Fi stops sending ~30 s after connecting" stall.

At every connection the firmware listens to the channel with CCA source 2 (probably energy
detection). If frames can't go out, it falls back to source 1, but a 30 s timer then forces
source 2 back ("[CCA] Change SRC ... SRC 0x2, Reason 0x1" in dmesg). Where source 2 sees the
channel as always busy, sending stops until the next disconnect. The patch turns that timer's
call to set_cca_src(2) into a no-op, so MediaTek's own fallback holds for the whole connection.
Where source 2 works (the normal case), nothing changes.

Usage: patch_wifi_fw.py <firmware from the clock> <output>
It refuses unless the input is exactly the stock file; an already patched input is copied as is.
The firmware is MediaTek's: don't commit it, generate it (clock/install-magisk-module.sh does).
"""
import hashlib
import struct
import sys
import zlib

STOCK_MD5 = "f36ec73e3ca7c6c6823abdec1b396db9"
PATCHED_MD5 = "1df3511490ed6556275b18d50529f787"
OFFSET = 0x2AE7A  # file offset of code address 0xf0027b5a
CONTEXT = bytes.fromhex("d907840246ff002758f78abc")  # the 12 bytes before it
OLD, NEW = bytes.fromhex("dd2f"), bytes.fromhex("9200")  # NDS32 jral5 ta -> nop16

src, dst = sys.argv[1], sys.argv[2]
data = bytearray(open(src, "rb").read())
md5 = hashlib.md5(data).hexdigest()
if md5 == PATCHED_MD5:
    print("already patched")
elif md5 != STOCK_MD5:
    sys.exit(f"unexpected firmware (md5 {md5}), not patching")
else:
    if data[OFFSET - 12:OFFSET] != CONTEXT or data[OFFSET:OFFSET + 2] != OLD:
        sys.exit("code at the patch offset is not what was expected, not patching")
    data[OFFSET:OFFSET + 2] = NEW
    data[4:8] = struct.pack("<I", zlib.crc32(bytes(data[8:])))
    if hashlib.md5(data).hexdigest() != PATCHED_MD5:
        sys.exit("patched file has an unexpected md5, not writing it")
    print("patched")
open(dst, "wb").write(data)
