"""Prepare two cold QA copies from a stopped, already disposable game fixture."""
import argparse
import json
from pathlib import Path
import shutil
from preflight import compare, digest, SETTINGS, CANDIDATE, OBSERVER, MARKER

# Omit volatile logs and old map data. Other fixture files are copied unchanged.
SKIP_ROOT = {"saves", "logs", "crash-reports", "screenshots", ".mixin.out", "output"}
SKIP_WORLD = {"cartograph-v4-dev", "session.lock"}
SKIP_MOD = Path(CANDIDATE).name


def prepare(source, world, output, candidate, observer, candidate_sha, observer_sha):
    source, output, candidate, observer = map(Path, (source, output, candidate, observer))
    source, output = source.resolve(), output.resolve()
    if "build" not in source.parts or source.name != "game":
        raise ValueError("source must be an already disposable build/.../game fixture")
    if output.exists() or "build" not in output.parts or source in output.parents or output in source.parents:
        raise ValueError("output must be a new disjoint build directory")
    if Path(world).name != world or world in ("", ".", ".."):
        raise ValueError("invalid world folder")
    save=source/"saves"/world
    if not (save/"level.dat").is_file() or not (source/"mods"/SKIP_MOD).is_file():
        raise ValueError("missing source world or expected prior V4 jar")
    if any(p.is_symlink() for p in source.rglob("*")):
        raise ValueError("source symlinks not supported")
    if digest(candidate)[0]!=candidate_sha or digest(observer)[0]!=observer_sha:
        raise ValueError("reviewed artifact hash mismatch")
    baseline=output/"cartograph-matched-qa-baseline"
    trial=output/"cartograph-matched-qa-candidate"
    def ignore(folder,names):
        p=Path(folder)
        if p==source:return SKIP_ROOT & set(names)
        if p==source/"mods":return {SKIP_MOD} & set(names)
        return set()
    output.mkdir(parents=True)
    shutil.copytree(source,baseline,ignore=ignore)
    shutil.copytree(save,baseline/"saves"/"ControlledQA",
                    ignore=lambda folder,names: SKIP_WORLD & set(names) if Path(folder)==save else set())
    options=baseline/"options.txt"
    original=options.read_text(encoding="utf-8").splitlines()
    settings={**SETTINGS,"overrideWidth":"1024","overrideHeight":"640"}
    lines=[line for line in original if line.partition(":")[0] not in settings]
    lines.extend(f"{k}:{v}" for k,v in settings.items())
    options.write_text("\n".join(lines)+"\n",encoding="utf-8")
    (baseline/MARKER).write_text("disposable cold matched QA\n",encoding="utf-8")
    shutil.copy2(observer,baseline/OBSERVER)
    shutil.copytree(baseline,trial)
    shutil.copy2(candidate,trial/CANDIDATE)
    manifest=compare(baseline,trial,candidate_sha,observer_sha)
    manifest["source"]=str(source)
    manifest["source_world"]=world
    manifest["cold_map_cache"]=True
    (output/"fixture-manifest.json").write_text(json.dumps(manifest,indent=2)+"\n",encoding="utf-8")
    return {k:v for k,v in manifest.items() if k not in ("files","directories")}


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source")
    parser.add_argument("world")
    parser.add_argument("output")
    parser.add_argument("--candidate",required=True)
    parser.add_argument("--observer",required=True)
    parser.add_argument("--candidate-sha",required=True)
    parser.add_argument("--observer-sha",required=True)
    args=parser.parse_args()
    try:
        print(json.dumps(prepare(args.source,args.world,args.output,args.candidate,args.observer,
                                 args.candidate_sha,args.observer_sha),indent=2))
    except (OSError,ValueError) as exc:
        parser.exit(2,f"prepare failed (partial output retained for inspection): {exc}\n")


if __name__=="__main__":main()
