# Faithful Python port of the Follow-mode parts of Simulation.kt (for reproducing orb stuck bugs).
import math, random, os
from math import sin, cos, hypot, atan2, sqrt, floor, ceil, pi as PI
M = 0xFFFFFFFF
def hsh(x, z, salt=0):
    h = (x * 374761393 + z * 668265263 + salt * 982451653) & M
    h = ((h ^ (h >> 13)) * 1274126177) & M
    return ((h ^ (h >> 16)) & M) / 4294967295.0
assert abs(hsh(1,2,3) - 0.3958342600138472) < 1e-12, hsh(1,2,3)
assert abs(hsh(-5,17,9) - 0.7275680230761804) < 1e-12

CELL=6.0; RADIUS=13
BASE_SPEED=8.4; FREEROAM_TURN=1.5
FOLLOW_START=14.0; FOLLOW_GAP=15.0; FOLLOW_FAIL=38.0; FOLLOW_CATCH=8.0; FOLLOW_CATCH_COOLDOWN=3.0
FOLLOW_DART_MIN=0.6; FOLLOW_TURN_RATE=1.9; FOLLOW_TURN_ACCEL=4.5; FOLLOW_SWING=5.5; FOLLOW_CLEAR=0.70
FOLLOW_STUCK_CHECK=0.5; FOLLOW_LOOP_CHECK=3.0; FOLLOW_LOOP_RATIO=0.2; FOLLOW_ESCAPE_TIME=1.0
FOLLOW_BEHIND=9.0; FOLLOW_SIDE=4.0; FOLLOW_PASS=2.4; FOLLOW_INTRO_TIME=2.57
FOLLOW_BESIDE_FROM=0.5; FOLLOW_BESIDE_TO=1.35; FOLLOW_SHOW=1.0
FREEZER_SLOW=0.55
FOLLOW_PINCH_SLACK=float(os.environ.get('SLACK','0.8'))
FOLLOW_PINNED_FRACTION=0.15
RHOK=float(os.environ.get('RHOK','1.0'))
LEVELS={'EASY':(0.57,140.0,14.5),'NORMAL':(0.66,95.0,17.0),'HARD':(0.75,70.0,19.5)}
GIRTH=[0.8,0.9,1.15]; RAD=[0.827,0.485,0.914]; PLAYER_R=0.16

class Tree:
    __slots__=('x','z','scale','id','rx','rz')
    def __init__(s,x,z,scale,id_):
        s.x=x;s.z=z;s.scale=scale;s.id=id_
        xi=floor(x); zi=floor(z)
        sp=min(2,max(0,int(hsh(xi,zi,200)*3.0)))
        s.rx=RAD[sp]*GIRTH[sp]*scale*(0.86+hsh(xi,zi,310)*0.30)+PLAYER_R
        s.rz=RAD[sp]*GIRTH[sp]*scale*(0.86+hsh(xi,zi,311)*0.30)+PLAYER_R

def trees_around(cx,cz,keep,radius=RADIUS):
    out=[]
    for i in range(-radius,radius+1):
        for j in range(-radius,radius+1):
            gx=cx+i; gz=cz+j
            if hsh(gx,gz)>keep: continue
            x=gx*CELL+hsh(gx,gz,1)*CELL; z=gz*CELL+hsh(gx,gz,2)*CELL
            if x*x+z*z<144: continue
            out.append(Tree(x,z,0.75+hsh(gx,gz,3)*0.9,f"{gx}:{gz}"))
    return out

def wrap_pi(a):
    while a>PI: a-=2*PI
    while a<-PI: a+=2*PI
    return a

def follow_curve(plan,t,ph):
    if plan==1: return 0.80*sin(0.55*t+ph)+0.25*sin(1.30*t+ph*1.7)
    if plan==2: return 0.70*sin(0.18*t+ph)+0.35*sin(0.47*t+ph*0.6)+0.10*sin(1.7*t)
    if plan==3:
        v=sin(0.21*t+ph*1.3); return 0.15*sin(0.9*t+ph)+0.95*v*v*v
    return 0.45*sin(0.31*t+ph)+0.30*sin(0.77*t+ph*0.5)+0.18*sin(1.9*t+ph*1.9)

