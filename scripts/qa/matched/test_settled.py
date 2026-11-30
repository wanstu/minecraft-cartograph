import unittest
from pathlib import Path
from settled import verify_settled,verify_warmup
from run_pair import launch_command

def stamp(t):
    t=(t+23*3600+55*60)%86400
    return f"[{t//3600:02}:{t//60%60:02}:{t%60:02}] "

def fixture():
    rows=[]
    def put(t,line):rows.append((t,stamp(t)+line))
    put(0,"MATCHED-QA warmup seconds=360")
    put(0,"MATCHED-QA begin stage=0 name=null")
    for stage,name,t in ((1,"world-first",360),(3,"second",388),(5,"world-return",416)):
        put(t,f"MATCHED-QA begin stage={stage} name={name}")
        put(t+20,f"MATCHED-QA result phase={name} seconds=20")
    for t in range(325,436,10):
        put(t,"V4 collection pressure 1 | columns 256 | archive batch 8 | queued 0")
        for dim in ("minecraft:overworld","minecraft:the_end"):
            put(t,f"V4 capture {dim}: Metrics[active=1874, queuedDirty=0, queuedReview=100, inactivePending=0, dirtyStarts=2000, pendingSaveReviews=0] / Metrics[committed=999]")
            put(t,f"V4 archive {dim}: ArchiveProgress[committed=6000, sourceErrors=0, discovered=true, pending=63, waitingActive=0, protectedConflicts=0, waitingProto=63]")
    put(436,"MATCHED-QA PASS mode=candidate")
    return [l for t,l in sorted(rows,key=lambda r:r[0])]

class SettledTest(unittest.TestCase):
    def test_quiet_and_midnight(self):
        evidence=verify_settled(fixture())
        self.assertEqual(evidence["pre_samples"],3)
        self.assertEqual(evidence["dimensions"],["minecraft:overworld","minecraft:the_end"])
        self.assertEqual(evidence["during_samples"],8)
    def test_warmup_gate(self):
        for lines in (fixture()[1:], [l.replace("seconds=360","seconds=30") for l in fixture()]):
            with self.assertRaises(ValueError):verify_warmup(lines)
    def test_backlog_and_incomplete(self):
        for old,new in (("queuedDirty=0","queuedDirty=1"),("inactivePending=0","inactivePending=1"),("pendingSaveReviews=0","pendingSaveReviews=1"),
                        ("discovered=true","discovered=false"),("sourceErrors=0","sourceErrors=1"),
                        ("waitingActive=0","waitingActive=2"),("pending=63","pending=64"),
                        ("protectedConflicts=0","protectedConflicts=1")):
            lines=fixture();i=next(i for i,l in enumerate(lines) if old in l and "minecraft:overworld" in l)
            # First sample may precede the selected three; inject into the final sample instead.
            i=max(i for i,l in enumerate(lines) if old in l and "minecraft:overworld" in l)
            lines[i]=lines[i].replace(old,new)
            with self.subTest(old=old),self.assertRaises(ValueError):verify_settled(lines)
        lines=fixture();i=max(i for i,l in enumerate(lines) if "V4 archive minecraft:the_end" in l)
        del lines[i]
        with self.assertRaisesRegex(ValueError,"incomplete"):verify_settled(lines)
    def test_counter_change_and_sampling_gap(self):
        lines=fixture();i=max(i for i,l in enumerate(lines) if "V4 archive minecraft:overworld" in l)
        lines[i]=lines[i].replace("committed=6000","committed=6001")
        with self.assertRaisesRegex(ValueError,"counters changed"):verify_settled(lines)
        lines=[l for l in fixture() if not(any(l.startswith(stamp(t)) for t in (385,395,405)) and "V4 " in l)]
        with self.assertRaisesRegex(ValueError,"gap"):verify_settled(lines)
    def test_profile_command(self):
        template=(["/lib.jar"],[],["Main"])
        b=launch_command("/java",template,"baseline","settled")
        c=launch_command("/java",template,"candidate","settled")
        self.assertIn("-Dcartograph.qa.profile=settled",b)
        self.assertEqual([x for x in b if not x.startswith("-Dcartograph.qa.matched=")],[x for x in c if not x.startswith("-Dcartograph.qa.matched=")])
        self.assertNotIn("-Dcartograph.qa.profile=settled",launch_command("/java",template,"baseline"))
    def test_real_cold_log_rejected_if_present(self):
        path=Path("build/formal-shutdown-join/matched-run-01/candidate.log")
        if path.is_file():
            with self.assertRaisesRegex(ValueError,"warmup"):verify_settled(path.read_text(errors="replace").splitlines())
if __name__=="__main__":unittest.main()
