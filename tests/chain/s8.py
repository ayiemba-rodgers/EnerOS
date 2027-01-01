from t import *
import kc, subprocess, re
from s4 import online
def kill(w): subprocess.run(["pkill","-9","-f",f"openems.data.dir={T}/{w}/data"])
def start(w): subprocess.run(["bash","run.sh",str(T),w])
def controlled(t): return [power(x) for x in writes("a",3,40149,t)]
async def ready(name, t=200):
    t0 = time.time()
    while time.time()-t0 < t:
        ok, u = await tries(user(name)) if True else None
        if ok: CONNS.append(u); return u, round(time.time()-t0)
        await asyncio.sleep(2)
    return None, None
async def user_(n): return await user(n)
async def main():
    oid = U["operator"]["id"]; r = kc.api("GET", f"/users/{oid}").json(); ok, i = await tries((await Conn("operator").open()).login()); check("disabled user: login refused", r["enabled"] is False and not ok, i); kc.api("PUT", f"/users/{oid}", {"enabled":True})
    before = open(T/"be/data/eneros/directory/directory.json").read()
    for order in (["be"],["li"],["ea"],["be","li","ea","eb"]):
        t0 = time.time()
        for w in order: kill(w)
        time.sleep(3)
        for w in reversed(order): start(w)      # the order that is worst: Edge first, Backend last
        await asyncio.sleep(12); eng = None
        for _ in range(60):
            try: eng = await user("engineer"); CONNS.append(eng); break
            except Exception: await asyncio.sleep(2)
        w0 = await online(eng,"edge0"); w1 = await online(eng,"edge1"); total = round(time.time()-t0)
        check(f"restart after kill -9 of {'+'.join(order)}: both sites online again", w0 is not None and w1 is not None, f"{total} s")
        ok, r = await tries(submit(eng,"edge0",upd("ctrlFix0",power=4000+total))); check("   and an update is applied", ok and r["state"]=="ACTIVE", r["state"] if ok else r)
        if "ea" not in order: p = controlled(t0); gaps = len(p)/max(1,time.time()-t0); check("   and Edge kept controlling meanwhile", set(p)=={3000} and gaps > .9, f"{len(p)} writes in {time.time()-t0:.0f} s, values {set(p)}")
        await asyncio.sleep(3)
    check("restart: sites, roles and keys kept", open(T/"be/data/eneros/directory/directory.json").read()==before)
    done()
if __name__ == "__main__": asyncio.run(main())