class Sim:
    def __init__(s,diff='EASY'):
        s.diff=diff; s.x=s.z=s.heading=s.distance=s.elapsed=0.0
        s.pushX=s.pushZ=0.0; s.trees=[]; s.powerUp=None; s.hits=0; s.cooldown=0.0; s.lastTree=''
        s.fox=0.0;s.foz=-FOLLOW_START;s.foh=0.0;s.fov=BASE_SPEED;s.foOmega=0.0
        s.foKick=-1.0;s.foCool=0.0;s.foSnap=0.0
        s.foIntro=False;s.foKicked=False;s.foIntroT=0.0;s.foLane=0.0;s.foLat0=0.0
        s.foStuckT=0.0;s.foPx=0.0;s.foPz=-FOLLOW_START;s.foFrozen=False
        s.foBias=1.0;s.foBiasT=0.0;s.foEscapeT=0.0
        s.foLoopT=0.0;s.foLoopX=0.0;s.foLoopZ=0.0;s.foLoopPath=0.0
        s.foPlan=0;s.foPhase=0.0; s.cleared=set(); s.clearedAt={}
        s.phase='RUNNING'; s.contacts=0; s.events=[]
    def begin(s,rng):
        s.foPlan=(s.foPlan+1+rng.randrange(3))%4
        s.foPhase=rng.random()*2*PI
        side=1.0 if rng.random()<0.5 else -1.0
        s.foLat0=side*(FOLLOW_SIDE+(rng.random()-0.5))
        s.fox=s.x+s.foLat0; s.foz=s.z+FOLLOW_BEHIND; s.foh=s.heading; s.fov=BASE_SPEED
        s.foLane=-side*rng.random()*2.0; s.foIntro=True

def run_pace(s):
    mx=LEVELS[s.diff][2]; ac=LEVELS[s.diff][1]
    return min(mx,BASE_SPEED+s.distance/ac)*(FREEZER_SLOW if s.powerUp=='FREEZER' else 1.0)

def trunk_stands(s,tree):
    if tree.id not in s.cleared: return True
    at=s.clearedAt.get(tree.id)
    return at is not None and s.elapsed<at

def near_trees(s,x,z,r):
    r2=r*r
    return [t for t in s.trees if (t.x-x)**2+(t.z-z)**2<=r2]

def orb_clearance(s,h,rng_):
    dx=-sin(h); dz=-cos(h); rxv=cos(h); rzv=-sin(h); clear=rng_
    for t in s.trees:
        if not trunk_stands(s,t): continue
        rx=t.x-s.fox; rz=t.z-s.foz
        ahead=rx*dx+rz*dz
        if ahead<=0.6 or ahead>=clear: continue
        lat=rx*rxv+rz*rzv
        if abs(lat)<max(t.rx,t.rz)+0.7: clear=ahead
    return clear

def orb_dart(s,minTurn,maxDev=1.75,awayW=3.0):
    away=atan2(-(s.fox-s.x),-(s.foz-s.z)); best=away; bs=-1e9
    for k in range(-12,12):
        h=s.foh+k*(PI/12); dev=abs(wrap_pi(h-away))
        if dev>maxDev or abs(wrap_pi(h-s.foh))<minTurn: continue
        sc=orb_clearance(s,h,14.0)-dev*awayW
        if sc>bs: bs=sc; best=h
    s.foSnap=wrap_pi(best-s.foh); s.foOmega=0.0
    s.foBias=1.0 if s.foSnap>=0 else -1.0; s.foBiasT=1.2

def keep_once(s):
    for t in s.trees:
        if not trunk_stands(s,t): continue
        ddx=s.fox-t.x; ddz=s.foz-t.z
        if ddx*ddx+ddz*ddz>25.0: continue
        ax=t.rx+FOLLOW_CLEAR; az=t.rz+FOLLOW_CLEAR
        if ddx==0.0 and ddz==0.0: ddx=0.01*cos(s.foh); ddz=-0.01*sin(s.foh)
        e=sqrt((ddx/ax)**2+(ddz/az)**2)
        if e>=1.0: continue
        s.contacts+=1
        s.fox=t.x+ddx/e; s.foz=t.z+ddz/e
        dl=hypot(ddx,ddz); ux=ddx/dl; uz=ddz/dl
        vx=-sin(s.foh)*s.fov; vz=-cos(s.foh)*s.fov
        vn=vx*ux+vz*uz
        if vn<0:
            vx-=vn*ux; vz-=vn*uz
            if hypot(vx,vz)<0.2*s.fov:
                tx=-uz; tz=ux
                sign=1.0 if (-tx*cos(s.foh)+tz*sin(s.foh))*s.foBias>=0 else -1.0
                target=atan2(-(tx*sign),-(tz*sign))
            else: target=atan2(-vx,-vz)
            s.foh+=wrap_pi(target-s.foh)*0.6
            s.foOmega=0.0
