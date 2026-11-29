import sys, random, math, importlib
import os, importlib
P=importlib.import_module(os.environ.get('PORT','port'))
from port import hypot, atan2, wrap_pi, LEVELS
port=P

def make_all(diff, cx, cz):
    return P.trees_around(cx, cz, LEVELS[diff][0], 40)   # big pool, refiltered near the runner

def run(seed, diff='EASY', secs=90.0, policy='pursuit', module=None, verbose=False):
    rng = random.Random(seed)
    s = P.Sim(diff); s.begin(rng)
    pool = make_all(diff, 0, -60)
    dt = 1/60; frames = int(secs/dt)
    lag_steer = 0.0; hist = []
    stats = dict(wedge=0, loop=0, catch=0, lost=False, contacts=0, stall_s=0.0, t_end=secs, min_gap=99, hits=0, stall_windows=[])
    win = []; 
    for f in range(frames):
        if f % 15 == 0:
            s.trees = [t for t in pool if (t.x-s.x)**2+(t.z-s.z)**2 < 70*70 or (t.x-s.fox)**2+(t.z-s.foz)**2 < 70*70]
        # runner: aim at the orb with a human-ish lag and a bit of noise
        hist.append((s.elapsed, s.fox, s.foz))
        tx, tz = s.fox, s.foz
        if os.environ.get('POLICY') == 'trail':
            # follow the orb's own recorded path, ~0.9 s behind it: a runner that never overtakes and never meets a trunk the orb did not
            j = len(hist) - 1
            while j > 0 and s.elapsed - hist[j][0] < 0.5: j -= 1
            tx, tz = hist[j][1], hist[j][2]
        bearing = wrap_pi(atan2(-(tx-s.x), -(tz-s.z)) - s.heading)
        gain = 3.2 if os.environ.get('POLICY') == 'trail' else 1.8
        want = max(-1, min(1, bearing*gain))
        if s.foIntro: want = 0.0
        # steering: heading = heading - steering*turn  => steering sign = -bearing
        target = -want
        trail = os.environ.get('POLICY') == 'trail'
        lag_steer += (target-lag_steer)*(0.35 if trail else 0.12)
        steer = lag_steer + (0.0 if trail else 0.15*math.sin(0.7*s.elapsed+seed))
        steer = max(-1,min(1,steer))
        P.step(s, steer, dt)
        gap = hypot(s.fox-s.x, s.foz-s.z)
        if not s.foIntro: stats['min_gap'] = min(stats['min_gap'], gap)
        if not s.foIntro:
            win.append((s.elapsed, s.fox, s.foz, s.fov))
            while win and s.elapsed - win[0][0] > 1.0: win.pop(0)
            if len(win) > 30 and s.elapsed - win[0][0] > 0.95:
                moved = hypot(s.fox-win[0][1], s.foz-win[0][2]); exp_ = sum(w[3] for w in win)/len(win)*1.0
                if moved < 0.5*exp_: stats['stall_s'] += dt; 
        if s.phase == 'LOST': stats['lost'] = True; stats['t_end'] = s.elapsed; break
    ev = s.events
    stats['wedge'] = sum(1 for e in ev if e[0]=='wedge'); stats['loop'] = sum(1 for e in ev if e[0]=='loop'); stats['catch'] = sum(1 for e in ev if e[0]=='catch')
    stats['contacts'] = s.contacts; stats['hits'] = s.hits; stats['events'] = ev
    return stats

if __name__ == '__main__':
    diff = sys.argv[1] if len(sys.argv) > 1 else 'EASY'
    n = int(sys.argv[2]) if len(sys.argv) > 2 else 20
    tot = dict(wedge=0, loop=0, catch=0, lost=0, contacts=0, stall=0.0)
    for seed in range(n):
        st = run(seed, diff)
        tot['wedge']+=st['wedge']; tot['loop']+=st['loop']; tot['catch']+=st['catch']; tot['lost']+=st['lost']; tot['contacts']+=st['contacts']; tot['stall']+=st['stall_s']
        print(seed, {k:(round(v,2) if isinstance(v,float) else v) for k,v in st.items() if k not in ('events','stall_windows')}, [e for e in st['events'] if e[0]!='catch'][:6])
    print('TOTAL', diff, tot)
