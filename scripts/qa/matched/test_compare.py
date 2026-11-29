import unittest
from compare import compare, parse, PHASES


def fixture(mode, renderer="NVIDIA GeForce RTX 3050"):
    config=f"MATCHED-QA config mode={mode} renderer={renderer} render=32 sim=12 fps=60 vsync=false"
    rows=[config]
    for p in PHASES:
        rows.append(f"MATCHED-QA result phase={p} seconds=20.1 frameN=1000 frameMeanMs=20 "
                    "frameP95Ms=30 frameP99Ms=40 frameMaxMs=55 tickN=350 tickMeanMs=25 "
                    "tickP95Ms=45 tickP99Ms=55 tickMaxMs=90 ticksOver50=5")
    return rows+[f"MATCHED-QA PASS mode={mode}"]


class CompareTest(unittest.TestCase):
    def test_matching(self):
        result=compare(fixture("baseline"),fixture("candidate"))
        self.assertEqual(result["phases"]["second"]["candidate_fps_estimate"],50)
        self.assertEqual(result["phases"]["second"]["frameMeanMs"]["delta_ms"],0)

    def test_different_config(self):
        with self.assertRaises(ValueError): compare(fixture("baseline"),fixture("candidate", "llvmpipe"))

    def test_incomplete_and_failure(self):
        rows=fixture("baseline")
        for bad in (rows[:-1],rows+["MATCHED-QA FAIL"],rows[:2]+rows[3:],
                    rows[:2]+rows[1:], [rows[0],rows[2],rows[1],*rows[3:]]):
            with self.subTest(bad=bad), self.assertRaises(ValueError): parse(bad,"baseline")

    def test_invalid_values(self):
        rows=fixture("candidate")
        for before,after in (("frameN=1000","frameN=0"),("frameMeanMs=20","frameMeanMs=nan"),
                             ("tickP95Ms=45","tickP95Ms=100"),("ticksOver50=5","ticksOver50=351")):
            bad=[r.replace(before,after) for r in rows]
            with self.subTest(after=after),self.assertRaises(ValueError): parse(bad,"candidate")


if __name__=="__main__": unittest.main()