def keep(s):
    for _ in range(3): keep_once(s)

# intro
INTRO_T=[0.0,FOLLOW_BESIDE_FROM,FOLLOW_BESIDE_TO,FOLLOW_INTRO_TIME]
INTRO_A=[-FOLLOW_BEHIND,-2.0,2.0,FOLLOW_START]
INTRO_M=[14.0,8.0,5.0,0.0]
def intro_eval(t,rate):
    i=0
    while i<len(INTRO_T)-2 and t>INTRO_T[i+1]: i+=1
    h=INTRO_T[i+1]-INTRO_T[i]; u=min(1,max(0,(t-INTRO_T[i])/h))
    a0=INTRO_A[i];a1=INTRO_A[i+1];m0=INTRO_M[i]*h;m1=INTRO_M[i+1]*h
    if not rate:
        return (2*u**3-3*u**2+1)*a0+(u**3-2*u**2+u)*m0+(-2*u**3+3*u**2)*a1+(u**3-u**2)*m1
    return ((6*u*u-6*u)*a0+(3*u*u-4*u+1)*m0+(-6*u*u+6*u)*a1+(3*u*u-2*u)*m1)/h
def smooth01(u):
    c=min(1,max(0,u)); return c*c*(3-2*c)
def intro_lat(t,start,pas,lane):
    if t<FOLLOW_BESIDE_FROM: return start+(pas-start)*smooth01(t/FOLLOW_BESIDE_FROM)
    if t<FOLLOW_BESIDE_TO: return pas
    return pas+(lane-pas)*smooth01((t-FOLLOW_BESIDE_TO)/(FOLLOW_INTRO_TIME-FOLLOW_BESIDE_TO))
def nudge_intro(s):
    for t in s.trees:
        if not trunk_stands(s,t): continue
        ddx=s.fox-t.x; ddz=s.foz-t.z
        if ddx*ddx+ddz*ddz>36.0: continue
        edge=max(t.rx,t.rz)+FOLLOW_CLEAR; ring=edge+1.5; d=hypot(ddx,ddz)
        if d>=ring: continue
        if d<1e-6: ddx=cos(s.heading); ddz=-sin(s.heading)
        else: ddx/=d; ddz/=d
        k=smooth01((ring-d)/(ring-edge)); to=d+(ring-d)*k
        s.fox=t.x+ddx*to; s.foz=t.z+ddz*to
def place_intro(s):
    t=min(s.foIntroT,FOLLOW_INTRO_TIME); side=1.0 if s.foLat0>=0 else -1.0
    ahead=intro_eval(t,False); lat=intro_lat(t,s.foLat0,side*FOLLOW_PASS,s.foLane); h=s.heading
    s.fox=s.x-sin(h)*ahead+cos(h)*lat; s.foz=s.z-cos(h)*ahead-sin(h)*lat
    nudge_intro(s); keep(s); s.foh=h


def orb_free_run(s,h,rng_,near):
    """How far (up to rng_ m) the orb can go along heading h before it would be inside a trunk's hard ellipse."""
    dx=-sin(h); dz=-cos(h); d=0.2; last=0.0
    while d<=rng_:
        px=s.fox+dx*d; pz=s.foz+dz*d
        for t in near:
            ddx=px-t.x; ddz=pz-t.z
            ax=t.rx+FOLLOW_CLEAR; az=t.rz+FOLLOW_CLEAR
            if (ddx/ax)**2+(ddz/az)**2<0.94: return last
        last=d; d+=0.2
    return last

def orb_escape(s,immediate):
    """Leaves a pocket by the way with the longest real free run (ties: away from the runner)."""
    away=atan2(-(s.fox-s.x),-(s.foz-s.z)); R=10.0
    near=[t for t in s.trees if trunk_stands(s,t) and (t.x-s.fox)**2+(t.z-s.foz)**2<(R+3)**2]
    best=s.foh; bs=-1e9
    for k in range(72):
        h=k*(PI/36); sc=orb_free_run(s,h,R,near)-abs(wrap_pi(h-away))*0.8
        if sc>bs: bs=sc; best=h
    turn=wrap_pi(best-s.foh)
    if immediate: s.foh=best; s.foSnap=0.0
    else: s.foSnap=turn
    s.foOmega=0.0
    s.foBias=1.0 if turn>=0 else -1.0; s.foBiasT=1.2

