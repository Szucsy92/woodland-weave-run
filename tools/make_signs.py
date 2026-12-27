"""signs.py: paints app/src/main/assets/signs.png, the signs in the standing stones (gl/Signs.kt; 8.0.0): three patterns of our own that go round without a seam, one in each colour channel, as the distance to their lines (.5: the edge)."""
import os
import numpy as np, cv2
from math import *
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "signs.png")
S=2048
def canvas(): return np.zeros((S*3,S*3),np.uint8)
def stamp(c,pts,w):   # pts in tile units, w widths in tile units; drawn on every neighbour tile so that it runs round
    for ox in (0,1,2):
        for oy in (0,1,2):
            P=[(int((x+ox)*S*8),int((y+oy)*S*8)) for x,y in pts]
            for i in range(len(P)-1):
                t=max(1,int(round((w[i]+w[i+1])/2*S))); cv2.line(c,P[i],P[i+1],255,t,cv2.LINE_AA,3)
            for (x,y),q in zip(P[::1],w): cv2.circle(c,(x,y),int(q*S*4),255,-1,cv2.LINE_AA,3)
def bez(a,b,c,d,n=60): return [tuple((1-t)**3*np.array(a)+3*(1-t)**2*t*np.array(b)+3*(1-t)*t*t*np.array(c)+t**3*np.array(d)) for t in np.linspace(0,1,n)]
def koru(cv,x,y,R,start,turns,sg,w0,w1,bulb,tail=None):
    n=140; pts=[];w=[]
    for i in range(n):
        t=i/(n-1); r=R*(1-t)**.85*(1-.16)+R*.16; a=start+sg*turns*2*pi*t; pts.append((x+r*cos(a),y+r*sin(a))); w.append(w0+(w1-w0)*sin(pi*min(1,t*1.1))**.8 if t<.9 else w0+(w1-w0)*.35)
    if tail: 
        ex,ey=pts[0]; tx,ty=-sin(start)*-sg,cos(start)*-sg; k=.6*hypot(tail[0]-ex,tail[1]-ey); q=bez((ex,ey),(ex+tx*k,ey+ty*k),(tail[0]+tail[2]*k,tail[1]+tail[3]*k),tail[:2]); q=q[::-1]; pts=q[:-1]+pts; w=list(np.linspace(w0*.45,w0,len(q)-1))+w
    stamp(cv,pts,w); e=pts[-1]; stamp(cv,[e,(e[0]+1e-4,e[1])],[bulb,bulb])
def arc(cv,x,y,r,a0,a1,w,taper=True):
    n=70; pts=[(x+r*cos(a0+(a1-a0)*i/(n-1)),y+r*sin(a0+(a1-a0)*i/(n-1))) for i in range(n)]; stamp(cv,pts,[max(.0035,w*(sin(pi*i/(n-1))**.6 if taper else 1)) for i in range(n)])
def drop(cv,x,y,l,ang,w):
    n=40; stamp(cv,[(x+cos(ang)*l*(i/(n-1)-.5),y+sin(ang)*l*(i/(n-1)-.5)) for i in range(n)],[max(.003,w*sin(pi*(i/(n-1))**.6)) for i in range(n)])
def dot(cv,x,y,r): stamp(cv,[(x,y),(x+1e-4,y)],[r,r])
# --- 1: ferns unrolling
a=canvas(); W0,W1=.020,.036
koru(a,.27,.26,.175,pi*.95,1.75,1,W0,W1,.052,(.20,.60,-.35,-.25)); koru(a,.75,.76,.175,-pi*.05,1.75,1,W0,W1,.052,(.84,.42,.35,.25))
koru(a,.77,.27,.115,pi*.3,1.45,-1,W0*.85,W1*.75,.036,(.53,.50,.2,-.35)); koru(a,.25,.77,.115,-pi*.7,1.45,-1,W0*.85,W1*.75,.036,(.49,.52,-.2,.35))
for (x,y,r,s) in ((.27,.26,.225,pi*1.05),(.75,.76,.225,pi*.05)):
    arc(a,x,y,r,s,s+pi*.75,.020); arc(a,x,y,r+.038,s+.25,s+pi*.62,.013)
for q in range(6):
    s=q/5; drop(a,.545+.03*sin(3*s),.05+.30*s,.052,.35,.016); drop(a,.475-.03*sin(3*s),.67+.30*s,.052,.35,.016)
for x,y in ((.04,.52),(.96,.02),(.53,.49)): dot(a,x,y,.017)
# --- 2: hair and water
b=canvas()
def strand(x0,A,ph,w): 
    n=260; stamp(b,[(x0+A*sin(2*pi*i/(n-1)+ph)+.02*sin(4*pi*i/(n-1)+ph*2),i/(n-1)) for i in range(n)],[w*(.55+.45*sin(4*pi*i/(n-1)+ph)**2) for i in range(n)])
for k in range(4): strand(.12+.052*k,.085,.0+.16*k,.021-.003*k)
for k in range(3): strand(.66+.052*k,.085,pi+.16*k,.020-.003*k)
koru(b,.455,.20,.085,pi*.75,1.4,1,.014,.024,.030,(.27,.40,.1,-.3)); koru(b,.50,.70,.095,-pi*.2,1.5,-1,.014,.026,.033,(.62,.50,-.1,.25)); koru(b,.93,.44,.075,pi*.9,1.3,1,.013,.022,.026,(.80,.62,.05,-.2))
for x,y,s in ((.47,.42,1),(.93,.76,-1),(.90,.14,1)): arc(b,x,y,.050,-1.9*s,1.9*s,.024); dot(b,x-.012*s,y,.014)
for x,y in ((.40,.55),(.42,.90),(.56,.95),(.955,.93),(.56,.33),(.85,.30)): drop(b,x,y,.06,pi/2,.018)
# --- 3: moons and eyes
c=canvas()
def ring(x,y,r,w): arc(c,x,y,r,0,2*pi,w,False)
for x,y,R in ((.27,.27,.20),(.77,.77,.20)):
    ring(x,y,R,.018); ring(x,y,R*.62,.014); arc(c,x-.006,y,R*.34,.6,2*pi-.6,.030); dot(c,x,y,.020)
    for q in range(12): t=q*pi/6; drop(c,x+cos(t)*R*.81,y+sin(t)*R*.81,.040,t,.015)
    for q in range(4): t=pi/4+q*pi/2; drop(c,x+cos(t)*(R+.045),y+sin(t)*(R+.045),.055,t,.020)
for x,y in ((.77,.27),(.27,.77)):
    for k,r in enumerate((.055,.092,.129)): arc(c,x,y,r,-pi*.38+pi*k,pi*.38+pi*k+pi*.55,.018-.003*k)
    dot(c,x,y,.022); arc(c,x,y,.175,pi*.15,pi*.85,.014); arc(c,x,y,.175,-pi*.85,-pi*.15,.014)
for t in (0,.5):
    n=200; stamp(c,[(i/(n-1),.52+t+.018*sin(2*pi*i/(n-1)*3)) for i in range(n)],[.012]*n)
out=[]
for m in (a,b,c):
    q=(m>127).astype(np.uint8); i=cv2.distanceTransform(q,cv2.DIST_L2,5); o=cv2.distanceTransform(1-q,cv2.DIST_L2,5); d=(i-o)[S:2*S,S:2*S]/S   # tile units
    d=cv2.resize(d,(512,512),interpolation=cv2.INTER_AREA); out.append(np.clip(.5+d/.10,0,1))   # .05 of a tile to either side
im=np.dstack(out[::-1]); cv2.imwrite(OUT,(im*255+.5).astype(np.uint8))
