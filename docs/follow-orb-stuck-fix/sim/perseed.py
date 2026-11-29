import sys, os, harness
from multiprocessing import Pool
diff=sys.argv[1]; n=int(sys.argv[2])
def job(sd):
    st=harness.run(sd,diff,secs=75.0); return sd,st
if __name__=='__main__':
    with Pool(1) as p: res=p.map(job,range(100,100+n))
    print('seed: lost(t) wedge catch contacts')
    lost=[(sd,round(st['t_end'],1)) for sd,st in res if st['lost']]
    print('lost',lost)
    print('wedge seeds',[sd for sd,st in res if st['wedge']],'wedge events',sum(st['wedge'] for sd,st in res),'stall_s %.1f'%sum(st['stall_s'] for sd,st in res),'contacts/run %.0f'%(sum(st['contacts'] for sd,st in res)/len(res)))
