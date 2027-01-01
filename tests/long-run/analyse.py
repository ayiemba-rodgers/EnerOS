"""analyse.py <run folder>: compares the long run with the approved limits and with a separate calculation."""
import json,sys,re,statistics as st
D=sys.argv[1]; load=lambda f:[json.loads(x) for x in open(D+'/'+f) if x.startswith('{') and x.rstrip().endswith('}')]
pr=load('probe.txt'); pl=load('plant.txt'); steps=[x for x in pl if 'step' in x]; sam=[x for x in pl if 'grid' in x]; wr=[x for x in pl if 'dev' in x]; ev=[x for x in pl if 'event' in x]
nb=sum(1 for i in range(2) if 'ess%d/Soc'%i in pr[0]); ess='cluster0' if nb==2 else 'ess0'; t0,t1=steps[0]['m'],steps[-1]['m']; bad=[]
pr=[r for r in pr if t0<=r['m']<=t1]
# depending on the start, the probe reads these before or after _enerosControl writes them
LATE=[k for k in pr[0] if k.endswith(('/Active','/OverriddenBy')) or k.startswith('_enerosControl/')]
def shown(r): x=re.search(re.escape(ess)+r'=(-?\d+) ',r['_enerosControl/EffectiveSetpoints'] or ''); return x and int(x[1])
def done(r): return sum(r['ess%d/DebugSetActivePower'%i] or 0 for i in range(nb))
near=lambda k: sum(1 for a,b in zip(pr,pr[k:]) if shown(b) is not None and abs(shown(b)-done(a))>5)
if near(1)<near(0): pr=[{**a,**{k:b[k] for k in LATE}} for a,b in zip(pr,pr[1:])]; print('  (shown values belong to the cycle before)')
if not steps[-1]['step']=='end': t1=pr[-1]['m']-1500; pr=pr[:-2]
def fault(kind,text): bad.append(kind); print('  FAULT %-10s %s'%(kind,text)) if bad.count(kind)<=8 else None
ts=lambda m:'%6.0f s'%((m-t0)/1000)
print(D,'%d cycles in %.0f minutes, %d setpoints written'%(len(pr),(t1-t0)/60000,len(wr)))
# 1. one setpoint for each device and cycle, and the one that is shown
import bisect
m=[r['m'] for r in pr]; seen={}; more={}
for w in wr:
    if not t0<=w['m']<=t1: continue
    i=bisect.bisect_right(m,w['m']+100)-1
    if i>=0: seen.setdefault((w['dev'],i),[]).append(w['v'])
for (d,i),v in seen.items():
    if len(v)>1: more.setdefault(d,[]).append((i,v))
    if d.startswith('ess'):
        near={pr[j].get(d+'/DebugSetActivePower') for j in range(max(0,i-1),min(len(pr),i+2))}
        if any(x not in near and all(n is None or abs(x-n)>1 for n in near) for x in v): fault('shown','%s %s wrote %s, shown %s'%(ts(m[i]),d,v,near))
for d in sorted({d for d,_ in seen}): n=[len(v) for (x,_),v in seen.items() if x==d]; print('  %-6s writes in a cycle: %s'%(d,{k:n.count(k) for k in sorted(set(n))}))
for d,l in more.items():
    for i,v in l:
        if len(set(v))>1: fault('two values','%s %s got %s in one cycle'%(ts(m[i]),d,v))
# 2. the Controller in charge, calculated again from the requests
ORDER=('ctrlLimit0','ctrlBackup0','ctrlTou0','ctrlSelf0')
def reqs(r):
    for c in ORDER:
        for x in (r[c+'/Request'] or '').split(', '):
            if x.startswith(ess+'='):
                v=x.split('=')[1]; a,_,b=v.partition('..'); yield c,(-10**9 if a=='any' else int(a)),(10**9 if b=='any' else int(b) if b else int(a)),not b
wrongs=0
for r in pr:
    q=list(reqs(r)); e=re.search(re.escape(ess)+r'=(-?\d+|null) \((.*?)\)',r['_enerosControl/EffectiveSetpoints'] or ''); 
    if not q or not e or e[1]=='null': continue
    lo,hi,who,val=-10**9,10**9,None,0
    for c,a,b,exact in q:
        if exact: break # approached step by step through the OpenEMS filter
        a2,b2=max(lo,min(hi,a)),max(lo,min(hi,b))
        if a2>lo: lo=a2; lby=c
        if b2<hi: hi=b2; hby=c
    v=int(e[1]); 
    soc=[x for x in (r.get('ess%d/Soc'%i) for i in range(nb)) if x is not None]; hmin,hmax=(0 if not soc or min(soc)>=95 else -6000),(0 if not soc or max(soc)<=10 else 6000)
    lo,hi=max(hmin,min(hmax,lo)),max(hmin,min(hmax,hi)) # within the hardware limits
    if not lo-15<=v<=hi+15: wrongs+=1; fault('range','%s set %d outside %d..%d of the higher Controllers: %s'%(ts(r['m']),v,lo,hi,e[0]))
    hold=[c for c in ORDER if r[c+'/Active']]
    if e[2]!='no Controller' and e[2] not in hold: fault('active','%s %s, active %s'%(ts(r['m']),e[0],hold))
