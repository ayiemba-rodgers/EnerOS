from t import *
import subprocess, secrets
def stop(w): subprocess.run(["pkill","-f",f"openems.data.dir={T}/{w}/data"]); time.sleep(6)
def start(w): subprocess.run(["bash","run.sh",str(T),w])
async def online(c, e, want=True, t=200):
    t0 = time.time()
    while time.time()-t0 < t:
        ok, x = await tries(conf(c, e))
        if ok and bool(x.get("isOnline")) == want and (not want or x.get("isCurrent")): return round(time.time()-t0)
        await asyncio.sleep(1)
    return None
async def main():
    eng, op, vi, pa, no = await users("engineer","operator","viewer","padmin","norole")
    rel = lambda u, reason="Relay reset and checked": tries(u.edge("edge0","enerosReleaseTrip",{"limit":"limitTrip0","reason":reason},"_enerosLimits"))
    t0 = time.time(); sim("a", coil=[0, True]); await asyncio.sleep(12)
    p = [power(w) for w in writes("a",3,40149,time.time()-6)]; check("trip: battery held at 0 W", p and set(p)=={0}, p[-3:])
    ok, i = await rel(eng); check("trip: release refused while the device shows it", not ok and "still shows" in i, i)
    sim("a", coil=[0, False]); await asyncio.sleep(12)
    p = [power(w) for w in writes("a",3,40149,time.time()-6)]; check("trip: still 0 W after the device reset", p and set(p)=={0}, p[-3:])
    ok, i = await rel(eng, ""); check("trip: release refused without a reason", not ok and "reason" in i, i)
    for u in (op, vi, pa, no): ok, i = await rel(u); check(f"trip: release refused for {u.name}", not ok, i)
    stop("ea"); start("ea"); await asyncio.sleep(5); w = await online(eng,"edge0"); await asyncio.sleep(10)
    p = [power(x) for x in writes("a",3,40149,time.time()-6)]; check("trip: still 0 W after an Edge restart", w is not None and p and set(p)=={0}, (f"online after {w} s", p[-3:]))
    ok, i = await rel(eng); check("trip: released by the engineer through Backend", ok, i); await asyncio.sleep(6)
    p = [power(x) for x in writes("a",3,40149,time.time()-3)]; check("trip: battery runs again at 3000 W", p and set(p)=={3000}, p[-3:])
    # secrets
    s1, s2, s3 = (secrets.token_hex(14) for _ in range(3)); (T/"secrets-new.txt").write_text("\n".join((s1,s2,s3)))
    r = await submit(eng,"edge0",upd("influx0",apiKey=s1)); check("secret: update with a secret applied while online", r["state"]=="ACTIVE" and s1 in (T/"ea/config/Timedata/InfluxDB/influx0.config").read_text(), r["state"])
    x = (await current(eng,"edge0"))["components"]["influx0"]["properties"]["apiKey"]; check("secret: hidden in the configuration", x=="xxx", x)
    # snapshot restore
    snap = json.load(open(T/"snap.json")); r = await submit(eng,"edge0",cre("Controller.Debug.Log",id="ctrlExtra0",alias="",enabled=True)); check("snapshot: extra component added", r["state"]=="ACTIVE", r["state"])
    b = (await current(eng,"edge0"))["activeVersion"]; r = await final(eng,"edge0",await eng.edge("edge0","enerosRestoreSnapshot",{"basedOn":b,"snapshot":snap})); check("snapshot: restored", r["state"]=="ACTIVE", r)
    await asyncio.sleep(8); c = await current(eng,"edge0"); check("snapshot: extra component gone, Controllers off", "ctrlExtra0" not in c["components"] and c.get("unfinishedRestore",{}).get("controllersOff"), c.get("unfinishedRestore"))
    check("snapshot: changed secret kept", s1 in (T/"ea/config/Timedata/InfluxDB/influx0.config").read_text())
    check("snapshot: site stayed connected", c["isOnline"]); await asyncio.sleep(5)
    # the battery without a Controller keeps no 3000 W request
    d = [l for l in open(T/"ea/out.txt", errors="replace") if "ctrlFix0" in l]; 
    r = await final(eng,"edge0",await eng.edge("edge0","enerosReleaseControllers",{"basedOn":c["activeVersion"]})); check("snapshot: Controllers released", r["state"]=="ACTIVE", r["state"])
    await asyncio.sleep(12); p = [power(x) for x in writes("a",3,40149,time.time()-4)]; check("snapshot: battery at 3000 W after the release", p and set(p)=={3000}, p[-3:])
    # template from A to B
    m = [{"component":q,"setting":"port"} for q in ("modbus0","modbus1","ctrlApiWebsocket0")]
    tm = (await eng.edge("edge0","enerosMakeTemplate",{"mark":m}))["template"]; tb = json.dumps(tm); check("template: no secret and no name of site A", s1 not in tb and "site-a" not in tb)
    val = {"ip":"127.0.0.1","timezone":"Africa/Nairobi","siteId":"site-b","power":4000,"powerLimit":7000,"maxChargePower":2500,"maxDischargePower":2500,"lowerLimit":0,"upperLimit":6000,"capacity":10000,"maxApparentPower":10000,"gridConnectionPointFuseLimit":63,"url":"http://127.0.0.1:9"}
    vals = [{"component":q["id"],"setting":n,"value":(1503 if q["id"].startswith("modbus") else 8086) if n=="port" else val[n]} for q in tm["components"] for n in q["siteValues"]]
    b = (await current(eng,"edge1"))["activeVersion"]
    r = await final(eng,"edge1",await eng.edge("edge1","enerosLoadTemplate",{"basedOn":b,"template":tm,"values":vals[1:]})); check("template: refused with a missing value", r["state"] in ("INVALID","REJECTED"), (r["state"], r.get("reason")))
    r = await final(eng,"edge1",await eng.edge("edge1","enerosLoadTemplate",{"basedOn":b,"template":tm,"values":vals})); check("template: loaded on site B", r["state"]=="ACTIVE", (r["state"], r.get("reason")))
    await asyncio.sleep(8); c = await current(eng,"edge1"); u = c.get("unfinishedRestore",{}); print("   site B:", u)
    for q in u.get("missingSecrets", []): 
        r = await final(eng,"edge1",await eng.edge("edge1","enerosEnterSecrets",{"basedOn":(await current(eng,"edge1"))["activeVersion"],"secrets":[{"component":q["component"],"setting":q["setting"],"value":s2}]})); check(f"secret: entered on site B for {q['component']}", r["state"]=="ACTIVE", (r["state"],r.get("reason")))
    r = await final(eng,"edge1",await eng.edge("edge1","enerosReleaseControllers",{"basedOn":(await current(eng,"edge1"))["activeVersion"]})); check("template: Controllers of site B released", r["state"]=="ACTIVE", (r["state"],r.get("reason")))
    await asyncio.sleep(12); p = [power(x) for x in writes("b",3,40149,time.time()-4)]; q = [x[0] for x in writes("b",4,40235,time.time()-4)]; check("template: site B keeps its own limits", p and set(p)=={2500} and q and max(q)==60, (p[-2:], q[-2:]))
    # offline
    c = await current(eng,"edge0"); stop("ea"); w = await online(eng,"edge0",False); check("offline: Backend shows it", w is not None, w)
    base = (await conf(eng,"edge0"))["activeVersion"]
    r1 = await submit(eng,"edge0",upd("ctrlFix0",power=4100),based=base,wait=False); r2 = await submit(eng,"edge0",upd("ctrlFix0",power=4200),based=base,wait=False); r3 = await submit(eng,"edge0",upd("ctrlFix0",power=4300),based=base,wait=False)
    ok, i = await tries(eng.edge("edge0","enerosWithdrawConfigUpdate",{"updateId":r1["updateId"]})); check("offline: update withdrawn", ok and i["state"]=="WITHDRAWN", i if not ok else i["state"])
    ok, i = await tries(submit(eng,"edge0",upd("influx0",apiKey=s3),based=base,wait=False)); check("offline: update with a secret refused", not ok or i["state"] in ("INVALID","REJECTED"), i)
    start("ea"); await asyncio.sleep(5); w = await online(eng,"edge0"); r2, r3 = await final(eng,"edge0",r2), await final(eng,"edge0",r3); check("offline: first applied, second superseded after the reconnection", (r2["state"],r3["state"])==("ACTIVE","SUPERSEDED"), (f"online after {w} s", r2["state"], r3["state"]))
    done()
if __name__ == "__main__": asyncio.run(main())
