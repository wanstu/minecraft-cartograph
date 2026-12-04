"""Run against the pinned Gradle JAR; touches only a temporary fixture."""
import hashlib
import importlib.util
from pathlib import Path
import sys
import tempfile

root=Path(__file__).resolve().parents[2]
spec=importlib.util.spec_from_file_location("installer",root/"scripts/install-v45-rc1.py")
m=importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)
jar=Path(sys.argv[1]).resolve()
with tempfile.TemporaryDirectory() as d:
    p=Path(d)
    mods=p/"mods"
    mods.mkdir()
    old="Cartograph-V4.3-RC1.jar"
    (mods/old).write_bytes(b"previous fixture")
    old_hash=hashlib.sha256(b"previous fixture").hexdigest()
    (mods/"Unrelated.jar").write_bytes(b"unrelated")
    (p/"saves").mkdir()
    (p/"saves"/"sentinel").write_bytes(b"unchanged")
    def run(action, stopped=False, candidate=jar):
        m.run(mods,old,old_hash,candidate,action,stopped)
    def refused(action, stopped=False, candidate=jar):
        try:
            run(action,stopped,candidate)
        except ValueError:
            return
        raise AssertionError("unexpected success")
    run("plan")
    assert m.active(mods)==[old]
    refused("install")
    bad=p/"bad.jar"
    bad.write_bytes(b"bad")
    refused("install",True,bad)
    (mods/"Cartograph-extra.jar").write_bytes(b"extra")
    refused("install",True)
    (mods/"Cartograph-extra.jar").unlink()
    run("install",True)
    assert m.active(mods)==[m.NAME]
    run("rollback",True)
    assert m.active(mods)==[old]
    run("install",True)
    assert m.active(mods)==[m.NAME]
    run("rollback",True)
    assert m.digest(mods/old)==old_hash
    assert (mods/"Unrelated.jar").read_bytes()==b"unrelated"
    assert (p/"saves"/"sentinel").read_bytes()==b"unchanged"
    print("PASS: installer fixture")