# 3. settling, steadiness and the expected result
def expected(s,load,pvsun,soc,local,bus,label):
    h=local.split()[1]; clamp=lambda x,a,b:max(a,min(b,x)); lo,hi=(-6000 if soc<95 else 0),(6000 if soc>10 else 0)
    if bus=='island': return None
    if bus=='generator':
        pv=min(pvsun,load-1500-lo); net=load-pv; a,b=clamp(net-6000,lo,hi),clamp(net-1500,lo,hi); return net-clamp(0,a,b)
    net=load-pvsun; a,b=clamp(net-5000,lo,hi),clamp(net+1000,lo,hi)
    if soc<=15: b=max(a,min(b,0))
    if '01:00:00'<=h<'04:00:00':
        t=0 if soc>=80 or label=='after the target' else -3000; b=clamp(t,a,b)
    if '18:00:00'<=h<'20:00:00': b=clamp(0,a,b)
    x=net if soc>20 else min(net,0); return net-clamp(x,a,b)
settle=[]; rows=[]
sun=0
allsteps=[x for x in steps]
for k,s in enumerate(allsteps[:-1]):
    a,b=s['m'],allsteps[k+1]['m']
    if not s['check']: continue
    w=[x for x in sam if a<=x['m']<b]; late=[x for x in w if x['m']>=a+30000]
    if not late: continue
    bus=late[-1]['bus']; key={'utility':'grid','generator':'geni','island':'batt'}[bus]; fin=st.median(x[key] for x in late[-20:])
    ok=next((x['m'] for i,x in enumerate(w) if all(abs(y[key]-fin)<=100 for y in w[i:])),b); settle.append((ok-a)/1000)
    c=[r for r in pr if a+30000<=r['m']<b]; own={re.search(re.escape(ess)+r'=\S+ \((.*?)\)',r['_enerosControl/EffectiveSetpoints'] or '') and re.search(re.escape(ess)+r'=\S+ \((.*?)\)',r['_enerosControl/EffectiveSetpoints'])[1] for r in c}
    sp=[sum(r['ess%d/DebugSetActivePower'%i] or 0 for i in range(nb)) for r in c]; move=max(sp)-min(sp)
    rows.append((s,a,b,bus,key,fin,(ok-a)/1000,own,move,late[-1]))
    if (ok-a)>30000: fault('settling','%s "%s" %s: %.0f s, last values %s..%s'%(ts(a),s['step'],s['local'],(ok-a)/1000,min(x[key] for x in late),max(x[key] for x in late)))
    if bus!='island' and len(own)>1: fault('owner','%s "%s": %s'%(ts(a),s['step'],own))
    if bus!='island' and move>100: fault('moving','%s "%s": setpoint moves by %d W'%(ts(a),s['step'],move))
    e=expected(s,late[-1]['load'],s.get('sun',0),late[-1]['soc'][0],s['local'],bus,s['step'])
    if e is not None and abs(e-fin)>100: fault('expected','%s "%s" %s: %s %d W, calculated %d W'%(ts(a),s['step'],s['local'],key,fin,e))
print('  steps checked: %d, settling: median %.1f s, longest %.1f s'%(len(settle),st.median(settle),max(settle)))
if '-v' in sys.argv:
    for s,a,b,bus,key,fin,t,own,move,l in rows: print('   %s %-38s %-9s load %5d pv %5d batt %6d %s %6d | %4.1f s %s move %d soc %s'%(s['local'],s['step'],bus,l['load'],l['pv'],l['batt'],key,fin,t,sorted(map(str,own)),move,l['soc']))
# 4. generator, warnings, cycles, memory
print('  events:',{e['event']:sum(1 for x in ev if x['event']==e['event']) for e in ev})
if any('TRIP' in e['event'] for e in ev): fault('trip','generator')
for c in ('ctrlBackup0/GeneratorFailed','_enerosControl/OrderNotValid','_enerosControl/WrittenByOther','_enerosLimits/AssetWithoutLimits','_enerosConfig/ConfigurationNotValid','_enerosLog/FailingControllers'):
    n=sum(1 for r in pr if r[c]); n and fault('warning','%s in %d cycles'%(c,n))
g=[b-a for a,b in zip(m,m[1:])]; print('  cycle: median %d ms, longest %d ms, over 1.5 s: %d'%(st.median(g),max(g),sum(1 for x in g if x>1500))); 
if any(x>1950 for x in g): fault('cycle','%d gaps of 2 s or more'%sum(1 for x in g if x>1950))
q=len(pr)//4; low=[min(r['heap'] for r in pr[i*q:(i+1)*q]) for i in range(4)]; print('  lowest memory in each quarter: %s MB'%low)
log=[l for l in open(D+'/edge.txt') if ' ERROR ' in l and not re.search('paxosgi|NoSuchElementException: No value present|Failed to fetch exchange rates|ModbusIOException',l)]; print('  new ERROR lines in the log: %d'%len(log)); [print('    ',l[:200].rstrip()) for l in log[:6]]
print('  RESULT:','passed' if not bad else {k:bad.count(k) for k in dict.fromkeys(bad)})
