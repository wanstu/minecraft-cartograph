#!/usr/bin/env python3
"""Pinned RC1 installer. Default is read-only plan; never accesses saves."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import sys
from zipfile import ZipFile

NAME = "Cartograph-V4-Dev-0.4.0-v45-rc1-gradle.jar"
HASH = "34d5e6994e46cddb51e3ebbbbeae3915fa998eb79093568c3d4aa9e861c597c8"


def digest(path):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest()


def verify(path, expected):
    if not path.is_file() or path.is_symlink() or digest(path) != expected.lower():
        raise ValueError(f"Missing, linked, or unexpected bytes: {path}")


def active(mods):
    return sorted(p.name for p in mods.iterdir()
                  if p.name.lower().startswith("cartograph-") and p.suffix.lower() == ".jar")


def run(mods, previous, old_hash, candidate, action, stopped):
    if mods.name.lower() != "mods" or not mods.is_dir():
        raise ValueError("Expected an existing mods directory")
    if Path(previous).name != previous or not previous.lower().startswith("cartograph-") or not previous.lower().endswith(".jar") or previous.lower() == NAME.lower():
        raise ValueError("Expected exact previous Cartograph jar basename")
    if len(old_hash) != 64 or any(c not in "0123456789abcdefABCDEF" for c in old_hash):
        raise ValueError("Expected previous SHA-256")
    old_hash = old_hash.lower()
    old, new = mods / previous, mods / NAME
    backup, parked = mods / (previous + ".disabled"), mods / (NAME + ".disabled")
    stage = mods / (NAME + ".installing")
    lock = mods / ".cartograph-v45-install.lock"
    if action != "plan" and not stopped:
        raise ValueError("Close Minecraft and explicitly confirm --game-stopped")
    if action != "plan":
        lock.mkdir()  # exclusive; interrupted operations must be inspected
    try:
        if action == "rollback":
            if active(mods) != [NAME] or old.exists() or parked.exists() or stage.exists():
                raise ValueError("Unexpected rollback state")
            verify(new, HASH)
            verify(backup, old_hash)
            new.rename(parked)
            try:
                backup.rename(old)
            except BaseException:
                parked.rename(new)
                raise
            verify(old, old_hash)
            print("ROLLBACK_OK")
            return
        if active(mods) != [previous] or any(p.exists() for p in (backup, new, stage)):
            raise ValueError("Unexpected active mod or staging files")
        verify(old, old_hash)
        if candidate is None:
            raise ValueError("Candidate jar required")
        verify(candidate, HASH)
        with ZipFile(candidate) as z:
            if z.testzip() is not None or "META-INF/neoforge.mods.toml" not in z.namelist():
                raise ValueError("Candidate archive invalid")
        if parked.exists():
            verify(parked, HASH)
        if action == "plan":
            print(f"PLAN_OK: {old.name} -> {backup.name}; activate {NAME}; saves untouched")
            return
        source = parked if parked.exists() else stage
        if source == stage:
            with candidate.open("rb") as src, stage.open("xb") as dst:
                shutil.copyfileobj(src, dst)
                dst.flush()
                os.fsync(dst.fileno())
        verify(source, HASH)
        old.rename(backup)
        try:
            source.rename(new)
        except BaseException:
            backup.rename(old)
            raise
        verify(new, HASH)
        verify(backup, old_hash)
        print("INSTALL_OK")
    finally:
        if action != "plan":
            lock.rmdir()


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--mods", required=True, type=Path)
    p.add_argument("--previous", required=True)
    p.add_argument("--previous-sha256", required=True)
    p.add_argument("--candidate", type=Path)
    p.add_argument("--action", choices=("plan", "install", "rollback"), default="plan")
    p.add_argument("--game-stopped", action="store_true")
    a = p.parse_args()
    try:
        run(a.mods.resolve(strict=True), a.previous, a.previous_sha256,
            a.candidate.resolve(strict=True) if a.candidate else None, a.action, a.game_stopped)
    except (ValueError, OSError) as ex:
        print(f"REFUSED: {ex}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
