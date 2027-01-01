"""Simulated site for archive issue 210 (EPL-2.0, not for use on a site): one or two batteries that can form an island,
transfer switch, generator with a relay, solar inverter, utility and generator meter, clock and time service. From archive issues 204 and 207."""
import socket, socketserver, struct, threading, json, os, subprocess, time, urllib.request, base64, uuid, sys, datetime, zoneinfo
W=os.path.dirname(os.path.abspath(__file__)); TZ='Africa/Nairobi'
mono=lambda: int(time.monotonic()*1000)
class Clock:
    def __init__(s,port,path):
        s.path=path; s.port=port; s.off=0.; s.write(); k=socket.socket(socket.AF_INET,socket.SOCK_DGRAM); k.bind(('127.0.0.1',port)); s.k=k
        threading.Thread(target=s.serve,daemon=True).start()
    def write(s): open(s.path+'.new','w').write('%d'%int(s.off*1e9)); os.replace(s.path+'.new',s.path)
    def now(s): return time.time()+s.off
    def local(s): return datetime.datetime.fromtimestamp(s.now(),zoneinfo.ZoneInfo(TZ))
    def set(s,text):
        off=datetime.datetime.fromisoformat(text).replace(tzinfo=zoneinfo.ZoneInfo(TZ)).timestamp()-time.time()
        assert off>=s.off-1,'only forward'; s.off=off; s.write()
    def serve(s):
        while True:
            q,a=s.k.recvfrom(512); t=int((s.now()+2208988800)*2**32); b=bytearray(48); b[0]=0x24; b[1]=3
            struct.pack_into('>I',b,8,int(.01*65536)); b[24:32]=q[40:48]; struct.pack_into('>Q',b,16,t-(60<<32)); struct.pack_into('>Q',b,32,t); struct.pack_into('>Q',b,40,t); s.k.sendto(bytes(b),a)
