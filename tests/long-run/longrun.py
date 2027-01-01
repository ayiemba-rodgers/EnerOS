"""Long run of all Controllers (archive issue 210, TC-NFR-15). longrun.py <name> <port> <batteries> <days> [jar] [only scene]"""
import random; from rig import *
name,B,NB,DAYS=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]),int(sys.argv[4]); LIMIT=int(os.environ.get('LIMIT',7200)); jar=sys.argv[5] if len(sys.argv)>5 else 'edge-new.jar'; only=sys.argv[6:] 
K=Clock(B+70,W+'/runs/shift-%d'%B); K.set('2027-01-05 00:10:00')
P=Plant(B,NB); E=Edge('long-'+name,P,comps(P,K,ess='cluster0' if NB==2 else 'ess0'),K,jar); P.w=open(E.d+'/plant.txt','a',buffering=1)
print('started',E.wait(lambda r:r['ctrlSelf0/Reason'] and r['ess0/Soc'] is not None and r['_enerosClock/Synchronized']),E.d,flush=True); time.sleep(25)
R=random.Random(210); day=5
def step(label,secs=60,check=True,soc=None,**kw):
    with P.lock:
        for k,v in kw.items(): setattr(P,k,float(v))
        if soc is not None: P.soc=[float(soc)]*NB
        P.w.write(json.dumps({'m':mono(),'step':label,'check':check,'local':K.local().strftime('%d %H:%M:%S'),'secs':secs,'sun':P.sun})+'\n')
    if secs: time.sleep(secs)
def clock(t,d=0): K.set('2027-01-%02d %s'%(day+d,t)); step('clock '+t,15,check=False)
def night():
    clock('00:30:00'); step('self-consumption',sun=0,load=800,soc=60)
    for l in (3000,1500,6500,9000,800): step('self-consumption',load=l)
    step('self-consumption, quiet',180,load=2200)
def charge():
    clock('00:59:20'); step('before the charge period',40,check=False,load=1000,soc=60,sun=0); step('charge',90)
    for l in (2500,4000,6500,800): step('charge',load=l)
    step('charge, quiet',150,load=1200,soc=70); step('charge target reached',load=1200,soc=80); step('after the target',load=3000); step('charge again',soc=76)
    step('charge at the target, fast energy',90,check=False,speed=60,soc=78); step('charge at the target',speed=0,soc=81)
    clock('03:59:20'); step('end of the charge period',40,check=False); step('self-consumption after the period',load=2000)
def clouds():
    clock('07:00:00'); step('clouds',0,soc=50,load=2000)
    for i in range(20): step('cloud',15,check=False,sun=R.choice((0,800,1500,3000,4500,6000)),load=R.choice((800,2000,3500)))
    step('after the clouds',sun=3000,load=2000)
def noon():
    clock('12:00:00'); step('excess',sun=7500,load=1000,soc=70); step('excess, quiet',150); step('excess, limit cannot be kept',90,sun=9500); step('less excess',sun=4000)
    step('battery full',90,sun=1800,soc=96); step('battery full, limit cannot be kept',90,sun=3000); step('no excess',sun=500,load=2500,soc=90)
def peak():
    clock('16:30:00'); step('peak',sun=0,load=9000,soc=50); step('at the reserve',load=4000,soc=19); step('import limit below the reserve',load=7000); step('import limit, quiet',150)
    step('at the backup reserve',load=3000,soc=14); step('import limit below the backup reserve',load=6500); step('battery empty',90,load=6000,soc=9); step('charged again',load=3000,soc=40)
def hold():
    clock('17:59:20'); step('before the hold period',40,check=False,load=3000,soc=50,sun=0); step('hold')
    step('hold, import limit',load=6500); step('hold, excess',sun=5000,load=1000); step('hold, quiet',150,sun=0,load=2500); clock('19:59:20'); step('end of the hold period',40,check=False); step('self-consumption after the hold')
def outage():
    clock('21:00:00'); step('before the outage',30,check=False,load=2000,sun=0,soc=40); P.outage(); step('on battery',load=2000); step('on battery, excess',sun=9000,load=1000)
    step('start of the generator',45,check=False,sun=0,load=2500,soc=30); step('on the generator')
    for l in (8000,1000,3500): step('on the generator',load=l)
    step('on the generator, excess',sun=5000,load=1000); step('on the generator, more excess',sun=9500); step('on the generator, quiet',150,sun=0,load=2500); step('stop of the generator',45,check=False,soc=60); step('on battery after the generator')
    step('second start',45,check=False,soc=29); step('on the generator again',load=3000); P.outage(False); step('return of the grid',80,check=False); step('back on the grid',soc=60)
def silent():
    clock('22:00:00'); step('before the silence',load=3000,soc=50,sun=0); P.silent.add('grid'); step('grid meter silent',60,check=False); P.silent.clear(); step('grid meter back',40,check=False); step('after the silence')
    P.silent.add('ess0'); step('battery silent',40,check=False); P.silent.clear(); step('battery back',60,check=False); step('after the silence of the battery')
def outage_in_period():
    clock('01:30:00',1); step('charge on day 2',load=1500,soc=50,sun=0); P.outage(); step('outage in the charge period'); step('generator start in the charge period',45,check=False,soc=29); step('on the generator in the charge period')
    P.outage(False); step('return in the charge period',80,check=False); step('charge after the outage',load=1500,soc=50); clock('04:10:00',1); step('end of the day')
T0=time.time()
scenes=(night,charge,clouds,noon,peak,hold,outage,silent,outage_in_period)
for d in range(DAYS):
    for s in scenes:
        if only and s.__name__ not in only or time.time()-T0>LIMIT-300: continue
        print(datetime.datetime.now().strftime('%H:%M:%S'),'day',d+1,s.__name__,flush=True); s()
    day+=2
step('end',0); E.stop(); print('done',flush=True)
