import os, importlib, math
P=importlib.import_module(os.environ.get('PORT','port2'))
from port import hypot
def mk(trees):
    s=P.Sim('EASY'); s.foIntro=False; s.trees=trees
    s.x=10.0; s.z=-20.0; s.heading=0.0     # the runner passes well to the side, like the existing tests
    s.phase='RUNNING'; return s
def e_of(s,t):
    return math.sqrt(((s.fox-t.x)/(t.rx+P.FOLLOW_CLEAR))**2+((s.foz-t.z)/(t.rz+P.FOLLOW_CLEAR))**2)

# A: the orb sits in the cusp of two overlapping clearance ellipses, heading into it
t1=P.Tree(0.0,-40.0,1.0,'a'); t2=P.Tree(3.0,-40.0,1.0,'b')
print('radii', round(t1.rx,3), round(t2.rx,3), 'edge sum', round(t1.rx+t2.rx+2*P.FOLLOW_CLEAR,3), 'centres', 3.0)
s=mk([t1,t2])
# find the cusp on the runner's side (z > -40)
E1=t1.rx+P.FOLLOW_CLEAR; E2=t2.rx+P.FOLLOW_CLEAR
x=(3.0**2+E1**2-E2**2)/(2*3.0); zoff=math.sqrt(max(0,E1**2-x**2))
s.fox=x; s.foz=-40.0+zoff; s.foh=0.0; s.fov=P.BASE_SPEED; s.foStuckT=0.0; s.foPx=s.fox; s.foPz=s.foz
x0,z0=s.fox,s.foz; worst=9; t_free=None
for i in range(150):
    P.step(s,0.0,1/60)
    worst=min(worst,e_of(s,t1),e_of(s,t2))
    if t_free is None and hypot(s.fox-x0,s.foz-z0)>3.0: t_free=(i+1)/60
print('A cusp:', 'start',(round(x0,2),round(z0,2)),'moved',round(hypot(s.fox-x0,s.foz-z0),2),'m in 2.5 s; first >3 m after',t_free,'s; min e',round(worst,3),'events',s.events)

# B: a closed gap dead ahead of the orb
for gapw in (3.0,3.4,3.8):
    t1=P.Tree(0.0,-45.0,1.0,'a'); t2=P.Tree(gapw,-45.0,1.0,'b')
    s=mk([t1,t2]); s.fox=gapw/2; s.foz=-30.0; s.foh=0.0; s.fov=P.BASE_SPEED; s.foStuckT=0.0; s.foPx=s.fox; s.foPz=s.foz
    worst=9; passed=None
    for i in range(480):
        P.step(s,0.0,1/60); 
        if s.phase!='RUNNING': break
        worst=min(worst,e_of(s,t1),e_of(s,t2))
        if passed is None and s.foz<-48.0: passed=(i+1)/60
    print('B gap',gapw,'passed z=-48 at',passed,'s; min e',round(worst,3),'contacts',s.contacts,'events',s.events[:4], 'phase',s.phase)