def restart_loop(s): s.foLoopT=0.0;s.foLoopX=s.fox;s.foLoopZ=s.foz;s.foLoopPath=0.0

def step_follow(s,dt,patch=None):
    t=s.elapsed; runner=run_pace(s); gap=hypot(s.fox-s.x,s.foz-s.z)
    if s.foIntro and s.foIntroT>=FOLLOW_INTRO_TIME:
        s.foIntro=False; s.foh=s.heading; s.foOmega=0.0; s.fov=runner
        s.foFrozen=s.powerUp=='FREEZER'; s.foStuckT=0.0;s.foPx=s.fox;s.foPz=s.foz
        restart_loop(s); s.foEscapeT=0.0
    if s.foIntro:
        s.foIntroT+=dt; t0=min(s.foIntroT,FOLLOW_INTRO_TIME)
        if not s.foKicked and intro_eval(t0,False)>=FOLLOW_SHOW: s.foKicked=True; s.foKick=0.0
        s.foh=s.heading; s.foOmega=0.0; s.fov=runner+intro_eval(t0,True); return
    frozen=s.powerUp=='FREEZER'
    if frozen!=s.foFrozen: s.fov*=FREEZER_SLOW if frozen else 1.0/FREEZER_SLOW; s.foFrozen=frozen
    live=1.0+0.13*sin(0.53*t+0.7)+0.08*sin(1.31*t+2.2)+0.05*sin(2.9*t)
    band=1.0-min(0.30,max(-0.12,(gap-FOLLOW_GAP)*0.035))
    target=runner*live*band*(1.0-0.10*min(1.0,abs(s.foOmega)/1.7))
    s.fov+=(target-s.fov)*min(1.0,dt*2.5)
    s.foBiasT=max(0.0,s.foBiasT-dt); s.foEscapeT=max(0.0,s.foEscapeT-dt)
    plan=follow_curve(s.foPlan,t,s.foPhase)+0.14*sin(2.3*t+s.foPhase*2.1)+0.09*sin(3.9*t+s.foPhase)
    dx=-sin(s.foh); dz=-cos(s.foh); rx0=cos(s.foh); rz0=-sin(s.foh)
    look=8.0+s.fov*1.1; turnL=0.0; turnR=0.0
    obs=[]   # (x, z, r): standing trunks in a corridor round the orb's heading, then the pinch blockers
    OBS_MAX=96
    for tr in s.trees:
        if len(obs)>=OBS_MAX: break
        if not trunk_stands(s,tr): continue
        rx=tr.x-s.fox; rz=tr.z-s.foz; ahead=rx*dx+rz*dz
        if ahead<-3.0 or ahead>look+8.0 or abs(rx*rx0+rz*rz0)>12.0: continue
        obs.append((tr.x,tr.z,max(tr.rx,tr.rz)))
    n=len(obs)
    for i in range(n):
        for j in range(i+1,n):
            if len(obs)>=OBS_MAX: break
            d=hypot(obs[i][0]-obs[j][0],obs[i][1]-obs[j][1])
            if d<1e-6 or d>=obs[i][2]+obs[j][2]+2*FOLLOW_PINCH_SLACK: continue
            mx=(obs[i][0]+obs[j][0])/2; mz=(obs[i][1]+obs[j][1])/2; rho=d/2+RHOK*max(obs[i][2],obs[j][2])
            if hypot(mx-s.fox,mz-s.foz)<rho: continue   # already inside: the escape deals with it
            obs.append((mx,mz,rho))
    for (ox_,oz_,orad) in obs:
        rx=ox_-s.fox; rz=oz_-s.foz; ahead=rx*dx+rz*dz
        if ahead<=0.2 or ahead>look: continue
        reach=orad+1.15; lat=rx*rx0+rz*rz0; missing=reach-abs(lat)
        if missing<=0.0: continue
        if abs(lat)<0.25:
            if s.foBiasT<=0.0:
                s.foBias=1.0 if orb_clearance(s,s.foh+0.35,14.0)>=orb_clearance(s,s.foh-0.35,14.0) else -1.0
                s.foBiasT=1.2
            left=s.foBias>0
        else: left=lat>0
        need=2.0*(missing+0.3)*s.fov/(ahead*ahead+4.0)
        if left: turnL=max(turnL,need)
        else: turnR=max(turnR,need)
    avoid=turnL-0.4*turnR if turnL>=turnR else -(turnR-0.4*turnL)
    planScale=1.0-min(1.0,max(turnL,turnR)); planGain=0.25 if s.foEscapeT>0 else 1.0
    goal=max(-FOLLOW_TURN_RATE,min(FOLLOW_TURN_RATE,plan*planScale*planGain+avoid))
    ms=FOLLOW_TURN_ACCEL*dt
    s.foOmega+=max(-ms,min(ms,goal-s.foOmega)); s.foh+=s.foOmega*dt
    steps=max(1,ceil(dt/0.016)); h=dt/steps
    for _ in range(steps):
        ox=s.fox;oz=s.foz
        s.fox+=-sin(s.foh)*s.fov*h; s.foz+=-cos(s.foh)*s.fov*h
        keep(s); s.foLoopPath+=hypot(s.fox-ox,s.foz-oz)
    s.foStuckT+=dt
    if s.foStuckT>=FOLLOW_STUCK_CHECK:
        moved=hypot(s.fox-s.foPx,s.foz-s.foPz); expected=s.fov*s.foStuckT
        s.foPx=s.fox;s.foPz=s.foz;s.foStuckT=0.0
        if moved<0.3*expected:
            s.events.append(('wedge',round(s.elapsed,2)))
            orb_escape(s,moved<FOLLOW_PINNED_FRACTION*expected); s.foEscapeT=FOLLOW_ESCAPE_TIME; restart_loop(s)
    s.foLoopT+=dt
    if s.foLoopT>=FOLLOW_LOOP_CHECK:
        net=hypot(s.fox-s.foLoopX,s.foz-s.foLoopZ)
        looping=s.foLoopPath>0.5*s.fov*s.foLoopT and net<FOLLOW_LOOP_RATIO*s.foLoopPath
        restart_loop(s)
        if looping:
            s.events.append(('loop',round(s.elapsed,2))); orb_escape(s,False); s.foEscapeT=FOLLOW_ESCAPE_TIME
    if s.foCool<=0.0 and hypot(s.fox-s.x,s.foz-s.z)<FOLLOW_CATCH:
        s.events.append(('catch',round(s.elapsed,2)))
        orb_dart(s,FOLLOW_DART_MIN); s.fov*=1.3; s.foKick=0.0; s.foCool=FOLLOW_CATCH_COOLDOWN
        s.foStuckT=0.0;s.foPx=s.fox;s.foPz=s.foz
    if s.foSnap!=0.0:
        d=s.foSnap*min(1.0,dt*FOLLOW_SWING); s.foh+=d; s.foSnap-=d
        if abs(s.foSnap)<1e-3: s.foSnap=0.0
    keep(s)