class Plant:
    def __init__(s,base,batteries=1,wlog=None):
        s.base=base; s.nb=batteries; s.load=2000.; s.sun=0.; s.pvlim=100.; s.pv=0.; s.soc=[50.]*batteries; s.b=[0.]*batteries; s.setp=[0]*batteries; s.limit=10000
        s.kwh=20.; s.speed=0.; s.util=True; s.bus='utility'; s.ats_back=20; s.gen='off'; s.genv=0; s.t_gen=0; s.start_delay=4; s.warm=3; s.cool=5
        s.tripped=''; s.rated=6600; s.trip_t=s.over_t=None; s.relay=False; s.silent=set(); s.lock=threading.RLock(); s.log=[]; s.util_t=0; s.starts=0; s.dead=0.
        s.w=open(wlog,'a',buffering=1) if wlog else None
        for i,n in enumerate(('ess0','grid','gen','io','pv','ess1')): s.serve(base+i,n)
        threading.Thread(target=s.loop,daemon=True).start()
    @property
    def batt(s): return sum(s.b)
    def note(s,x): s.log.append((mono(),x)); s.w and s.w.write(json.dumps({'m':mono(),'event':x})+'\n')
    def wrote(s,n,v): s.w and s.w.write(json.dumps({'m':mono(),'dev':n,'v':v})+'\n')
    def loop(s):
        last=time.monotonic(); k=0
        while True:
            time.sleep(.1); now=time.monotonic(); dt=now-last; last=now; k+=1
            with s.lock:
                s.step(now,dt)
                if s.w and k%5==0: s.w.write(json.dumps({'m':mono(),'grid':round(s.power('grid')),'geni':round(s.power('gen')),'batt':round(s.batt),'pv':round(s.pv),'load':s.load,'bus':s.bus,'soc':[round(x,1) for x in s.soc]})+'\n')
    def step(s,now,dt):
        c=s.relay and not s.tripped
        if s.gen=='off' and c: s.gen='crank'; s.t_gen=now; s.starts+=1; s.note('generator start')
        elif s.gen=='crank':
            if not c: s.gen='off'
            elif now-s.t_gen>s.start_delay: s.gen='run'; s.t_gen=now; s.genv=230
        elif s.gen=='run' and not c: s.gen='cool'; s.t_gen=now
        elif s.gen=='cool':
            if c: s.gen='run'
            elif now-s.t_gen>s.cool: s.gen='off'; s.genv=0; s.note('generator stopped')
        genok=s.gen=='run' and now-s.t_gen>s.warm; old=s.bus
        if s.bus=='utility':
            if not s.util: s.bus='island'
        elif s.util:
            if not s.util_t: s.util_t=now
            if now-s.util_t>s.ats_back: s.bus='utility'
        if not s.util: s.util_t=0
        if s.bus=='island' and genok: s.bus='generator'
        if s.bus=='generator' and s.gen!='run': s.bus='island'
        if s.bus=='utility': s.util_t=0
        if old!=s.bus: s.note(old+' -> '+s.bus); s.trip_t=s.over_t=None
        s.pv+=(min(s.sun,s.pvlim*100)-s.pv)*min(1,dt*3)
        for i in range(s.nb):
            if s.bus=='island': s.b[i]=(s.load-s.pv)/s.nb
            else: s.b[i]+=(s.setp[i]-s.b[i])*min(1,dt*2.4) if abs(s.setp[i]-s.b[i])>5 else s.setp[i]-s.b[i]
            s.soc[i]=min(100.,max(0.,s.soc[i]-s.b[i]*dt*s.speed/3600/s.kwh/1000*100*s.nb))
        if s.bus=='generator':
            g=s.power('gen'); s.trip_t=(s.trip_t or now) if g<-200 else None; s.over_t=(s.over_t or now) if g>s.rated*1.1 else None
            if s.trip_t and now-s.trip_t>3: s.trip('reverse power')
            if s.over_t and now-s.over_t>10: s.trip('overload')
    def trip(s,why): s.tripped=why; s.gen='off'; s.genv=0; s.trip_t=s.over_t=None; s.note('GENERATOR TRIP: '+why)
    def power(s,n): return s.load-s.pv-s.batt if s.bus=={'grid':'utility','gen':'generator'}[n] else 0.
    def outage(s,on=True):
        with s.lock: s.util=not on; s.note('utility '+('lost' if on else 'back'))
    def read(s,n,a,c):
        r={}
        def f(ad,v): r[ad],r[ad+1]=struct.unpack('>HH',struct.pack('>f',v))
        def i(ad,v): r[ad],r[ad+1]=struct.unpack('>HH',struct.pack('>i',int(v)))
        if n[:3]=='ess':
            k=int(n[3])
            if k>=s.nb: return [0]*c
            i(30231,s.limit); i(30775,s.b[k]); i(30777,s.b[k]); i(30845,s.soc[k]); i(30877,1461 if s.bus=='utility' else 303); i(40189,s.limit); i(40191,s.limit)
        elif n=='pv':
            r.update({40000:0x5375,40001:0x6e53,40002:1,40003:66,40070:103,40071:50,40122:120,40123:26,40150:123,40151:24,40176:0xFFFF,40177:0}); r[40084]=int(s.pv)&0xffff; r[40085]=0; r[40080]=230; r[40086]=50
            r[40124]=4; r[40125]=10000; r[40127]=10000; r[40155]=int(s.pvlim*100); r[40159]=1; r[40173]=0xfffe
        else:
            p=s.power(n); v=(230 if s.util else 0) if n=='grid' else s.genv
            for k in range(3): f(1317+2*k,v); f(1333+2*k,p/3)
            f(1369,p); f(1439,50)
        return [r.get(x,0) for x in range(a,a+c)]
    def serve(s,port,n):
        P=s
        class H(socketserver.BaseRequestHandler):
            def rx(h,k):
                b=b''
                while len(b)<k:
                    x=h.request.recv(k-len(b))
                    if not x: raise EOFError
                    b+=x
                return b
            def handle(h):
                h.request.setsockopt(socket.IPPROTO_TCP,socket.TCP_NODELAY,1)
                try:
                    while True:
                        t,_,l,u=struct.unpack('>HHHB',h.rx(7)); d=h.rx(l-1)
                        if n in P.silent: continue
                        fc,a,c=struct.unpack('>BHH',d[:5])
                        with P.lock:
                            if fc==3: v=P.read(n,a,c); o=struct.pack('>BB',3,2*c)+struct.pack('>%dH'%c,*v)
                            elif fc==1: o=bytes([1,1,1 if P.relay else 0])
                            elif fc==5:
                                if a==0: P.relay=c==0xFF00; P.wrote('relay',P.relay)
                                o=d[:5]
                            elif fc==16:
                                if n[:3]=='ess' and a==40149: k=int(n[3]); v=struct.unpack('>i',d[6:10])[0]; P.setp[k]=v; P.wrote(n,v)
                                if n=='pv' and a<=40155<a+c: P.pvlim=struct.unpack('>H',d[6+2*(40155-a):8+2*(40155-a)])[0]/100.; P.wrote('pv',P.pvlim)
                                o=d[:5]
                            elif fc==6:
                                if n=='pv' and a==40155: P.pvlim=c/100.; P.wrote('pv',P.pvlim)
                                o=d[:5]
                            else: o=bytes([fc|0x80,1])
                        h.request.sendall(struct.pack('>HHHB',t,0,len(o)+1,u)+o)
                except (EOFError,OSError): pass
        class S(socketserver.ThreadingTCPServer): allow_reuse_address=True; daemon_threads=True
        threading.Thread(target=S(('127.0.0.1',port),H).serve_forever,daemon=True).start()
