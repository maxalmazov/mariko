#!/usr/bin/env python3
"""Makes the bundled FFmpeg finish on an x86 emulator. For the test build only; releases use the library as it is.

ffmpeg_execute ends with longjmp(buf, exit code). In C, longjmp(buf, 0) makes setjmp return 1, but the ARM translator of
the emulator returns 0, so after every success FFmpeg starts the same command again, for ever. The exit code itself travels
in another variable, so passing 1 here changes nothing else.
"""
import struct
import sys

p = sys.argv[1]
b = bytearray(open(p, "rb").read())
# exit_program: mov w1, w19 ; bl longjmp   ->   mov w1, #1 ; bl longjmp
old, new = struct.pack("<I", 0x2A1303E1), struct.pack("<I", 0x52800021)
head = bytes.fromhex("fd7bbea9f30b00f9fd030091f303002a")       # the first four instructions of exit_program
at = b.find(head)
at = b.find(old, at, at + 96) if at >= 0 else -1
if at < 0:
    sys.exit("exit_program is not where it was: check the FFmpeg version")
b[at:at + 4] = new
open(p, "wb").write(b)
print("patched at", hex(at))
