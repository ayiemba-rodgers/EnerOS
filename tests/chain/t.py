import asyncio, json, sys, time, socket, pathlib
from ui import *
T = pathlib.Path("/home/claude/chain/t1"); OUT = []; CONNS = []
def check(name, ok, info=""):
    OUT.append((name, bool(ok))); print(("PASS " if ok else "FAIL ")+name+(f"  [{str(info)[:260]}]" if info != "" else ""), flush=True)
def sim(site, **k):
    with socket.create_connection(("127.0.0.1", 1602 if site == "a" else 1603)) as s: s.sendall(json.dumps(k).encode()+b"\n"); return json.loads(s.makefile().readline())
def writes(site, unit, reg, since): return [w["vals"] for w in map(json.loads, open(T/f"writes-{site}.txt")) if w["unit"] == unit and w["reg"] == reg and w["t"] >= since]
def power(v): x = v[0] << 16 | v[1]; return x-(1 << 32) if x >> 31 else x
def upd(c, **p): return {"method":"updateComponentConfig","params":{"componentId":c,"properties":[{"name":k.replace("__","."),"value":v} for k, v in p.items()]}}
def cre(f, **p): return {"method":"createComponentConfig","params":{"factoryPid":f,"properties":[{"name":k.replace("__","."),"value":v} for k, v in p.items()]}}
def dele(c): return {"method":"deleteComponentConfig","params":{"componentId":c}}
def ops(*o): return [rpc(x["method"], x["params"]) for x in o]
FINAL = {"INVALID","ACTIVE","REJECTED","SUPERSEDED","WITHDRAWN","EXPIRED"}
async def conf(c, e): return await c.edge(e, "enerosGetConfiguration")
async def current(c, e, t=40):
    for _ in range(t):
        x = await conf(c, e)
        if x.get("isCurrent"): return x
        await asyncio.sleep(1)
    return x
async def final(c, e, r, t=60):
    r = r.get("update", r)
    for _ in range(t):
        if r.get("state") in FINAL: return r
        await asyncio.sleep(1)
        r = next(u for u in (await c.edge(e, "enerosGetConfigUpdates"))["updates"] if u["updateId"] == r["updateId"])
    return r
async def submit(c, e, *o, based=None, wait=True):
    b = based or (await current(c, e))["activeVersion"]
    r = await c.edge(e, "enerosSubmitConfigUpdate", {"basedOn":b,"operations":ops(*o)})
    return await final(c, e, r) if wait else r
async def users(*names):
    r = []
    for n in names: r.append(await user(n)); CONNS.append(r[-1])
    return r
async def local(port=8085, password="admin"):
    c = await Conn("local").open(f"ws://localhost:{port}"); CONNS.append(c); c.auth = await c.call("authenticateWithPassword", {"password":password}); return c
def done():
    with open(T/"messages.txt", "a") as f:
        for c in CONNS: f.write(c.name+"\n"+"\n".join(c.raw)+"\n")
    bad = [n for n, ok in OUT if not ok]; print(f"--- {len(OUT)-len(bad)} of {len(OUT)} passed"); [print("   failed:", b) for b in bad]
