#!/usr/bin/env python3
"""Fixed public demonstration queries through the Android VPN, from shell UID."""
import struct
import subprocess

def query(name):
    return struct.pack("!6H", 0x5271, 0x100, 1, 0, 0, 0) + b"".join(
        bytes([len(part)]) + part.encode("ascii") for part in name.split(".")
    ) + b"\0" + struct.pack("!HH", 1, 1)

def exchange(server, name, tcp):
    q = query(name)
    wire = struct.pack("!H", len(q)) + q if tcp else q
    args = ["adb", "exec-out", "toybox", "nc"]
    if not tcp:
        args.append("-u")
    args += ["-w", "8", server, "53"]
    result = subprocess.run(args, input=wire, stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE, timeout=15)
    r = result.stdout
    if tcp:
        assert len(r) >= 2, (server, name, "missing TCP frame")
        length = struct.unpack_from("!H", r)[0]
        assert len(r) >= length + 2, (server, name, "truncated TCP frame")
        r = r[2:2+length]
    assert len(r) >= len(q), (server, name, "missing DNS response", result.stderr)
    ident, flags, questions, answers, _, _ = struct.unpack_from("!6H", r)
    assert ident == 0x5271 and flags & 0x8000 and flags & 15 == 0
    assert questions == 1 and answers > 0 and r[12:len(q)] == q[12:]
    return r

for server in ("10.231.0.2", "fd42:4250::2"):
    for tcp in (False, True):
        for name in ("example.com", "malware.testcategory.com"):
            r = exchange(server, name, tcp)
            sinkhole = r.endswith(b"\0\0\0\0")
            assert sinkhole == (name == "malware.testcategory.com"), (server, tcp, name)
            print("PASS", server, "TCP" if tcp else "UDP", name, flush=True)
print("PEPOUZ_VPN_PACKETS_PASS")
