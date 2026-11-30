"""Fail closed when the fixed warmup has not reached quiet acquisition.

Uses existing production periodic counters, not additional production probes.
This is sampled quiet acquisition, not proof that all work has stopped.
"""
import re

STAMP=re.compile(r"^\[(\d\d):(\d\d):(\d\d)\]")
CAPTURE=re.compile(r"V4 capture (\S+): Metrics\[(.*?)\] / Metrics\[(.*?)\]")
ARCHIVE=re.compile(r"V4 archive (\S+): ArchiveProgress\[(.*?)\]")
PRESSURE=re.compile(r"V4 collection pressure \d+ \| columns \d+ \| archive batch \d+ \| queued (\d+)")
WARMUP=360


def clock(line):
    m=STAMP.match(line)
    if not m:raise ValueError("missing QA timestamp")
    h,m,s=map(int,m.groups())
    return 3600*h+60*m+s


def elapsed(a,b):
    return (b-a)%86400


def fields(text):
    return dict(re.findall(r"(\w+)=([^,]*)(?:, |$)",text))


def verify_warmup(lines):
    announced=[l for l in lines if "MATCHED-QA warmup seconds=" in l]
    starts=[clock(l) for l in lines if "MATCHED-QA begin stage=0 name=null" in l]
    first=[clock(l) for l in lines if "MATCHED-QA begin stage=1 name=world-first" in l]
    if len(announced)!=1 or not announced[0].strip().endswith("seconds=360") or len(starts)!=1 or len(first)!=1:
        raise ValueError("settled warmup markers missing or duplicate")
    if not WARMUP-1<=elapsed(starts[0],first[0])<=WARMUP+5:
        raise ValueError("settled warmup elapsed time mismatch")


def verify_settled(lines):
    verify_warmup(lines)
    samples=[]; current=None; begin=None; end=None; windows={}
    for line in lines:
        if "MATCHED-QA begin stage=1 name=world-first" in line:begin=clock(line)
        for stage,name in ((1,"world-first"),(3,"second"),(5,"world-return")):
            if f"MATCHED-QA begin stage={stage} name={name}" in line:windows[name]=[clock(line)]
            if f"MATCHED-QA result phase={name} " in line:windows.setdefault(name,[]).append(clock(line))
        if "MATCHED-QA PASS mode=candidate" in line:
            end=clock(line);break
        if m:=PRESSURE.search(line):
            current={"time":clock(line),"queued":int(m[1]),"capture":{},"archive":{}}
            samples.append(current)
        elif current is not None:
            if m:=CAPTURE.search(line):
                if m[1] in current["capture"]:raise ValueError("duplicate capture counter")
                current["capture"][m[1]]={**fields(m[2]),**{"pump_"+k:v for k,v in fields(m[3]).items()}}
            if m:=ARCHIVE.search(line):
                if m[1] in current["archive"]:raise ValueError("duplicate archive counter")
                current["archive"][m[1]]=fields(m[2])
    if begin is None or end is None:raise ValueError("settled measurement bounds missing")
    pre=[s for s in samples if 0<elapsed(s["time"],begin)<=60]
    during=[s for s in samples if elapsed(begin,s["time"])<=elapsed(begin,end)]
    if len(pre)<3 or not during:raise ValueError("insufficient quiet counter samples")
    selected=pre[-3:]+during
    if elapsed(selected[-1]["time"],end)>25 or any(elapsed(a["time"],b["time"])>25 for a,b in zip(selected,selected[1:])):
        raise ValueError("gap in quiet counter sampling")
    for name in ("world-first","second","world-return"):
        bounds=windows.get(name,[])
        if len(bounds)!=2 or not any(elapsed(bounds[0],s["time"])<=elapsed(*bounds) for s in during):
            raise ValueError("no quiet sample in "+name)
    dims=set(selected[0]["capture"])
    if "minecraft:overworld" not in dims:raise ValueError("overworld counters missing")
    stable=None
    for s in selected:
        if set(s["capture"])!=dims or set(s["archive"])!=dims:
            raise ValueError("incomplete or changing dimension counters")
        fingerprint={}
        for dim in dims:
            c,a=s["capture"][dim],s["archive"][dim]
            try:
                if int(c["queuedDirty"]) or int(c.get("pendingSaveReviews","0")) or int(c.get("pendingCacheReviews","0")) or int(c["inactivePending"]) or int(a["sourceErrors"]) or int(a["protectedConflicts"]) or a["discovered"]!="true" or int(a["waitingActive"]) or int(a["pending"])!=int(a["waitingProto"]):
                    raise ValueError("collection not settled: "+dim)
                fingerprint[dim]=(int(c["active"]),int(c["dirtyStarts"]),int(a["committed"]))
            except (KeyError,ValueError) as ex:
                raise ValueError("unsettled or invalid counter sample: "+dim) from ex
        if stable is not None and stable!=fingerprint:raise ValueError("active or acquisition counters changed during quiet window")
        stable=fingerprint
    return {"sample_count":len(selected),"pre_samples":3,"during_samples":len(during),"dimensions":sorted(dims),
            "first_sample":selected[0]["time"],"last_sample":selected[-1]["time"],
            "stable_counters":stable,"note":"Sampled quiet acquisition; periodic review and proto deferral are allowed, not a proof of zero background work."}
