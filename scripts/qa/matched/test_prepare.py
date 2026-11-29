import tempfile
from pathlib import Path
import unittest
from prepare import prepare
from preflight import CANDIDATE, OBSERVER, SETTINGS, WORLD, digest
import test_preflight

class PrepareTest(unittest.TestCase):
    def test_cold_pair(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)/"build"
            source=root/"game"
            (source/"mods").mkdir(parents=True)
            save=source/"saves"/"OldWorld"
            (save/"region").mkdir(parents=True)
            (save/"cartograph-v4-dev").mkdir()
            (save/"cartograph-v4-dev"/"cached").touch()
            (save/"session.lock").touch()
            (save/"level.dat").write_bytes(b"world")
            (save/"region/r.0.0.mca").write_bytes(b"region")
            (source/"options.txt").write_text("renderDistance:5\n")
            (source/CANDIDATE).write_bytes(b"old")
            observer=root/"observer.jar"
            candidate=root/"candidate.jar"
            test_preflight.PreflightTest.jar(observer,"com/wanstu/cartograph/qa/MatchedPerformanceQa.class")
            test_preflight.PreflightTest.jar(candidate,"com/wanstu/cartograph/v4/Example.class")
            output=root/"pair"
            manifest=prepare(source,"OldWorld",output,candidate,observer,digest(candidate)[0],digest(observer)[0])
            self.assertTrue(manifest["cold_map_cache"])
            for name in ("baseline","candidate"):
                copy=output/("cartograph-matched-qa-"+name)
                self.assertFalse((copy/WORLD/"cartograph-v4-dev").exists())
                self.assertFalse((copy/WORLD/"session.lock").exists())
                self.assertEqual((copy/WORLD/"level.dat").read_bytes(),b"world")
            self.assertTrue((save/"cartograph-v4-dev"/"cached").exists())
            self.assertEqual((source/"options.txt").read_text(),"renderDistance:5\n")
            with self.assertRaisesRegex(ValueError,"new disjoint"):
                prepare(source,"OldWorld",output,candidate,observer,digest(candidate)[0],digest(observer)[0])

if __name__=="__main__":unittest.main()