C='Active Request Reason OverriddenBy'.split()
def channels(batteries):
    r=['%s/%s'%(c,x) for c in ('ctrlLimit0','ctrlBackup0','ctrlTou0','ctrlSelf0') for x in C]
    for i in range(batteries): r+=['ess%d/%s'%(i,x) for x in ('ActivePower','Soc','DebugSetActivePower')]
    return r+['meter0/ActivePower','ctrlBackup0/BackupState','ctrlBackup0/GeneratorFailed','ctrlTou0/ActivePeriod','ctrlLimit0/LimitExceeded','_enerosSite/UtilityGridUsable','_enerosSite/Reason','_enerosControl/EffectiveSetpoints','_enerosControl/Conflicts','_enerosControl/OrderNotValid','_enerosControl/WrittenByOther','_enerosClock/Synchronized','_enerosLog/FailingControllers','_enerosLimits/AssetWithoutLimits','_enerosConfig/ActiveVersion','_enerosConfig/ConfigurationNotValid','_cycle/MeasuredCycleTime']
SINGLE=('Core.User','EnerOS.Site','Core.Meta','EnerOS.Clock','EnerOS.Log')
class Edge:
    def __init__(s,name,plant,comps,clock,jar='edge-new.jar'):
        s.d='%s/runs/%s-%d'%(W,name,time.time()); base=plant.base; s.port=base+50; s.base=base; s.clock=clock; s.jar=jar; s.nb=plant.nb; os.makedirs(s.d+'/data')
        for pid,c in comps:
            u=pid if pid in SINGLE else pid+'.'+str(uuid.uuid4()); path=s.d+'/config/'+u.replace('.','/')+'.config'; os.makedirs(os.path.dirname(path),exist_ok=True)
            c={'enabled':True,'alias':'',**c} if pid not in SINGLE else dict(c)
            fmt=lambda v: 'B"%s"'%str(v).lower() if isinstance(v,bool) else 'I"%d"'%v if isinstance(v,int) else '['+','.join('"%s"'%x for x in v)+']' if isinstance(v,(list,tuple)) else '"%s"'%v
            open(path,'w').write('\n'.join(['%s=%s'%(k,fmt(v)) for k,v in c.items()]+['service.pid="%s"'%u]+([] if pid in SINGLE else ['service.factoryPid="%s"'%pid]))+'\n')
        s.probe=s.d+'/probe.txt'; open(s.d+'/channels.txt','w').write(' '.join(channels(s.nb))); s.run()
    def run(s):
        env={**{k:v for k,v in os.environ.items() if k not in('JAVA_TOOL_OPTIONS','_JAVA_OPTIONS')},'TZ':TZ,'LD_PRELOAD':W+'/shift.so','SHIFT_FILE':s.clock.path}
        s.p=subprocess.Popen(['/usr/lib/jvm/java-25-openjdk-amd64/bin/java','-Xmx600m','-Dorg.osgi.framework.storage='+s.d+'/cache','-Dfelix.cm.dir='+s.d+'/config','-Dopenems.data.dir='+s.d+'/data','-Dorg.osgi.service.http.port=%d'%(s.base+60),'-Dprobe.file='+s.probe,'-Dprobe.channels='+s.d+'/channels.txt','-jar',W+'/'+s.jar],cwd=s.d,env=env,stdout=open(s.d+'/edge.txt','a'),stderr=subprocess.STDOUT)
    def rpc(s,method,params):
        q={'jsonrpc':'2.0','id':str(uuid.uuid4()),'method':method,'params':params}
        r=urllib.request.Request('http://127.0.0.1:%d/jsonrpc'%s.port,json.dumps(q).encode(),{'Authorization':'Basic '+base64.b64encode(b'admin:admin').decode(),'Content-Type':'application/json'})
        try: return json.load(urllib.request.build_opener(urllib.request.ProxyHandler({})).open(r,timeout=30))
        except urllib.error.HTTPError as e: return {'error':e.read().decode()[:1500]}
    def last(s):
        try:
            with open(s.probe,'rb') as f: f.seek(max(0,os.path.getsize(s.probe)-20000)); r=[x for x in f.read().decode().split('\n') if x.startswith('{') and x.endswith('}')]
            return json.loads(r[-1]) if r else None
        except FileNotFoundError: return None
    def wait(s,cond,t=180):
        e=time.time()+t
        while time.time()<e:
            r=s.last()
            if r and cond(r): return True
            time.sleep(.3)
        return False
    def stop(s): s.p.terminate(); s.p.wait(60)
