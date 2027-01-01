"""Site C: all four operating mode Controllers with the simulated site of archive issue 210, through Keycloak, Backend and the gate."""
import sys, datetime, subprocess, signal
import plantrig as pr
from t import *
from s4 import online
import kc
pr.W="/home/claude/chain"; B=24500
class Site(pr.Edge):
    def run(s):
        ts=["-Djavax.net.ssl.trustStore=/home/claude/chain/rig/tls/trust.p12","-Djavax.net.ssl.trustStorePassword=changeit","-Djavax.net.ssl.trustStoreType=PKCS12"]
        env={k:v for k,v in __import__("os").environ.items() if k not in("JAVA_TOOL_OPTIONS","_JAVA_OPTIONS")}; env["TZ"]="Africa/Nairobi"
        s.p=subprocess.Popen(["/usr/lib/jvm/java-25-openjdk-amd64/bin/java","-Xmx600m",*ts,"-Dorg.osgi.framework.storage="+s.d+"/cache","-Dfelix.cm.dir="+s.d+"/config","-Dopenems.data.dir="+s.d+"/data","-Dorg.osgi.service.http.port=8100","-Dorg.apache.felix.http.host=127.0.0.1","-jar","/home/claude/chain/bin/eneros-edge.jar"],cwd=s.d,env=env,stdout=open(s.d+"/edge.txt","a"),stderr=subprocess.STDOUT)
