import orbsim,sys,statistics as S
def agg(cfg,ov=None,seeds=4,secs=50):
    rows=[]
    for lv in ('EASY','NORMAL','HARD'):
        for sd in range(1,seeds+1):
            for v0 in (0.0,(orbsim.LEVELS[lv][2]-orbsim.BASE)*orbsim.LEVELS[lv][1]+60):
                rows.append(orbsim.run(cfg,lv,sd,v0,secs,overrides=ov))
    m=lambda k:S.mean(r[k] for r in rows)
    return dict(lost=sum(r['lost'] for r in rows),gap=m('gapavg'),gmin=min(r['gapmin'] for r in rows),close=m('close'),mid=m('mid'),far=m('far'),
      beside=m('beside'),passes=sum(r['passes'] for r in rows),rate_hi=m('rate_hi'),devnear=m('devnear'),rmax=max(r['rmax'] for r in rows),
      amax=max(r['amax'] for r in rows),tn=m('tn'),tf=m('tf'),wedges=sum(r['wedges'] for r in rows),startles=sum(r['startles'] for r in rows),n=len(rows))
CASES=[("cur","cur",None),("lure_old","new",dict(lure_rmin=0.85)),
("nowait","new",dict(lure_rmin=0.97,abort=1.35,lure_gap=1.0,lure_max=4.0)),
("nowait_nomood","new",dict(lure_rmin=1.0,abort=1.5,lure_gap=1.1,lure_max=3.0)),
]
if __name__=="__main__":
  for name,cfg,ov in CASES:
      print(name,{k:round(v,2) for k,v in agg(cfg,ov).items()})