def comps(P,K,ess='ess0',tou=('MON-SUN 01:00-04:00 CHARGE 3000 W 80 %','MON-SUN 18:00-20:00 HOLD'),pvRO=False,extra=(),order=('ctrlRest0','ctrlLimit0','ctrlBackup0','ctrlTou0','ctrlSelf0')):
    b=P.base; m=lambda i,p:('Bridge.Modbus.Tcp',{'id':'modbus%d'%i,'ip':'127.0.0.1','port':b+p})
    c=[('Controller.Api.Rest.ReadWrite',{'id':'ctrlRest0','port':b+50}),('Core.User',{}),*[m(i,i) for i in range(5)],
     ('Meter.Janitza.UMG104',{'id':'meter0','modbus.id':'modbus1','type':'GRID'}),('Meter.Janitza.UMG104',{'id':'meter1','modbus.id':'modbus2','type':'GRID_GENSET'}),
     ('IO.KMtronic.4Port',{'id':'io0','modbus.id':'modbus3','modbusUnitId':1}),('PV-Inverter.SMA.SunnyTripower',{'id':'pvInverter0','modbus.id':'modbus4','modbusUnitId':126,'readOnly':pvRO,'phase':'ALL'}),
     ('EnerOS.Site',{'id':'_enerosSite','gridConnection':'YES','gridMeter.id':'meter0','generatorMeter.id':'meter1'}),('Core.Meta',{'timezone':TZ}),('EnerOS.Clock',{'port':K.port}),
     ('EnerOS.Limit.Setpoint',{'id':'limitPv0','channel':'pvInverter0/ActivePowerLimit','lowerLimit':0,'upperLimit':10000}),
     ('EnerOS.Controller.GridLimit',{'id':'ctrlLimit0','mode':'AUTOMATIC','ess.id':ess,'importLimit':5000,'exportLimit':1000}),
     ('EnerOS.Controller.Backup',{'id':'ctrlBackup0','mode':'AUTOMATIC','ess.id':ess,'generatorMeter.id':'meter1','startChannel':'io0/Relay1','pvInverter.id':'pvInverter0','startSoc':30,'stopSoc':60,'minGeneratorPower':1500,'maxGeneratorPower':6000,'returnDelay':20,'reserveSoc':15}),
     ('EnerOS.Controller.TimeOfUse',{'id':'ctrlTou0','mode':'AUTOMATIC','ess.id':ess,'periods':list(tou)}),
     ('EnerOS.Controller.SelfConsumption',{'id':'ctrlSelf0','mode':'AUTOMATIC','ess.id':ess,'reserveSoc':20}),*extra,('Scheduler.FixedOrder',{'id':'scheduler0','controllers.ids':list(order)})]
    if P.nb==2: c+=[m(5,5),('Ess.Cluster',{'id':'cluster0','ess.ids':['ess0','ess1']})]
    for i in range(P.nb):
        c+=[('Ess.SMA.SunnyIsland',{'id':'ess%d'%i,'modbus.id':'modbus%d'%(5*i),'phase':'L1','capacity':20000}),('EnerOS.Limit.Battery',{'id':'limitBattery%d'%i,'ess.id':'ess%d'%i,'maxChargePower':6000//P.nb,'maxDischargePower':6000//P.nb,'minSoc':10,'maxSoc':95})]
    return c
