from t import *
import subprocess, kc
from s4 import stop, start, online
async def main():
    eng, op, vi, pa = await users("engineer","operator","viewer","padmin")
    s2 = (T/"secrets-new.txt").read_text().split()[1]
    r = await final(eng,"edge1",await eng.edge("edge1","enerosEnterSecrets",{"basedOn":(await current(eng,"edge1"))["activeVersion"],"secrets":[{"component":"influx0","setting":"apiKey","value":s2}]})); check("secret: entered on site B through Backend", r["state"]=="ACTIVE" and s2 in (T/"eb/config/Timedata/InfluxDB/influx0.config").read_text(), (r["state"],r.get("reason")))
    for u in (vi, op, eng):
        x = json.dumps(await u.edge("edge0","getChannelsOfComponent",{"componentId":"influx0"},"_componentManager")); check(f"secret: no Channel with the key for {u.name}", "ApiKey" not in x and "_Property" in x, len(x))
    # live values through the UI connection
    await vi.call("subscribeEdges",{"edges":["edge0"]}); await vi.edge("edge0","subscribeChannels",{"count":1,"channels":["_sum/EssSoc","ess0/ActivePower","_enerosLimits/TrippedAssets"]}); await asyncio.sleep(12)
    live = [n for n in vi.notes if "currentData" in json.dumps(n)]; check("live values reach the Viewer", any('"ess0/ActivePower": 3000' in json.dumps(n) for n in live), json.dumps(live[-1])[:250] if live else "none")
    # key replaced, then the key of the Edge is not valid any more
    await pa.edge("edge1","enerosRevokeEdgeKey"); w = await online(eng,"edge1",False,20); check("key: site B disconnected after its key was revoked", w is not None, w)
    # role removed: sessions end
    await tries(pa.edge("edge1","enerosRemoveRole",{"userId":U["viewer"]["id"],"role":"VIEWER"})); await asyncio.sleep(5); check("role removed: open sessions end", vi.closed is not None and eng.closed is not None, (vi.closed, eng.closed)); 
    # wrong passwords
    async def attempt(pw): return await tries((await Conn("lockme").open()).login(pw))
    ok, i = await attempt("Wrong-password-0"); m = i
    for n in range(9): ok, i = await attempt(f"Wrong-password-{n+1}")
    t0 = time.time(); ok, i = await attempt(None); check("lock: right password refused after 10 wrong ones", not ok and "Keycloak" in i, i); check("lock: message does not tell about the lock", i == m, (m, i))
    while time.time()-t0 < 200:
        await asyncio.sleep(10); ok, i = await attempt(None)
        if ok: break
    check("lock: ends by itself", ok, f"right password works {time.time()-t0:.0f} s after the first refusal, tried every 10 s")
    uid = U["lockme"]["id"]
    for pw, want in (("Short-pw-11", 400), ("Long-enough-12", 204)):
        r = kc.api("PUT", f"/users/{uid}/reset-password", {"type":"password","value":pw,"temporary":False}, ok=False); check(f"password with {len(pw)} characters {'refused' if want==400 else 'accepted'}", r.status_code==want, (r.status_code, r.text[:120]))
    # password without Keycloak's page
    for m, p in (("authenticateWithPassword",{"username":"viewer","password":U["viewer"]["password"]}),):
        ok, i = await tries((await Conn("x").open()).call(m, p)); check("login: password sent to Backend refused", not ok, i)
    r = kc.S.post(kc.KC+"/realms/eneros/protocol/openid-connect/token", data={"grant_type":"password","client_id":"eneros","client_secret":json.load(open("secrets.json"))["login"],"username":"viewer","password":U["viewer"]["password"]}); check("login: password sent to Keycloak without its page refused", r.status_code>=400, r.text)
    # logout
    v = await user("viewer"); CONNS.append(v); await v.call("logout"); await asyncio.sleep(3); ok, i = await tries(v.edge("edge0","getEdgeConfig")); check("logout: session ends", not ok, i)
    done()
if __name__ == "__main__": asyncio.run(main())
