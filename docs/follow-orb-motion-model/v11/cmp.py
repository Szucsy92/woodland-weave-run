import orbsim,sys,statistics as S
def agg(cfg,ov=None,seeds=3,secs=50):
    rows=[]
    for lv in ('EASY','NORMAL','HARD'):
        for sd in range(1,seeds+1):
            for v0 in (0.0,(orbsim.LEVELS[lv][2]-orbsim.BASE)*orbsim.LEVELS[lv][1]+60):
                rows.append(orbsim.run(cfg,lv,sd,v0,secs,overrides=ov))
    m=lambda k:S.mean(r[k] for r in rows)
    return dict(lost=sum(r['lost'] for r in rows),gap=m('gapavg'),gmin=min(r['gapmin'] for r in rows),close=m('close'),mid=m('mid'),far=m('far'),
      beside=m('beside'),abr=max(r['abreast'] for r in rows),passes=sum(r['passes'] for r in rows),rate_hi=m('rate_hi'),devnear=m('devnear'),rmax=max(r['rmax'] for r in rows),
      amax=max(r['amax'] for r in rows),tn=m('tn'),tf=m('tf'),wedges=sum(r['wedges'] for r in rows),startles=sum(r['startles'] for r in rows),n=len(rows))
B3=dict(b3=True,mood=False,cone=True,zig0=9.0,zig1=10.0,rmin=0.95,rmax=1.22,flee_in=1.4,flee_out=1.9,wind_in=20.0,wind_out=17.0,g_wind=19.0,g_drift=1.3,g_flee=20.0,wa_flee=2.0,hard=1.0,startle=0.0,track=0.55)
N=dict(B3,cone=False,hard=0.0,wa_flee=1.0)
CASES=[("N_drift1.1","new",dict(N,g_drift=1.1,flee_in=1.25,flee_out=1.7)),("N_drift1.0_rmin.93","new",dict(N,g_drift=1.0,flee_in=1.2,flee_out=1.6,rmin=0.93)),("N_wa1.6","new",dict(N,g_drift=1.1,flee_in=1.25,flee_out=1.7,wa_flee=1.6))
]
if __name__=="__main__":
  for name,cfg,ov in CASES:
      print(name,{k:round(v,2) for k,v in agg(cfg,ov).items()})
