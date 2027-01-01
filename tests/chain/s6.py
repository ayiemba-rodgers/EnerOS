from t import *
import kc, os, signal, subprocess
from s4 import stop, start, online
async def main():
    pa, eng, vi = await users("padmin","engineer","viewer"); s2 = (T/"secrets-new.txt").read_text().split()[1]
    # disabled user, in real time (runs beside the other tests)
    oid = U["operator"]["id"]; op = await user("operator"); CONNS.append(op); kc.api("PUT", f"/users/{oid}", {"enabled":False}); dis = time.time()
    # logout
    await vi.call("logout"); await asyncio.sleep(2); ok, i = await tries(vi.edge("edge0","getEdgeConfig")); check("logout: connection closed, session cannot be used", vi.closed==4001 and not ok, (vi.closed, i))
    # lock with pauses, as a person types
    async def attempt(pw): return await tries((await Conn("lockme").open()).login(pw))
    for n in range(10): ok, m = await attempt(f"Wrong-password-{n}"); await asyncio.sleep(1.5)
    t0 = time.time(); ok, i = await attempt("Long-enough-12"); check("lock: right password refused after 10 wrong ones", not ok, i); check("lock: same message as for a wrong password", i==m, m)
    while time.time()-t0 < 240:
        await asyncio.sleep(15); ok, i = await attempt("Long-enough-12")
        if ok: break
    check("lock: ends by itself after about 1 minute", ok and 40 < time.time()-t0 < 100, f"{time.time()-t0:.0f} s, tried every 15 s")
    # new key for site B, entered on site
    k = (await pa.edge("edge1","enerosIssueEdgeKey"))["key"]; f = T/"eb/config/Controller/Api/Backend/ctrlBackend0.config"; old = f.read_text(); stop("eb"); start("eb"); await asyncio.sleep(30)
    c = await conf(eng,"edge1"); check("key: revoked key refused after a restart of Edge", not c["isOnline"]); stop("eb")
    f.write_text("\n".join((f'apikey="{k}"' if l.startswith("apikey=") else l) for l in old.split("\n"))); start("eb"); await asyncio.sleep(5); w = await online(eng,"edge1"); check("key: site B connects with the new key", w is not None, w)
    # template on a gateway without the secret
    r = await submit(eng,"edge1",dele("influx0")); check("secret: component deleted on site B", r["state"]=="ACTIVE", r["state"])
    m = [{"component":q,"setting":"port"} for q in ("modbus0","modbus1","ctrlApiWebsocket0")]; tm = (await eng.edge("edge0","enerosMakeTemplate",{"mark":m}))["template"]
    val = {"ip":"127.0.0.1","timezone":"Africa/Nairobi","siteId":"site-b","power":4000,"powerLimit":7000,"maxChargePower":2500,"maxDischargePower":2500,"lowerLimit":0,"upperLimit":6000,"capacity":10000,"maxApparentPower":10000,"gridConnectionPointFuseLimit":63,"url":"http://127.0.0.1:9"}
    vals = [{"component":q["id"],"setting":n,"value":(1503 if q["id"].startswith("modbus") else 8086) if n=="port" else val[n]} for q in tm["components"] for n in q["siteValues"]]
    r = await final(eng,"edge1",await eng.edge("edge1","enerosLoadTemplate",{"basedOn":(await current(eng,"edge1"))["activeVersion"],"template":tm,"values":vals})); await asyncio.sleep(6); c = await current(eng,"edge1"); check("secret: template names the missing secret", c.get("unfinishedRestore",{}).get("missingSecrets"), c.get("unfinishedRestore"))
    r = await final(eng,"edge1",await eng.edge("edge1","enerosEnterSecrets",{"basedOn":c["activeVersion"],"secrets":[{"component":"influx0","setting":"apiKey","value":s2}]})); check("secret: entered through Backend", r["state"]=="ACTIVE" and s2 in (T/"eb/config/Timedata/InfluxDB/influx0.config").read_text(), (r["state"], r.get("reason")))
    r = await final(eng,"edge1",await eng.edge("edge1","enerosReleaseControllers",{"basedOn":(await current(eng,"edge1"))["activeVersion"]})); await asyncio.sleep(3); c = await current(eng,"edge1"); check("secret: Controllers released, nothing left to do", r["state"]=="ACTIVE" and "unfinishedRestore" not in c, r["state"])
    # disabled user
    while op.closed is None and time.time()-dis < 420: await asyncio.sleep(2)
    check("disabled user: connection closed within about 5 minutes", op.closed==4001, f"{time.time()-dis:.0f} s, code {op.closed}"); ok, i = await tries((await Conn("operator").open()).login()); check("disabled user: login refused", not ok, i); kc.api("PUT", f"/users/{oid}", {"enabled":True})
    done()
if __name__ == "__main__": asyncio.run(main())
