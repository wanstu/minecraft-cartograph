"""Preflight two disposable, stopped QA roots without modifying either."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import stat
import zipfile

MARKER = ".disposable-cartograph-qa"
PREFIX = "cartograph-matched-qa-"
OBSERVER = "mods/cartograph-matched-qa.jar"
CANDIDATE = "mods/Cartograph-V4-Dev-0.4.0-dev.jar"
WORLD = "saves/ControlledQA"
CACHE = WORLD+"/cartograph-v4-dev"

def cache_entry(path):
    return path==CACHE or path.startswith(CACHE+"/")
SETTINGS = {"renderDistance": "32", "simulationDistance": "12", "maxFps": "60",
            "enableVsync": "false", "fullscreen": "false"}


def digest(path):
    with path.open("rb") as stream:
        before = os.fstat(stream.fileno())
        h = hashlib.file_digest(stream, "sha256").hexdigest()
        after = os.fstat(stream.fileno())
    current = path.stat(follow_symlinks=False)
    def identity(s):
        return s.st_dev, s.st_ino, s.st_size, s.st_mtime_ns, s.st_ctime_ns
    if identity(before) != identity(after) or identity(after) != identity(current):
        raise ValueError(f"file changed during preflight: {path}")
    return h, before.st_size, (before.st_dev, before.st_ino)


def inventory(root):
    root = Path(root)
    if root.is_symlink() or not root.is_dir() or not root.name.startswith(PREFIX):
        raise ValueError("not a disposable QA root")
    root = root.resolve()
    files, directories, identities = {}, set(), set()
    def walk_error(error):
        raise error
    for directory, dirs, names in os.walk(root, followlinks=False, onerror=walk_error):
        parent = Path(directory)
        for name in sorted(dirs + names):
            path = parent / name
            rel = path.relative_to(root).as_posix()
            info = path.lstat()
            mode = info.st_mode
            if stat.S_ISDIR(mode):
                directories.add(rel)
            elif stat.S_ISREG(mode):
                if info.st_nlink != 1:
                    raise ValueError(f"hardlinked file rejected: {rel}")
                h, size, identity = digest(path)
                files[rel] = {"sha256": h, "bytes": size}
                identities.add(identity)
            else:
                raise ValueError(f"symlink or special entry rejected: {rel}")
    if MARKER not in files or "options.txt" not in files or OBSERVER not in files:
        raise ValueError("missing QA marker, options or observer")
    if WORLD+"/level.dat" not in files or not any(
            p.startswith(WORLD+"/region/") and p.endswith(".mca") for p in files):
        raise ValueError("ControlledQA world has no level.dat or region data")
    saves = {p for p in directories if p.startswith("saves/") and p.count("/")==1}
    if saves != {WORLD}:
        raise ValueError("exactly one ControlledQA world required")
    options = {}
    for line in (root/"options.txt").read_text(encoding="utf-8").splitlines():
        key, sep, val = line.partition(":")
        if sep and key in SETTINGS:
            if key in options:
                raise ValueError("duplicate option "+key)
            options[key] = val
    if options != SETTINGS:
        raise ValueError(f"unexpected QA options: {options}")
    return root, files, directories, identities


def check_mods(root, files, candidate):
    for rel in files:
        if not rel.startswith("mods/") or not rel.lower().endswith(".jar"):
            continue
        with zipfile.ZipFile(root/rel) as jar:
            entries = jar.namelist()
            # Reject old Cartograph or QA instrumentation under unexpected filenames.
            if rel != CANDIDATE and any(
                    name.endswith(".class") and name.startswith("com/wanstu/cartograph/") and
                    not (rel == OBSERVER and name.startswith("com/wanstu/cartograph/qa/"))
                    for name in entries):
                raise ValueError(f"unexpected Cartograph classes: {rel}")
            if rel == CANDIDATE and (not candidate or any(
                    name.endswith(("/GpuMapQa.class", "/EadmResourceCycles.class",
                                   "/MatchedPerformanceQa.class")) for name in entries)):
                raise ValueError("candidate contains known QA instrumentation")
            if rel == OBSERVER and "com/wanstu/cartograph/qa/MatchedPerformanceQa.class" not in entries:
                raise ValueError("observer class missing")


def compare(baseline, candidate, expected_candidate_sha, expected_observer_sha, *, warm=False):
    br, bf, bd, bi = inventory(baseline)
    cr, cf, cd, ci = inventory(candidate)
    if br == cr or br in cr.parents or cr in br.parents or bi & ci:
        raise ValueError("fixtures overlap or share hardlinked files")
    if CANDIDATE in bf or CANDIDATE not in cf:
        raise ValueError("candidate JAR presence mismatch")
    if cf[CANDIDATE]["sha256"] != expected_candidate_sha.lower():
        raise ValueError("candidate hash mismatch")
    if bf[OBSERVER]["sha256"] != expected_observer_sha.lower():
        raise ValueError("observer hash mismatch")
    check_mods(br, bf, False)
    check_mods(cr, cf, True)
    cache_files={p:v for p,v in cf.items() if cache_entry(p)}
    cache_dirs={p for p in cd if cache_entry(p)}
    if any(cache_entry(p) for p in bf.keys()|bd):
        raise ValueError("baseline must not contain derived map cache")
    if warm:
        if not cache_files or CACHE not in cache_dirs:
            raise ValueError("warm candidate missing derived map cache")
    elif cache_files or cache_dirs:
        raise ValueError("cold candidate contains map cache")
    common = {p: v for p, v in cf.items() if p != CANDIDATE and not cache_entry(p)}
    common_dirs=cd-cache_dirs
    changed = sorted(p for p in bf.keys() | common.keys() if bf.get(p) != common.get(p))
    if changed or bd != common_dirs:
        raise ValueError(f"fixture mismatch: files={changed[:20]} dirs={sorted(bd ^ common_dirs)[:20]}")
    result = {"baseline": str(br), "candidate": str(cr),
            "common_files": len(bf), "common_bytes": sum(v["bytes"] for v in bf.values()),
            "candidate_jar": cf[CANDIDATE], "settings": SETTINGS,
            "directories": sorted(bd), "files": bf,
            "note": "Preflight only: stop both games, separately verify all mod IDs, launch arguments, GPU/display, runtime logs and final saves."}
    if warm:
        result.update(candidate_cache_files=cache_files,candidate_cache_directories=sorted(cache_dirs),
                      candidate_cache_bytes=sum(v["bytes"] for v in cache_files.values()))
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline")
    parser.add_argument("candidate")
    parser.add_argument("--candidate-sha", required=True)
    parser.add_argument("--observer-sha", required=True)
    args = parser.parse_args()
    try:
        print(json.dumps(compare(args.baseline, args.candidate,
                                 args.candidate_sha, args.observer_sha), indent=2))
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        parser.exit(2, f"preflight failed: {exc}\n")


if __name__ == "__main__":
    main()