def collide(s,tree):
    dx=s.x-tree.x; dz=s.z-tree.z; nx=dx/tree.rx; nz=dz/tree.rz; e2=nx*nx+nz*nz
    if e2>=1.0: return
    dist=hypot(dx,dz)
    ux=dx/dist if dist>0.001 else 1.0; uz=dz/dist if dist>0.001 else 0.0
    pen=min(0.07,dist/sqrt(e2)-dist) if dist>0.001 else 0.07
    s.x+=ux*pen; s.z+=uz*pen
    rxv=cos(s.heading); rzv=-sin(s.heading); side=1.0 if ux*rxv+uz*rzv>=0 else -1.0
    s.pushX+=rxv*side*1.25; s.pushZ+=rzv*side*1.25
    if s.cooldown>0 or s.lastTree==tree.id: return
    s.hits+=1; s.cooldown=0.9; s.lastTree=tree.id

def step(s,steering,delta,patch=None):
    dt=min(delta,0.05); s.elapsed+=dt; s.cooldown=max(0,s.cooldown-dt); s.foCool=max(0.0,s.foCool-dt)
    step_follow(s,dt,patch)
    count=ceil(dt/(1/120)); sub=dt/count
    mx=LEVELS[s.diff][2]; ac=LEVELS[s.diff][1]
    for _ in range(count):
        speed=min(mx,BASE_SPEED+s.distance/ac)
        s.heading=s.heading-steering*FREEROAM_TURN*sub
        k=math.exp(-7*sub); s.pushX*=k; s.pushZ*=k
        s.x+=(-sin(s.heading)*speed+s.pushX)*sub; s.z+=(-cos(s.heading)*speed+s.pushZ)*sub
        s.distance+=speed*sub
        for t in near_trees(s,s.x,s.z,4.0): collide(s,t)
    if s.foIntro: place_intro(s)
    if hypot(s.fox-s.x,s.foz-s.z)>FOLLOW_FAIL: s.phase='LOST'
