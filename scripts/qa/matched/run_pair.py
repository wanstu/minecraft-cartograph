"""Run an already prepared matched pair sequentially on an isolated native display."""
import argparse
import json
import os
from pathlib import Path
import re
import shlex
import signal
import subprocess
import time

from preflight import compare as preflight, inventory, CANDIDATE, OBSERVER
from compare import compare

MIN_AVAILABLE_KIB = 5 * 1024 * 1024
SOFTWARE = re.compile(r"llvmpipe|softpipe|software rasterizer|swrast", re.I)


def foreign_java(own_pid=None):
    pids = []
    for f in Path("/proc").glob("[0-9]*/comm"):
        try:
            if f.read_text().strip() == "java" and int(f.parent.name) != own_pid:
                pids.append(int(f.parent.name))
        except (FileNotFoundError, ProcessLookupError):
            pass
    return pids


def host_gate():
    for key in ("JAVA_TOOL_OPTIONS","JDK_JAVA_OPTIONS","_JAVA_OPTIONS"):
        if os.environ.get(key,"").strip():
            raise ValueError(f"implicit JVM options rejected: {key}")
    pids = foreign_java()
    if pids:
        raise ValueError(f"other Java processes present: {pids}")
    match = re.search(r"^MemAvailable:\s+(\d+) kB$", Path("/proc/meminfo").read_text(), re.M)
    if not match or int(match[1]) < MIN_AVAILABLE_KIB:
        raise ValueError("less than 5 GiB available memory for 4 GiB JVM")
    display_number=os.environ.get("CARTOGRAPH_QA_DISPLAY_NUMBER","139")
    if not re.fullmatch(r"13[0-9]|14[0-9]",display_number) or os.environ.get("DISPLAY") != ":"+display_number or not os.environ.get("XAUTHORITY"):
        raise ValueError("private authenticated native display required")
    if os.environ.get("LIBGL_ALWAYS_SOFTWARE") not in (None, "", "0"):
        raise ValueError("software GL forced")
    gl = subprocess.run(["glxinfo","-B"],capture_output=True,text=True,check=True,timeout=10).stdout
    if not re.search(r"Accelerated:\s+yes",gl) or SOFTWARE.search(gl):
        raise ValueError("native GPU acceleration not verified")
    return gl


def verify_frozen(root, manifest, mode):
    _, files, dirs, _ = inventory(root)
    expected=dict(manifest["files"])
    if mode=="candidate":
        expected[CANDIDATE]=manifest["candidate_jar"]
    if files!=expected or dirs!=set(manifest["directories"]):
        raise ValueError(f"{mode} changed from frozen manifest")


def read_args(path):
    return shlex.split(Path(path).read_text(),comments=False,posix=True)


def launch_template(classpath, vm_args, game_args):
    cp = [x for x in Path(classpath).read_text().strip().split(os.pathsep)
          if "/runner/build/classes/" not in x and "/runner/build/resources/" not in x]
    if not cp or not all(Path(p).is_absolute() and Path(p).exists() for p in cp):
        raise ValueError("missing native classpath entries")
    if any("/cartograph" in p.lower() or "/minecraft-cartograph" in p.lower() for p in cp):
        raise ValueError("Cartograph must be loaded only from fixture mods")
    vm, game = read_args(vm_args), read_args(game_args)
    if any(x.startswith(("-Xmx","-Xms","-XX:ActiveProcessorCount","-Dcartograph.","@"))
           for x in vm):
        raise ValueError("conflicting VM arguments")
    if game.count("--gameDir")!=1 or game[game.index("--gameDir")+1]!=".":
        raise ValueError("native launcher must use current game directory")
    if any(x in game for x in ("--quickPlaySingleplayer","--quickPlayMultiplayer","--quickPlayRealms","--width","--height")):
        raise ValueError("conflicting launch arguments")
    return cp, vm, game


