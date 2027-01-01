import sys; from rig import *
jar=sys.argv[1]; B=int(sys.argv[2]); P=Plant(B,2); K=Clock(B+70,W+'/runs/shift-%d'%B)
P.nb=2; E=Edge('checks-'+jar[:-4],P,[c for c in comps(P,K) ],K,jar)
print('started',E.wait(lambda r:r['ctrlSelf0/Reason'] and r['ess0/Soc'] is not None and r['_enerosConfig/ActiveVersion']),E.d,flush=True); time.sleep(20)
prop=lambda kw:[{'name':k.replace('__','.'),'value':v} for k,v in kw.items()]
new=lambda t,**k:{'method':'createComponentConfig','params':{'factoryPid':t,'properties':prop(k)}}
upd=lambda i,**k:{'method':'updateComponentConfig','params':{'componentId':i,'properties':prop(k)}}
rm=lambda i:{'method':'deleteComponentConfig','params':{'componentId':i}}
def send(label,*ops,undo=()):
    v=E.last()['_enerosConfig/ActiveVersion']
    a=E.rpc('componentJsonApi',{'componentId':'_enerosConfig','payload':{'jsonrpc':'2.0','id':str(uuid.uuid4()),'method':'enerosConfigUpdate','params':{'updateId':str(uuid.uuid4()),'basedOn':v,'operations':list(ops)}}})
    r=a.get('result',{}); r=r.get('payload',r); r=r.get('result',r); print('%-55s %s'%(label,(r.get('state'),r.get('reason')) if 'state' in r else json.dumps(a)[:400]),flush=True)
    if r.get('state')=='ACTIVE' and undo: time.sleep(5); send('   (undo)',*undo)
    time.sleep(3)
O=['ctrlRest0','ctrlLimit0','ctrlBackup0','ctrlTou0','ctrlSelf0']
print('faults at start:',E.last()['_enerosConfig/ConfigurationNotValid'])
order=lambda *x:upd('scheduler0',controllers__ids=O+list(x))
send('valid: target 100 W',upd('ctrlSelf0',targetGridPower=100))
send('solar inverter read-only',upd('pvInverter0',readOnly=True),undo=[upd('pvInverter0',readOnly=False)])
send('battery read-only',upd('ess0',readOnlyMode=True),undo=[upd('ess0',readOnlyMode=False)])
send('Controller names a meter as battery',upd('ctrlTou0',ess__id='meter0'),undo=[upd('ctrlTou0',ess__id='ess0')])
send('start Channel is an input',upd('ctrlBackup0',startChannel='meter0/ActivePower'),undo=[upd('ctrlBackup0',startChannel='io0/Relay1')])
send('new Controller without a place',new('Controller.Io.FixDigitalOutput',id='ctrlIo0',alias='',enabled=True,outputChannelAddress='io0/Relay2',isOn=False),undo=[rm('ctrlIo0')])
send('new Controller with its place',new('Controller.Io.FixDigitalOutput',id='ctrlIo0',alias='',enabled=True,outputChannelAddress='io0/Relay2',isOn=False),order('ctrlIo0'))
send('it now writes the start relay',upd('ctrlIo0',outputChannelAddress='io0/Relay1'),undo=[upd('ctrlIo0',outputChannelAddress='io0/Relay2')])
send('it now writes the solar limit',upd('ctrlIo0',outputChannelAddress='pvInverter0/ActivePowerLimit'),undo=[upd('ctrlIo0',outputChannelAddress='io0/Relay2')])
send('OpenEMS Controller on the battery',new('Controller.Ess.FixActivePower',id='ctrlFix0',alias='',enabled=True,ess__id='ess0'),order('ctrlIo0','ctrlFix0'),undo=[rm('ctrlFix0'),order('ctrlIo0')])
send('reactive power only on the battery',new('Controller.Symmetric.FixReactivePower',id='ctrlQ0',alias='',enabled=True,ess__id='ess0',power=0),order('ctrlIo0','ctrlQ0'),undo=[rm('ctrlQ0'),order('ctrlIo0')])
send('second self-consumption on the battery',new('EnerOS.Controller.SelfConsumption',id='ctrlSelf1',alias='',enabled=True,ess__id='ess0',reserveSoc=20),order('ctrlIo0','ctrlSelf1'),undo=[rm('ctrlSelf1'),order('ctrlIo0')])
send('one Controller on the cluster, others on a part',upd('ctrlSelf0',ess__id='cluster0'),undo=[upd('ctrlSelf0',ess__id='ess0')])
send('all Controllers on the cluster',*[upd(c,ess__id='cluster0') for c in O[1:]])
send('second Scheduler',new('Scheduler.FixedOrder',id='scheduler1',alias='',enabled=True,controllers__ids=[]),undo=[rm('scheduler1')])
send('Scheduler deleted',rm('scheduler0'))
print('on site: solar inverter read-only ->',str(E.rpc('updateComponentConfig',{'componentId':'pvInverter0','properties':prop({'readOnly':True})}))[:120]); time.sleep(75)
print('  alarm:',E.last()['_enerosConfig/ConfigurationNotValid']); send('valid change during the alarm',upd('ctrlSelf0',targetGridPower=0)); send('remote repair',upd('pvInverter0',readOnly=False)); time.sleep(75); print('  alarm:',E.last()['_enerosConfig/ConfigurationNotValid'])
E.stop()
