import asyncio, json, ssl, uuid, urllib.parse as up, pathlib, websockets, kc
R = pathlib.Path(__file__).parent; U = json.load(open(R/"users.json"))
CTX = ssl.create_default_context(cafile=str(R/"tls/ca.crt"))
def rpc(method, params=None): return {"jsonrpc":"2.0","id":str(uuid.uuid4()),"method":method,"params":params or {}}
class Err(Exception): pass
class Conn:
    def __init__(s, name): s.name, s.wait, s.notes, s.raw, s.closed = name, {}, [], [], None
    async def open(s, url="wss://localhost:8082"):
        s.ws = await websockets.connect(url, ssl=CTX if url.startswith("wss") else None, max_size=None, proxy=None); s.task = asyncio.create_task(s.read()); return s
    async def read(s):
        try:
            async for m in s.ws:
                s.raw.append(m); d = json.loads(m)
                f = s.wait.pop(d.get("id"), None) if ("result" in d or "error" in d) else None
                if f and not f.done(): f.set_result(d)
                elif not f: s.notes.append(d)
        except websockets.ConnectionClosed: pass
        s.closed = s.ws.close_code
        for f in s.wait.values():
            if not f.done(): f.set_exception(Err(f"closed {s.closed}"))
    async def call(s, method, params=None, t=40):
        q = rpc(method, params); f = asyncio.get_running_loop().create_future(); s.wait[q["id"]] = f
        await s.ws.send(json.dumps(q)); d = await asyncio.wait_for(f, t)
        if "error" in d: raise Err(d["error"].get("message", str(d["error"])))
        return d["result"]
    async def login(s, password=None):
        i = await s.call("authenticateWithOAuth", {"payload": rpc("initiateConnect", {"oem":"openems","redirectUri":"https://localhost:8443/oauthcallback"})})
        loc, err = await asyncio.to_thread(kc.page_login, i["loginUrl"], s.name, password or U[s.name]["password"])
        if err or not loc: raise Err("Keycloak: "+(err or "refused"))
        q = up.parse_qs(up.urlparse(loc).query); assert loc.startswith("https://localhost:8443/oauthcallback") and q["state"][0] == i["state"], loc
        r = await s.call("authenticateWithOAuth", {"payload": rpc("getTokenByCode", {"oem":"openems","identifier":i["identifier"],"code":q["code"][0]})})
        s.token = r["accessToken"]; s.user = r["user"]; return s
    async def edge(s, edge, method, params=None, comp=None, t=40):
        p = rpc(method, params)
        if comp: p = rpc("componentJsonApi", {"componentId":comp,"payload":p})
        r = await s.call("edgeRpc", {"edgeId":edge,"payload":p}, t); return r.get("payload", r).get("result", r)
    async def close(s): await s.ws.close()
async def user(name): return await (await Conn(name).open()).login()
async def tries(coro):
    try: return True, await coro
    except (Err, asyncio.TimeoutError, websockets.ConnectionClosed) as e: return False, str(e) or type(e).__name__