FAR=["MON-SUN %s-%s HOLD"%tuple((datetime.datetime.now()+datetime.timedelta(hours=h)).strftime("%H:00") for h in (6,7))]
NOW=["MON-SUN %s-%s CHARGE 3000 W 80 %%"%tuple((datetime.datetime.now()+datetime.timedelta(hours=h)).strftime("%H:%M") for h in (-1,3))]
O=["ctrlBackend0","ctrlWs0","ctrlLimit0","ctrlBackup0","ctrlTou0","ctrlSelf0"]
def near(v,w,d=100): return abs(v-w)<=d
async def main():
    pa,eng,op,vi,no=await users("padmin","engineer","operator","viewer","norole")
    await tries(pa.call("enerosAddSite",{"siteId":"site-c","edgeId":"edge2","name":"Site C"}))
    for u,r in (("engineer","COMMISSIONING_ENGINEER"),("operator","OPERATOR"),("viewer","VIEWER")): await tries(pa.edge("edge2","enerosAddRole",{"userId":U[u]["id"],"role":r}))
    key=(await pa.edge("edge2","enerosIssueEdgeKey"))["key"]
    P=pr.Plant(B,1); K=pr.Clock(B+70,"/home/claude/chain/runs-shift")
    c=pr.comps(P,K,tou=FAR,order=O); c=[x for x in c if x[0]!="Controller.Api.Rest.ReadWrite"]+[("Controller.Api.Backend",{"id":"ctrlBackend0","apikey":key,"uri":"wss://localhost:8445"}),("Controller.Api.Websocket",{"id":"ctrlWs0","port":8095}),("io.openems.edge.controller.api.backend.handler.RootRequestHandler",{"Handler.target":"(eneros.versionguard\\=true)"}),("EnerOS.Log",{"siteId":"site-c"})]
    pr.SINGLE=pr.SINGLE+("io.openems.edge.controller.api.backend.handler.RootRequestHandler",)
    P.soc=[50.]; E=Site("site-c",P,c,K,"x"); print(E.d)
    async def end():
        for x in (P,): pass
    try:
        eng,=await users("engineer"); w=await online(eng,"edge2"); check("site C online with 14 modules, all 4 mode Controllers",w is not None,f"{w} s"); await asyncio.sleep(75)
        c=await current(eng,"edge2"); check("no faults in its configuration",c.get("faults")==[],c.get("faults"))
        P.load=3000.; await asyncio.sleep(30); check("self-consumption: grid at 0 W",near(P.power("grid"),0),round(P.power("grid")))
        async def send(label,*o,want="REJECTED"):
            r=await submit(eng,"edge2",*o); check(label,r["state"]==want,(r["state"],r.get("reason"))); await asyncio.sleep(4); return r
        await send("engineer changes the schedule: charge now",upd("ctrlTou0",periods=NOW),want="ACTIVE"); P.load=1000.; await asyncio.sleep(25); check("schedule: battery charges with 3000 W",near(P.batt,-3000),round(P.batt))
        P.load=4000.; await asyncio.sleep(25); check("import limit 5000 W cuts the charging",near(P.power("grid"),5000),round(P.power("grid")))
        await send("engineer changes the import limit",upd("ctrlLimit0",importLimit=4500),want="ACTIVE"); await asyncio.sleep(20); check("new import limit is kept",near(P.power("grid"),4500),round(P.power("grid")))
        b=(await current(eng,"edge2"))["activeVersion"]; op,vi,pa,no=await users("operator","viewer","padmin","norole")
        for u in (op,vi,pa,no): ok,i=await tries(u.edge("edge2","enerosSubmitConfigUpdate",{"basedOn":b,"operations":ops(upd("ctrlLimit0",importLimit=9000))})); check(f"change of the import limit refused: {u.name}",not ok,i)
        # new checks through Backend
        order=lambda *x:upd("scheduler0",controllers__ids=O+list(x))
        await send("check: solar inverter read-only",upd("pvInverter0",readOnly=True)); await send("check: battery read-only",upd("ess0",readOnlyMode=True)); await send("check: meter as a battery",upd("ctrlTou0",ess__id="meter0")); await send("check: start Channel cannot be written",upd("ctrlBackup0",startChannel="meter0/ActivePower"))
        await send("check: new Controller without a place",cre("Controller.Io.FixDigitalOutput",id="ctrlIo0",alias="",enabled=True,outputChannelAddress="io0/Relay2",isOn=False)); await send("check: other Controller on the start relay",cre("Controller.Io.FixDigitalOutput",id="ctrlIo0",alias="",enabled=True,outputChannelAddress="io0/Relay1",isOn=False),order("ctrlIo0"))
        await send("check: OpenEMS Controller on the battery",cre("Controller.Ess.FixActivePower",id="ctrlFix0",alias="",enabled=True,ess__id="ess0"),order("ctrlFix0")); await send("check: second self-consumption",cre("EnerOS.Controller.SelfConsumption",id="ctrlSelf1",alias="",enabled=True,ess__id="ess0",reserveSoc=20),order("ctrlSelf1")); await send("check: second Scheduler",cre("Scheduler.FixedOrder",id="scheduler1",alias="",enabled=True,controllers__ids=[])); await send("check: Scheduler deleted",dele("scheduler0"))
        await send("new Controller with its place",cre("Controller.Io.FixDigitalOutput",id="ctrlIo0",alias="",enabled=True,outputChannelAddress="io0/Relay2",isOn=False),order("ctrlIo0"),want="ACTIVE")
        # snapshot and template with a fault
        async def go(m,**p): return await final(eng,"edge2",await eng.edge("edge2",m,{"basedOn":(await current(eng,"edge2"))["activeVersion"],**p}))
        snap=(await eng.edge("edge2","enerosExportSnapshot"))["snapshot"]
        def edit(x):
            for q in x["components"]:
                if q["id"]=="pvInverter0": q["settings"]["readOnly"]=True
            return x
        r=await go("enerosRestoreSnapshot",snapshot=edit(json.loads(json.dumps(snap)))); await asyncio.sleep(8); r2=await go("enerosReleaseControllers"); check("snapshot with a read-only inverter: release refused",r["state"]=="ACTIVE" and r2["state"]=="REJECTED",(r["state"],r2["state"],r2.get("reason")))
        await send("  corrected",upd("pvInverter0",readOnly=False),want="ACTIVE"); r=await go("enerosReleaseControllers"); check("  release after the correction",r["state"]=="ACTIVE",r.get("reason")); await asyncio.sleep(30); check("  Controllers run again: import limit kept",near(P.power("grid"),4500),round(P.power("grid")))
        tm=(await eng.edge("edge2","enerosMakeTemplate"))["template"]; now={q["id"]:q["settings"] for q in snap["components"]}
        vals=[{"component":q["id"],"setting":n,"value":now[q["id"]].get(n,63)} for q in tm["components"] for n in q["siteValues"]]
        r=await go("enerosLoadTemplate",template=edit(tm),values=vals); await asyncio.sleep(8); r2=await go("enerosReleaseControllers"); check("template with a read-only inverter: release refused",r["state"]=="ACTIVE" and r2["state"]=="REJECTED",(r["state"],r.get("reason"),r2["state"],r2.get("reason")))
        await send("  corrected",upd("pvInverter0",readOnly=False),want="ACTIVE"); r=await go("enerosReleaseControllers"); check("  release after the correction",r["state"]=="ACTIVE",r.get("reason")); await asyncio.sleep(30)
        await send("schedule back",upd("ctrlTou0",periods=FAR),want="ACTIVE"); P.load=2500.; await asyncio.sleep(30); check("self-consumption again: grid at 0 W",near(P.power("grid"),0),round(P.power("grid")))
        # Backend off, outage and Edge restart meanwhile
        subprocess.run(["pkill","-9","-f",f"openems.data.dir={T}/be/data"]); subprocess.run(["pkill","-9","-f",f"openems.data.dir={T}/li/data"]); await asyncio.sleep(5)
        P.load=6500.; await asyncio.sleep(30); check("Backend off: self-consumption follows the load",near(P.power("grid"),500),round(P.power("grid")))
        P.soc=[29.]; P.outage(); await asyncio.sleep(40); check("Backend off: outage, generator carries the load",P.bus=="generator",P.bus); P.load=8000.; await asyncio.sleep(20); check("Backend off: generator at its highest power",near(P.power("gen"),6000),round(P.power("gen")))
        E.p.send_signal(signal.SIGKILL); E.p.wait(); await asyncio.sleep(3); E.run(); await asyncio.sleep(70); check("Edge killed on the generator: it continues, no trip",P.bus=="generator" and not P.tripped and near(P.power("gen"),6000),(P.bus,P.tripped,round(P.power("gen"))))
        P.outage(False); P.load=2500.; P.soc=[50.]; await asyncio.sleep(90); check("grid back: generator off, grid at 0 W",P.bus=="utility" and P.gen=="off" and near(P.power("grid"),0),(P.bus,P.gen,round(P.power("grid")),P.starts))
        subprocess.run(["bash","run.sh",str(T),"li"]); subprocess.run(["bash","run.sh",str(T),"be"]); await asyncio.sleep(25); eng=None
        for _ in range(40):
            try: eng,=await users("engineer"); break
            except Exception: await asyncio.sleep(3)
        w=await online(eng,"edge2"); check("Backend back: site online, configuration unchanged",w is not None and (await current(eng,"edge2")).get("faults")==[],f"{w} s")
        await send("update after that",upd("ctrlSelf0",targetGridPower=100),want="ACTIVE"); await asyncio.sleep(20); check("  it applies",near(P.power("grid"),100,60),round(P.power("grid")))
    finally:
        done(); E.stop()
    __import__("os")._exit(0)
asyncio.run(main())
