"""Freeze a warm pair from a stopped disposable candidate; preserve its derived cache."""
import argparse
import json
from pathlib import Path
import shutil
from preflight import inventory,compare,CACHE,CANDIDATE,OBSERVER,MARKER,WORLD
from prepare import SKIP_ROOT
from run_pair import verify_log

def prepare_warm(source,output,log):
    source,output,log=map(Path,(source,output,log))
    if source.is_symlink() or output.exists():raise ValueError("source symlink or output already exists")
    source,output,log=source.resolve(),output.resolve(),log.resolve()
    if "build" not in source.parts or source.name!="cartograph-matched-qa-candidate" or "build" not in output.parts or source in output.parents or output in source.parents:
        raise ValueError("require stopped disposable candidate and new disjoint build directory")
    verify_log(log,0,"candidate")
    _,files,dirs,_=inventory(source)
    if CANDIDATE not in files or CACHE not in dirs:raise ValueError("source candidate/cache missing")
    baseline=output/"cartograph-matched-qa-baseline"
    candidate=output/"cartograph-matched-qa-candidate"
    save=source/WORLD
    def ignore(folder,names):
        path=Path(folder)
        if path==source:return (SKIP_ROOT-{"saves"})&set(names)
        if path==save:return {"session.lock","cartograph-v4-dev"}&set(names)
        if path==source/"mods":return {Path(CANDIDATE).name}&set(names)
        return set()
    output.mkdir(parents=True)
    shutil.copytree(source,baseline,ignore=ignore)
    (baseline/MARKER).write_text("disposable warm matched QA\n")
    shutil.copytree(baseline,candidate)
    shutil.copy2(source/CANDIDATE,candidate/CANDIDATE)
    shutil.copytree(source/CACHE,candidate/CACHE)
    manifest=compare(baseline,candidate,files[CANDIDATE]["sha256"],files[OBSERVER]["sha256"],warm=True)
    # No cache substitution or accidental change to any saved input.
    if manifest["candidate_cache_files"]!={p:v for p,v in files.items() if p.startswith(CACHE+"/")}:
        raise ValueError("warm source cache mismatch")
    for p,v in files.items():
        if p.startswith(WORLD+"/") and p!=WORLD+"/session.lock" and not p.startswith(CACHE+"/"):
            if manifest["files"].get(p)!=v:raise ValueError("source world mismatch: "+p)
    _,after,after_dirs,_=inventory(source)
    if after!=files or after_dirs!=dirs:raise ValueError("source changed during warm copy")
    manifest.update(cold_map_cache=False,source=str(source),source_log=str(log))
    (output/"fixture-manifest.json").write_text(json.dumps(manifest,indent=2)+"\n")
    return {k:v for k,v in manifest.items() if k not in ("files","directories","candidate_cache_files","candidate_cache_directories")}

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("source");p.add_argument("output");p.add_argument("log")
    a=p.parse_args()
    try:print(json.dumps(prepare_warm(a.source,a.output,a.log),indent=2))
    except (ValueError,OSError) as e:p.exit(2,f"warm preparation failed; retain partial output: {e}\n")
if __name__=="__main__":main()
