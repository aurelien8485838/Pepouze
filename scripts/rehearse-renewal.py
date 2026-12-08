#!/usr/bin/env python3
"""Offline multi-process scheduler rehearsal, synthetic producer only."""
import argparse
from contextlib import closing
from datetime import datetime, timedelta, timezone
import json
from pathlib import Path
import subprocess
import sys
import tempfile
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'filter-lab'))
import cycle
import schedule_cycle
import monitor_cycle
import registry as r

HASH=r.digest(b'continuity-rehearsal-v1')
def producer(family, at):
    return dict(family=family,as_of=at,publication='forbidden',signature='forbidden',
                admissible=False,candidate_ready=True), (family+':'+at).encode()

def worker(path,at,interrupt):
    def interrupted(f,a):
        if f=='security': raise KeyboardInterrupt()
        return producer(f,a)
    with closing(cycle.connect(path)) as db:
        cfg={f:(lambda:interrupted if interrupt else producer,HASH) for f in cycle.PERIOD}
        report=schedule_cycle.tick(db,cfg,clock=lambda:at)
        print(r.canonical(report))
        return schedule_cycle.exit_status(report)

def campaign():
    events=[]
    with tempfile.TemporaryDirectory(prefix='pepouz-continuity-') as tmp:
        path=Path(tmp)/'cycles.db'
        start=datetime(2026,1,1,tzinfo=timezone.utc)
        def stamp(i): return (start+timedelta(hours=6*i)).strftime('%Y-%m-%dT%H:%M:%SZ')
        def invoke(i,interrupt=False):
            args=[sys.executable,__file__,'--worker',str(path),'--at',stamp(i)]
            if interrupt: args.append('--interrupt')
            p=subprocess.run(args,capture_output=True,text=True,timeout=30)
            events.append(dict(slot=i,exit=p.returncode,result=json.loads(p.stdout) if p.returncode==0 or p.returncode==1 else None))
            return p
        def require(condition,reason):
            if not condition: raise RuntimeError(reason)
        for i in range(8):
            p=invoke(i)
            require(p.returncode==0,'normal tick failed')
        p=invoke(7)
        require(p.returncode==0 and all(x['state']=='skipped' for x in json.loads(p.stdout)['results']),'duplicate tick executed')
        p=invoke(8,True)
        require(p.returncode!=0,'interruption not detected')
        with closing(cycle.connect(path)) as db:
            report=monitor_cycle.inspect(db,stamp(8))
            require('unresolved_cycle' in next(x for x in report['families'] if x['family']=='security')['alerts'],'missing interruption alert')
            saved=db.execute("SELECT digest FROM latest WHERE family='security'").fetchone()[0]
        p=invoke(8)
        require(p.returncode==1,'unresolved cycle not refused')
        with closing(cycle.connect(path)) as db:
            require(db.execute("SELECT digest FROM latest WHERE family='security'").fetchone()[0]==saved,'retained candidate changed')
            cycle.abandon(db,'security',cycle.cycle_token('security',stamp(8)))
        require(invoke(9).returncode==0,'restart failed')
        with closing(cycle.connect(path)) as db:
            final=monitor_cycle.inspect(db,stamp(9))
            counts=dict(db.execute("SELECT family,count(*) FROM cycles WHERE state='ready' GROUP BY family"))
            require(counts=={'advertising':3,'security':9},'unexpected successful slot counts')
            for family in cycle.PERIOD:
                out=Path(tmp)/(family+'.bundle')
                receipt=cycle.export(db,family,out)
                require(r.digest(out.read_bytes())==receipt['sha256'],'export digest mismatch')
        return dict(schema='pepouz.continuity.rehearsal.v1',synthetic=True,simulated_hours=54,
                    ready_slots=counts,events=events,final_monitor=final,
                    qualification='not_assessed',publication='forbidden')

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--worker',type=Path)
    p.add_argument('--at')
    p.add_argument('--interrupt',action='store_true')
    a=p.parse_args()
    if a.worker: raise SystemExit(worker(a.worker,a.at,a.interrupt))
    print(json.dumps(campaign(),indent=2,sort_keys=True))
