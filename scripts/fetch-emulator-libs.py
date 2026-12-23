#!/usr/bin/env python3
"""Download missing Ubuntu libraries for the Android emulator into ~/.tools/syslibs (no root)."""
import gzip
import os
import subprocess
import sys
import urllib.request

BASE = "https://archive.ubuntu.com/ubuntu/"
IDX = [
    "dists/noble/main/binary-amd64/Packages.gz",
    "dists/noble/universe/binary-amd64/Packages.gz",
    "dists/noble-updates/main/binary-amd64/Packages.gz",
    "dists/noble-updates/universe/binary-amd64/Packages.gz",
]
EMU = os.path.expanduser("~/.tools/android-sdk/emulator")
SYSLIBS = os.path.expanduser("~/.tools/syslibs")
DEBS = "/tmp/vynk_debs"
TARGETS = [
    EMU + "/emulator",
    EMU + "/qemu/linux-x86_64/qemu-system-i386",
    EMU + "/qemu/linux-x86_64/qemu-system-x86_64",
]


def load_index():
    stanzas = []
    for u in IDX:
        try:
            raw = urllib.request.urlopen(BASE + u, timeout=90).read()
            txt = gzip.decompress(raw).decode("utf-8", "replace")
        except Exception as e:  # noqa
            print("index skip", u, e)
            continue
        for st in txt.split("\n\n"):
            d = {}
            for line in st.split("\n"):
                if not line or line[0] == " " or ":" not in line:
                    continue
                k, v = line.split(":", 1)
                d[k.strip()] = v.strip()
            if d.get("Package") and d.get("Architecture") == "amd64" and d.get("Filename"):
                stanzas.append(d)
    return stanzas


def find_pkg(stanzas, lib):
    base = lib.split(".so")[0].lower()
    cands = [s for s in stanzas if s["Package"].lower().startswith(base) and "-dev" not in s["Package"]
             and "++" not in s["Package"]
             and not s["Package"].lower().endswith("-dbg") and not s["Package"].lower().endswith("-dbgsym")]
    if not cands:
        return None
    cands.sort(key=lambda s: (len(s["Package"]), s["Package"]))
    return cands[0]


def lib_dirs():
    dirs = []
    for root, _, files in os.walk(SYSLIBS):
        for f in files:
            if ".so" in f:
                dirs.append(root)
                break
    return sorted(set(dirs))


def missing_libs():
    env = dict(os.environ)
    env["LD_LIBRARY_PATH"] = ":".join(lib_dirs() + [EMU + "/lib64", EMU + "/lib64/qt/lib",
                                                    EMU + "/lib64/gles_swiftshader", EMU + "/lib64/gles_angle"])
    out = set()
    for p in TARGETS:
        if not os.path.exists(p):
            continue
        r = subprocess.run(["ldd", p], capture_output=True, text=True, env=env)
        for line in r.stdout.splitlines():
            if "not found" in line:
                out.add(line.strip().split()[0])
    return sorted(out)


def main():
    os.makedirs(SYSLIBS, exist_ok=True)
    os.makedirs(DEBS, exist_ok=True)
    stanzas = load_index()
    print("index packages:", len(stanzas))
    got = set()
    for round_no in range(25):
        miss = missing_libs()
        if not miss:
            print("all libraries resolved")
            return 0
        progress = False
        for lib in miss:
            pkg = find_pkg(stanzas, lib)
            if pkg is None:
                print("  no package for", lib)
                continue
            name = pkg["Package"]
            if name in got:
                continue
            got.add(name)
            dest = os.path.join(DEBS, os.path.basename(pkg["Filename"]))
            if not os.path.exists(dest):
                try:
                    data = urllib.request.urlopen(BASE + pkg["Filename"], timeout=120).read()
                    open(dest, "wb").write(data)
                except Exception as e:  # noqa
                    print("  download fail", name, e)
                    continue
            r = subprocess.run(["dpkg-deb", "-x", dest, SYSLIBS], capture_output=True, text=True)
            print("  +", name, "(for %s)" % lib, "ok" if r.returncode == 0 else r.stderr.strip()[:100])
            progress = True
        if not progress:
            break
    left = missing_libs()
    print("still missing:", left)
    return 0 if not left else 1


if __name__ == "__main__":
    sys.exit(main())
