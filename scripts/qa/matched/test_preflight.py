import os
from pathlib import Path
import shutil
import tempfile
import unittest
import zipfile
from preflight import compare, digest, CANDIDATE, OBSERVER, MARKER, SETTINGS, WORLD


class PreflightTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.b = Path(self.temp.name)/"cartograph-matched-qa-baseline"
        self.c = Path(self.temp.name)/"cartograph-matched-qa-candidate"
        (self.b/"mods").mkdir(parents=True)
        (self.b/WORLD/"region").mkdir(parents=True)
        (self.b/"config").mkdir()
        (self.b/MARKER).touch()
        (self.b/"options.txt").write_text("".join(f"{k}:{v}\n" for k,v in SETTINGS.items()))
        (self.b/WORLD/"level.dat").write_bytes(b"world")
        (self.b/WORLD/"region/r.0.0.mca").write_bytes(b"region")
        (self.b/"config/mod.toml").write_text("test=true")
        self.jar(self.b/OBSERVER, "com/wanstu/cartograph/qa/MatchedPerformanceQa.class")
        shutil.copytree(self.b,self.c)
        self.jar(self.c/CANDIDATE, "com/wanstu/cartograph/v4/Example.class")
        self.ch = digest(self.c/CANDIDATE)[0]
        self.oh = digest(self.b/OBSERVER)[0]

    @staticmethod
    def jar(path, member):
        with zipfile.ZipFile(path,"w") as jar:
            jar.writestr("com/wanstu/cartograph/",b"")
            jar.writestr(member,b"fixture")

    def check(self):
        return compare(self.b,self.c,self.ch,self.oh)

    def test_equal(self):
        self.assertEqual(self.check()["common_files"],6)

    def test_changed_world(self):
        (self.c/WORLD/"level.dat").write_bytes(b"different")
        with self.assertRaisesRegex(ValueError,"fixture mismatch"): self.check()

    def test_extra_config(self):
        (self.c/"config/extra.toml").touch()
        with self.assertRaisesRegex(ValueError,"fixture mismatch"): self.check()

    def test_hardlink(self):
        path=self.c/WORLD/"level.dat";path.unlink()
        os.link(self.b/WORLD/"level.dat",path)
        with self.assertRaisesRegex(ValueError,"hardlinked"): self.check()

    def test_symlink(self):
        (self.c/"alias").symlink_to(self.b/"config",target_is_directory=True)
        with self.assertRaisesRegex(ValueError,"symlink"): self.check()

    def test_options(self):
        with (self.c/"options.txt").open("a") as f: f.write("renderDistance:5\n")
        with self.assertRaisesRegex(ValueError,"duplicate option"): self.check()

    def test_instrumented_candidate(self):
        self.jar(self.c/CANDIDATE,"com/wanstu/cartograph/v4/neoforge/GpuMapQa.class")
        self.ch=digest(self.c/CANDIDATE)[0]
        with self.assertRaisesRegex(ValueError,"instrumentation"): self.check()

    def test_old_cartograph(self):
        for root in (self.b,self.c):
            self.jar(root/"mods/other.jar","com/wanstu/cartograph/Old.class")
        with self.assertRaisesRegex(ValueError,"unexpected Cartograph"): self.check()

    def test_wrong_candidate_hash(self):
        self.ch="0"*64
        with self.assertRaisesRegex(ValueError,"candidate hash mismatch"): self.check()

    def test_observer_mismatch(self):
        self.oh="0"*64
        with self.assertRaisesRegex(ValueError,"observer hash mismatch"): self.check()


if __name__=="__main__": unittest.main()
