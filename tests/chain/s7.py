from t import *
import kc, subprocess
from s4 import stop, start, online
async def main():
    eng, = await users("engineer"); s2 = (T/"secrets-new.txt").read_text().split()[1]; oid = U["operator"]["id"]
    kc.api("PUT", f"/users/{oid}", {"enabled":True}); op = await user("operator"); CONNS.append(op); await asyncio.sleep(2); kc.api("PUT", f"/users/{oid}", {"enabled":False}); dis = time.time()
    hits = [p for p in (T/"eb/config").rglob("*.config") if s2 in p.read_text()]; x = (await eng.edge("edge1","enerosGetConfigUpdates"))["updates"][0]
    check("secret: entered through Backend on a gateway without it", x["state"]=="ACTIVE" and len(hits)==1 and s2 not in json.dumps(x), (x["state"], [str(h.relative_to(T)) for h in hits]))
    r = await final(eng,"edge1",await eng.edge("edge1","enerosReleaseControllers",{"basedOn":(await current(eng,"edge1"))["activeVersion"]})); await asyncio.sleep(3); c = await current(eng,"edge1"); check("secret: Controllers released, nothing left to do", r["state"]=="ACTIVE" and "unfinishedRestore" not in c, r["state"])
    while op.closed is None and time.time()-dis < 420: await asyncio.sleep(2)
    check("disabled user: connection closed within about 5 minutes", op.closed==4001, f"{time.time()-dis:.0f} s, code {op.closed}"); ok, i = await tries((await Conn("operator").open()).login()); check("disabled user: login refused", not ok, i); kc.api("PUT", f"/users/{oid}", {"enabled":True})
    done()
if __name__ == "__main__": asyncio.run(main())