def verify_log(path, code, mode):
    if code!=0:
        raise ValueError(f"{mode} client exit={code}")
    log=Path(path).read_text(errors="replace")
    if log.rfind("All dimensions are saved") <= log.rfind("MATCHED-QA PASS"):
        raise ValueError(f"{mode} final save not observed")
    if re.search(r"MATCHED-QA FAIL|\bFATAL\b|Crash report saved|V4 .*?(?:sourceErrors=[1-9]\d*|protectedConflicts=[1-9]\d*)", log):
        raise ValueError(f"{mode} logged a critical QA error")
    from compare import parse
    config, _ = parse(log.splitlines(),mode)
    if SOFTWARE.search(config[0]) or config[1:] != ("32","12","60","false"):
        raise ValueError(f"{mode} actual GPU or runtime settings mismatch: {config}")
    return log.splitlines()


def launch_command(java, template, mode):
    if mode not in ("baseline","candidate"):
        raise ValueError("invalid QA mode")
    cp,vm,game=template
    return [str(java),"-Xms512M","-Xmx4G","-XX:ActiveProcessorCount=3",
         "-Dcartograph.qa.matched="+mode,
         "-cp",os.pathsep.join(cp),*vm,*game,
         "--quickPlaySingleplayer","ControlledQA","--width","1024","--height","640"]


def run_one(root, mode, log_path, java, template):
    gl=host_gate()
    log_path.with_suffix(".glxinfo.txt").write_text(gl)
    cmd=launch_command(java,template,mode)
    p=None
    try:
        with log_path.open("xb") as f:
            p=subprocess.Popen(cmd,cwd=root,stdout=f,stderr=subprocess.STDOUT,start_new_session=True)
            deadline=time.monotonic()+360
            while p.poll() is None:
                if time.monotonic()>deadline:
                    raise ValueError("client exceeded 360s deadline")
                if foreign_java(p.pid):
                    raise ValueError("foreign Java process appeared during QA")
                time.sleep(1)
            code=p.returncode
    finally:
        if p is not None and p.poll() is None:
            os.killpg(p.pid,signal.SIGTERM)
            try:p.wait(timeout=15)
            except subprocess.TimeoutExpired:
                os.killpg(p.pid,signal.SIGKILL)
                p.wait()
    return verify_log(log_path,code,mode)


def run(args):
    manifest=json.loads(Path(args.manifest).read_text())
    roots={k:Path(manifest[k]) for k in ("baseline","candidate")}
    host_gate()
    observed=preflight(roots["baseline"],roots["candidate"],manifest["candidate_jar"]["sha256"],manifest["files"][OBSERVER]["sha256"])
    for key in ("files","directories","candidate_jar"):
        if observed[key]!=manifest[key]:
            raise ValueError("pair changed since preparation")
    output=Path(args.output).resolve()
    if any(output==r or r in output.parents or output in r.parents for r in roots.values()):
        raise ValueError("logs must be in a separate new directory")
    template=launch_template(args.classpath,args.vm_args,args.game_args)
    java=Path(args.java).resolve(strict=True)
    output.mkdir(parents=True)
    order=("candidate","baseline") if args.reverse else ("baseline","candidate")
    logs={}
    for mode in order:
        verify_frozen(roots[mode],manifest,mode)
        logs[mode]=run_one(roots[mode],mode,output/(mode+".log"),java,template)
    result=compare(logs["baseline"],logs["candidate"])
    result["order"]=order
    result["note"]+=" One matched pair, not reversed-order or long-term acceptance."
    (output/"comparison.json").write_text(json.dumps(result,indent=2)+"\n")
    return result


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest")
    parser.add_argument("output")
    parser.add_argument("--java",required=True)
    parser.add_argument("--classpath",required=True)
    parser.add_argument("--vm-args",required=True)
    parser.add_argument("--game-args",required=True)
    parser.add_argument("--reverse",action="store_true")
    args=parser.parse_args()
    def interrupted(signum,frame):
        raise KeyboardInterrupt("QA interrupted")
    signal.signal(signal.SIGTERM,interrupted)
    try: print(json.dumps(run(args),indent=2))
    except (OSError,ValueError,subprocess.SubprocessError,KeyboardInterrupt) as exc:
        parser.exit(2,f"matched run stopped: {exc}\n")


if __name__=="__main__":main()
