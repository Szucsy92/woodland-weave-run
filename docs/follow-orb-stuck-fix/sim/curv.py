import sys, os, random, math, importlib
P=importlib.import_module(os.environ.get('PORT','port'))
from port import hypot, atan2, wrap_pi, LEVELS
def run(seed,diff,secs=60.0):
    rng=random.Random(seed); s=P.Sim(diff); s.begin(rng)
    pool=P.trees_around(0,-60,LEVELS[diff][0],40); dt=1/60; lag=0.0; hist=[]
    tot=0.0; sat=0.0; n=0; move=0; paths=0.0; px,pz=None,None
    for f in range(int(secs/dt)):
        if f%15==0: s.trees=[t for t in pool if (t.x-s.x)**2+(t.z-s.z)**2<70*70 or (t.x-s.fox)**2+(t.z-s.foz)**2<70*70]
        hist.append((s.elapsed,s.fox,s.foz)); j=len(hist)-1
        while j>0 and s.elapsed-hist[j][0]<0.5: j-=1
        tx,tz=hist[j][1],hist[j][2]
        bearing=wrap_pi(atan2(-(tx-s.x),-(tz-s.z))-s.heading); want=max(-1,min(1,bearing*3.2))
        if s.foIntro: want=0.0
        lag+=(-want-lag)*0.35; P.step(s,max(-1,min(1,lag)),dt)
        if not s.foIntro and s.elapsed>20:
            n+=1; tot+=abs(s.foOmega); sat+= 1 if abs(s.foOmega)>1.5 else 0
            if px is not None: paths+=hypot(s.fox-px,s.foz-pz)
            px,pz=s.fox,s.foz
        if s.phase=='LOST': break
    return tot/max(n,1), sat/max(n,1), paths/max(n*dt,1e-9)
if __name__=='__main__':
    diff=sys.argv[1]; N=int(sys.argv[2]); r=[run(sd,diff) for sd in range(100,100+N)]
    print(os.environ.get('PORT'),'SLACK',os.environ.get('SLACK'),'RHOK',os.environ.get('RHOK'),'mean|omega| %.3f'%(sum(x[0] for x in r)/N),'saturated(>1.5) %.3f'%(sum(x[1] for x in r)/N),'mean orb speed %.2f'%(sum(x[2] for x in r)/N))
