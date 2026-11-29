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


class IdleGradleGuard:
    """Explicitly selected idle daemon only; reject any new build during a pair."""
    MARKER=re.compile(rb"Marking the daemon as (busy|idle),")
    def __init__(self,pid,proc=Path("/proc"),gradle_home=None):
        self.pid=pid
        self.proc=proc/str(pid)
        args=(self.proc/"cmdline").read_bytes().split(b"\0")
        if b"org.gradle.launcher.daemon.bootstrap.GradleDaemon" not in args:
            raise ValueError("allowed PID is not a Gradle daemon")
        i=args.index(b"org.gradle.launcher.daemon.bootstrap.GradleDaemon")
        version=args[i+1].decode() if i+1<len(args) else ""
        if not re.fullmatch(r"\d+(?:\.\d+)+",version):
            raise ValueError("invalid Gradle daemon version")
        self.args=args
        self.identity=self.start_time()
        self.log=(gradle_home or Path.home()/".gradle")/"daemon"/version/f"daemon-{pid}.out.log"
        with self.log.open("rb") as f:
            st=os.fstat(f.fileno())
            self.inode=(st.st_dev,st.st_ino)
            data=f.read()
            self.offset=f.tell()
        marks=self.MARKER.findall(data)
        if not marks or marks[-1]!=b"idle":
            raise ValueError("Gradle daemon idle state not proven")
        self.tail=b""
    def start_time(self):
        return (self.proc/"stat").read_text().rsplit(")",1)[1].split()[19]
    def verify(self):
        try:
            if self.start_time()!=self.identity or (self.proc/"cmdline").read_bytes().split(b"\0")!=self.args:
                raise ValueError("Gradle daemon identity changed")
        except FileNotFoundError:
            # Natural daemon exit is harmless; a reused PID is not.
            if self.proc.exists():raise ValueError("Gradle daemon identity unavailable")
        with self.log.open("rb") as f:
            st=os.fstat(f.fileno())
            if (st.st_dev,st.st_ino)!=self.inode or st.st_size<self.offset:
                raise ValueError("Gradle daemon log replaced or truncated")
            f.seek(self.offset)
            data=self.tail+f.read()
            self.offset=f.tell()
        if b"Marking the daemon as busy," in data or b"Executing build with daemon context" in data:
            raise ValueError("Gradle daemon started a build during QA")
        self.tail=data[-128:]

IDLE_GRADLE=None


def foreign_java(own_pid=None):
    pids = []
    if IDLE_GRADLE is not None:IDLE_GRADLE.verify()
    for f in Path("/proc").glob("[0-9]*/comm"):
        try:
            if f.read_text().strip() == "java" and int(f.parent.name) != own_pid:
                pid=int(f.parent.name)
                if IDLE_GRADLE is None or pid!=IDLE_GRADLE.pid:pids.append(pid)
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
    expected_dirs=set(manifest["directories"])
    if mode=="candidate":
        expected[CANDIDATE]=manifest["candidate_jar"]
        expected.update(manifest.get("candidate_cache_files",{}))
        expected_dirs.update(manifest.get("candidate_cache_directories",[]))
    if files!=expected or dirs!=expected_dirs:
        raise ValueError(f"{mode} changed from frozen manifest")


def read_args(path):
    return shlex.split(Path(path).read_text(),comments=True,posix=True)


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


def launch_command(java, template, mode, profile="cold"):
    if mode not in ("baseline","candidate"):
        raise ValueError("invalid QA mode")
    if profile not in ("cold","settled"):raise ValueError("invalid QA profile")
    cp,vm,game=template
    return [str(java),"-Xms512M","-Xmx4G","-XX:ActiveProcessorCount=3",
         "-Dcartograph.qa.matched="+mode,
         *(["-Dcartograph.qa.profile=settled"] if profile=="settled" else []),
         "-cp",os.pathsep.join(cp),*vm,*game,
         "--quickPlaySingleplayer","ControlledQA","--width","1024","--height","640"]


def run_one(root, mode, log_path, java, template, profile="cold"):
    gl=host_gate()
    log_path.with_suffix(".glxinfo.txt").write_text(gl)
    cmd=launch_command(java,template,mode,profile)
    p=None
    try:
        with log_path.open("xb") as f:
            p=subprocess.Popen(cmd,cwd=root,stdout=f,stderr=subprocess.STDOUT,start_new_session=True)
            limit=750 if profile=="settled" else 360
            deadline=time.monotonic()+limit
            while p.poll() is None:
                if time.monotonic()>deadline:
                    raise ValueError(f"client exceeded {limit}s deadline")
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
    lines=verify_log(log_path,code,mode)
    if profile=="settled":
        from settled import verify_warmup, verify_settled
        verify_warmup(lines)
        if mode=="candidate":
            evidence=verify_settled(lines)
            log_path.with_suffix(".settled.json").write_text(json.dumps(evidence,indent=2)+"\n")
    return lines


def run(args):
    manifest=json.loads(Path(args.manifest).read_text())
    roots={k:Path(manifest[k]) for k in ("baseline","candidate")}
    host_gate()
    warm=manifest.get("cold_map_cache") is False
    observed=preflight(roots["baseline"],roots["candidate"],manifest["candidate_jar"]["sha256"],manifest["files"][OBSERVER]["sha256"],warm=warm)
    keys=("files","directories","candidate_jar")
    if warm:keys+=("candidate_cache_files","candidate_cache_directories","candidate_cache_bytes")
    for key in keys:
        if observed[key]!=manifest[key]:
            raise ValueError("pair changed since preparation")
    output=Path(args.output).resolve()
    if any(output==r or r in output.parents or output in r.parents for r in roots.values()):
        raise ValueError("logs must be in a separate new directory")
    template=launch_template(args.classpath,args.vm_args,args.game_args)
    java=Path(args.java).resolve(strict=True)
    output.mkdir(parents=True)
    order=("candidate","baseline") if args.reverse else ("baseline","candidate")
    profile=getattr(args,"profile","cold")
    logs={}
    for mode in order:
        verify_frozen(roots[mode],manifest,mode)
        logs[mode]=run_one(roots[mode],mode,output/(mode+".log"),java,template,**({"profile":profile} if profile!="cold" else {}))
    result=compare(logs["baseline"],logs["candidate"])
    result["order"]=order
    result["profile"]=profile
    result["cold_map_cache"]=not warm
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
    parser.add_argument("--profile",choices=("cold","settled"),default="cold")
    parser.add_argument("--idle-gradle-pid",type=int,help="explicit idle daemon; any new build invalidates run")
    args=parser.parse_args()
    def interrupted(signum,frame):
        raise KeyboardInterrupt("QA interrupted")
    signal.signal(signal.SIGTERM,interrupted)
    global IDLE_GRADLE
    try:
        if args.idle_gradle_pid is not None:
            IDLE_GRADLE=IdleGradleGuard(args.idle_gradle_pid)
        print(json.dumps(run(args),indent=2))
    except (OSError,ValueError,subprocess.SubprocessError,KeyboardInterrupt) as exc:
        parser.exit(2,f"matched run stopped: {exc}\n")


if __name__=="__main__":main()
