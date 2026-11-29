import os
import json
from types import SimpleNamespace
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from run_pair import IdleGradleGuard, host_gate, launch_template, launch_command, verify_log, verify_frozen, run
import test_preflight
from preflight import WORLD
from test_compare import fixture

class RunnerTest(unittest.TestCase):
    def test_explicit_idle_gradle_guard(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);proc=root/"proc";pid=123
            d=proc/str(pid);d.mkdir(parents=True)
            (d/"cmdline").write_bytes(b"java\0org.gradle.launcher.daemon.bootstrap.GradleDaemon\09.2.1\0")
            # /proc stat fields 3..22
            (d/"stat").write_text("123 (java) "+" ".join(["S"]+["0"]*18+["100"]))
            logs=root/"gradle"/"daemon"/"9.2.1";logs.mkdir(parents=True)
            log=logs/"daemon-123.out.log"
            log.write_bytes(b"Marking the daemon as busy,\nMarking the daemon as idle,\n")
            guard=IdleGradleGuard(pid,proc,root/"gradle")
            guard.verify()
            with log.open("ab") as f:f.write(b"Marking the daemon as bu")
            guard.verify()
            with log.open("ab") as f:f.write(b"sy,\nMarking the daemon as idle,\n")
            with self.assertRaisesRegex(ValueError,"started a build"):guard.verify()
            fresh=IdleGradleGuard(pid,proc,root/"gradle")
            (d/"stat").write_text("123 (java) "+" ".join(["S"]+["0"]*18+["101"]))
            with self.assertRaisesRegex(ValueError,"identity changed"):fresh.verify()
            log.write_bytes(b"Marking the daemon as busy,\n")
            with self.assertRaisesRegex(ValueError,"idle state not proven"):IdleGradleGuard(pid,proc,root/"gradle")
            (d/"cmdline").write_bytes(b"java\0minecraft\0")
            with self.assertRaisesRegex(ValueError,"not a Gradle daemon"):IdleGradleGuard(pid,proc,root/"gradle")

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
            game=root/"args";game.write_text("# Main Class\nMain\n# Program Arguments\n--gameDir .")
            self.assertEqual(launch_template(cp,vm,game)[0],[str(jar)])
            self.assertEqual(launch_template(cp,vm,game)[2],["Main","--gameDir","."])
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

    def test_private_display_selection(self):
        gl=SimpleNamespace(stdout="Accelerated: yes\nOpenGL renderer string: Intel HD Graphics 4400")
        with patch("run_pair.foreign_java",return_value=[]), \
             patch("run_pair.Path.read_text",return_value="MemAvailable: 6291456 kB\n"), \
             patch("run_pair.subprocess.run",return_value=gl):
            with patch.dict(os.environ,{"DISPLAY":":140","CARTOGRAPH_QA_DISPLAY_NUMBER":"140",
                                        "XAUTHORITY":"/tmp/private-xauth"},clear=True):
                self.assertEqual(host_gate(),gl.stdout)
                with patch.dict(os.environ,{"DISPLAY":":139"}):
                    with self.assertRaisesRegex(ValueError,"private authenticated"):
                        host_gate()
                with patch.dict(os.environ,{"DISPLAY":":0","CARTOGRAPH_QA_DISPLAY_NUMBER":"0"}):
                    with self.assertRaisesRegex(ValueError,"private authenticated"):
                        host_gate()

    def test_implicit_jvm_options_rejected(self):
        with patch.dict(os.environ,{"JAVA_TOOL_OPTIONS":"-Dcartograph.v4.frameTiming=true"}):
            with self.assertRaisesRegex(ValueError,"implicit JVM options"):
                host_gate()

    def test_identical_uninstrumented_launch(self):
        template=(["/lib.jar"],["-Dtest=true"],["Main","--gameDir","."])
        b=launch_command("/java",template,"baseline")
        c=launch_command("/java",template,"candidate")
        self.assertEqual([x for x in b if not x.startswith("-Dcartograph.qa.matched=")],
                         [x for x in c if not x.startswith("-Dcartograph.qa.matched=")])
        self.assertFalse(any(x.startswith("-Dcartograph.v4.") for x in b+c))
        self.assertEqual(b.count("-Xmx4G"),1)
        with self.assertRaises(ValueError):
            launch_command("/java",template,"invalid")

    def test_complete_orchestration_and_frozen_guards(self):
        # Real inventory/preflight/manifest/parse, mocked native host and game process only.
        setup=test_preflight.PreflightTest()
        setup.setUp()
        self.addCleanup(setup.doCleanups)
        root=Path(setup.temp.name)
        mf=root/"manifest.json"
        manifest=setup.check()
        mf.write_text(json.dumps(manifest))
        jar=root/"lib.jar";jar.touch()
        cp=root/"cp";cp.write_text(str(jar))
        vm=root/"vm";vm.write_text("-Dtest=true")
        game=root/"args";game.write_text("--gameDir .")
        java=root/"java";java.touch()
        args=SimpleNamespace(manifest=mf,output=root/"results",classpath=cp,
            vm_args=vm,game_args=game,java=java,reverse=False)
        order=[]
        def fake_game(path,mode,log_path,java,template):
            order.append(mode)
            self.assertEqual(path,Path(manifest[mode]))
            rows=fixture(mode)+["All dimensions are saved"]
            log_path.write_text("\n".join(rows))
            return verify_log(log_path,0,mode)
        with patch("run_pair.host_gate"),patch("run_pair.run_one",side_effect=fake_game):
            result=run(args)
            self.assertEqual(order,["baseline","candidate"])
            self.assertEqual(json.loads((args.output/"comparison.json").read_text())["order"],order)
            self.assertEqual(result["phases"]["second"]["candidate_fps_estimate"],50)
            args.output=root/"reverse-results";args.reverse=True;order.clear()
            run(args);self.assertEqual(order,["candidate","baseline"])
            args.output=root/"changed-results"
            (setup.c/WORLD/"level.dat").write_bytes(b"changed")
            order.clear()
            with self.assertRaisesRegex(ValueError,"fixture mismatch"):
                run(args)
            self.assertEqual(order,[])
            self.assertFalse(args.output.exists())

    def test_recheck_between_groups(self):
        setup=test_preflight.PreflightTest()
        setup.setUp()
        self.addCleanup(setup.doCleanups)
        root=Path(setup.temp.name)
        mf=root/"manifest.json";manifest=setup.check();mf.write_text(json.dumps(manifest))
        java=root/"java";java.touch()
        args=SimpleNamespace(manifest=mf,output=root/"results",classpath=None,
            vm_args=None,game_args=None,java=java,reverse=False)
        order=[]
        def mutate_after_baseline(path,mode,*_):
            order.append(mode)
            (setup.c/WORLD/"level.dat").write_bytes(b"mutated after baseline")
            return fixture(mode)
        with patch("run_pair.host_gate"),patch("run_pair.launch_template",return_value=([],[],[])),patch("run_pair.run_one",side_effect=mutate_after_baseline):
            with self.assertRaisesRegex(ValueError,"candidate changed from frozen manifest"):
                run(args)
        self.assertEqual(order,["baseline"])
        self.assertFalse((args.output/"comparison.json").exists())

if __name__=="__main__":unittest.main()
