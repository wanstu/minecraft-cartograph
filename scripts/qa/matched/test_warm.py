import unittest
import tempfile
import json
from types import SimpleNamespace
from unittest.mock import patch
from pathlib import Path
from preflight import CACHE, WORLD, CANDIDATE, compare, inventory
from prepare_warm import prepare_warm
from run_pair import verify_frozen,run
from test_compare import fixture
import test_preflight

class WarmTest(unittest.TestCase):
    def setUp(self):
        s=test_preflight.PreflightTest()
        s.setUp()
        self.addCleanup(s.doCleanups)
        self.s=s
        self.cache=s.c/CACHE
        self.cache.mkdir()
        (self.cache/"pages.cv4log").write_bytes(b"derived")
    def test_warm_exact_scope(self):
        s=self.s
        with self.assertRaisesRegex(ValueError,"cold candidate"):s.check()
        manifest=compare(s.b,s.c,s.ch,s.oh,warm=True)
        self.assertEqual(manifest["candidate_cache_bytes"],7)
        verify_frozen(s.c,manifest,"candidate")
        verify_frozen(s.b,manifest,"baseline")
        (self.cache/"pages.cv4log").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError,"changed from frozen"):verify_frozen(s.c,manifest,"candidate")
        (s.c/WORLD/"level.dat").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError,"fixture mismatch"):compare(s.b,s.c,s.ch,s.oh,warm=True)
    def test_warm_orchestration_and_mutation(self):
        s=self.s
        root=Path(s.temp.name)
        manifest=compare(s.b,s.c,s.ch,s.oh,warm=True)
        manifest["cold_map_cache"]=False
        path=root/"manifest.json";path.write_text(json.dumps(manifest))
        java=root/"java";java.touch()
        args=SimpleNamespace(manifest=path,output=root/"results",classpath=None,vm_args=None,game_args=None,java=java,reverse=True,profile="settled")
        calls=[]
        def fake_game(path,mode,log_path,java,template,profile):
            calls.append((mode,profile))
            self.assertEqual(path,Path(manifest[mode]))
            return fixture(mode)
        with patch("run_pair.host_gate"),patch("run_pair.launch_template",return_value=([],[],[])),patch("run_pair.run_one",side_effect=fake_game):
            result=run(args)
            self.assertEqual(calls,[("candidate","settled"),("baseline","settled")])
            self.assertFalse(result["cold_map_cache"])
            self.assertEqual(result["profile"],"settled")
            args.output=root/"changed"
            calls.clear()
            (self.cache/"pages.cv4log").write_bytes(b"mutated")
            with self.assertRaisesRegex(ValueError,"changed since preparation"):run(args)
            self.assertFalse(calls)
            self.assertFalse(args.output.exists())
    def test_no_baseline_cache(self):
        s=self.s
        (s.b/CACHE).mkdir()
        with self.assertRaisesRegex(ValueError,"baseline must not"):compare(s.b,s.c,s.ch,s.oh,warm=True)
    def test_missing_warm_cache(self):
        s=self.s
        (self.cache/"pages.cv4log").unlink()
        with self.assertRaisesRegex(ValueError,"missing derived"):compare(s.b,s.c,s.ch,s.oh,warm=True)
    def test_prepare_warm(self):
        s=self.s
        root=Path(s.temp.name)/"build"
        root.mkdir()
        source=root/s.c.name
        s.c.rename(source)
        (source/WORLD/"session.lock").touch()
        (source/"logs").mkdir()
        (source/"logs"/"latest.log").write_text("ignored")
        log=root/"previous.log"
        log.write_text("\n".join(fixture("candidate")+["All dimensions are saved"]))
        before=inventory(source)[1:3]
        out=root/"warm"
        result=prepare_warm(source,out,log)
        self.assertFalse(result["cold_map_cache"])
        self.assertEqual(result["candidate_cache_bytes"],7)
        self.assertEqual(inventory(source)[1:3],before)
        for mode in ("baseline","candidate"):
            copy=Path(result[mode])
            self.assertFalse((copy/WORLD/"session.lock").exists())
            self.assertFalse((copy/"logs").exists())
            self.assertEqual((copy/WORLD/"level.dat").read_bytes(),b"world")
        self.assertFalse((Path(result["baseline"])/CACHE).exists())
        self.assertEqual((Path(result["candidate"])/CACHE/"pages.cv4log").read_bytes(),b"derived")
        with self.assertRaises(ValueError):prepare_warm(source,out,log)
        log.write_text("incomplete")
        with self.assertRaises(ValueError):prepare_warm(source,root/"incomplete",log)
        self.assertFalse((root/"incomplete").exists())
if __name__=="__main__":unittest.main()
