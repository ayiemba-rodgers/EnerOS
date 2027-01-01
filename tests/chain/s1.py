import asyncio, json, sys, pathlib
from ui import *
T = pathlib.Path(sys.argv[1])
async def main():
    a = await user("padmin"); print("login", a.user["name"], a.user["id"][:8])
    await a.call("enerosAddSite", {"siteId":"site-b","edgeId":"edge1","name":"Site B"})
    for e in ("edge0","edge1"):
        for u, r in (("engineer","COMMISSIONING_ENGINEER"),("operator","OPERATOR"),("viewer","VIEWER")):
            print(e, u, await tries(a.edge(e, "enerosAddRole", {"userId":U[u]["id"],"role":r})))
        k = await a.edge(e, "enerosIssueEdgeKey"); key = next(v for v in k.values() if isinstance(v, str)); print(e, "key issued, fields", list(k))
        f = T/("ea" if e=="edge0" else "eb")/"config/Controller/Api/Backend/ctrlBackend0.config"; f.write_text(f.read_text().replace("PLACEHOLDER", key))
    print(json.dumps(await a.edge("edge0","enerosGetAccess"))[:600])
asyncio.run(main())
