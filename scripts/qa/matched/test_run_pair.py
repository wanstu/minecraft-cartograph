import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from run_pair import host_gate, launch_template, verify_log, verify_frozen
from test_compare import fixture

class RunnerTest(unittest.TestCase):
    def test_foreign_java_rejected(self):
        with patch("run_pair.foreign_java",return_value=[123]):
            with self.assertRaisesRegex(ValueError,"other Java"):
                host_gate()

    def test_log_gate(self):
        with tempfile.TemporaryDirectory() as tmp:
            path=Path(tmp)/"client.log"
            rows=fixture("candidate")+["All dimensions are saved"]
            path.write_text("\n".join(rows))
            self.assertTrue(verify_log(path,0,"candidate"))
            with self.assertRaisesRegex(ValueError,"exit=1"):
                verify_log(path,1,"candidate")
            for bad in (rows[:-1],["All dimensions are saved"]+rows[:-1]):
                path.write_text("\n".join(bad))
                with self.assertRaisesRegex(ValueError,"final save"):
                    verify_log(path,0,"candidate")
            for bad in (rows+["V4 archive sourceErrors=1"],
                        rows+["MATCHED-QA FAIL"],
                        [row.replace("render=32","render=5") for row in rows],
                        [row.replace("NVIDIA GeForce RTX 3050","llvmpipe") for row in rows]):
                path.write_text("\n".join(bad))
                with self.assertRaises(ValueError):
                    verify_log(path,0,"candidate")

    def test_launch_template(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            jar=root/"lib.jar";jar.touch()
            cp=root/"cp";cp.write_text(str(jar))
            vm=root/"vm";vm.write_text("-Dtest=true")
            game=root/"args";game.write_text("--gameDir .")
            self.assertEqual(launch_template(cp,vm,game)[0],[str(jar)])
            game.write_text("--gameDir /somewhere")
            with self.assertRaisesRegex(ValueError,"current game directory"):
                launch_template(cp,vm,game)
            game.write_text("--gameDir . --quickPlaySingleplayer Another")
            with self.assertRaisesRegex(ValueError,"conflicting launch"):
                launch_template(cp,vm,game)
            game.write_text("--gameDir .")
            vm.write_text("-Xmx8G")
            with self.assertRaisesRegex(ValueError,"conflicting VM"):
                launch_template(cp,vm,game)

if __name__=="__main__":unittest.main()
