import sys, os, json
from multiprocessing import Pool
import harness
def job(a):
    seed, diff = a
    st = harness.run(seed, diff, secs=75.0)
    return diff, seed, st
if __name__ == '__main__':
    n = int(sys.argv[1]); out = {}
    jobs = [(s, d) for d in ('EASY','NORMAL','HARD') for s in range(100, 100+n)]
    with Pool(os.cpu_count()) as p:
        res = p.map(job, jobs, chunksize=1)
    for d in ('EASY','NORMAL','HARD'):
        rs = [r[2] for r in res if r[0]==d]
        bad = [r[1] for r in res if r[0]==d and (r[2]['wedge'] or r[2]['loop'] or r[2]['stall_s']>0.5)]
        print(d, 'runs', len(rs), 'wedge', sum(r['wedge'] for r in rs), 'loop', sum(r['loop'] for r in rs),
              'runs_with_wedge', sum(1 for r in rs if r['wedge']), 'stall_s %.1f' % sum(r['stall_s'] for r in rs),
              'lost', sum(r['lost'] for r in rs), 'catch/run %.2f' % (sum(r['catch'] for r in rs)/len(rs)),
              'contacts/run %.0f' % (sum(r['contacts'] for r in rs)/len(rs)), 'bad seeds', bad[:8])
