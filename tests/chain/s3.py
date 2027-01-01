from t import *
async def main():
    eng, op, vi, pa, no = await users("engineer","operator","viewer","padmin","norole")
    r = await submit(eng, "edge0", upd("_meta", timezone="Africa/Nairobi")); check("update: engineer sets the timezone", r["state"]=="ACTIVE", r)
    r = await submit(eng, "edge0", cre("Bridge.Modbus.Tcp", id="modbus1", alias="", enabled=True, ip="127.0.0.1", port=1502), upd("io0", modbus__id="modbus1")); check("update: two changes in one update", r["state"]=="ACTIVE", r)
    r = await submit(eng, "edge1", upd("_meta", timezone="Africa/Nairobi"), cre("Bridge.Modbus.Tcp", id="modbus1", alias="", enabled=True, ip="127.0.0.1", port=1503), upd("io0", modbus__id="modbus1")); check("update: second site", r["state"]=="ACTIVE", r)
    await asyncio.sleep(3); c = await current(eng, "edge0"); check("the fault has ended", c.get("faults")==[], c.get("faults"))
    base = c["activeVersion"]
    snap = (await eng.edge("edge0","enerosExportSnapshot"))["snapshot"]; tmpl = (await eng.edge("edge0","enerosMakeTemplate"))["template"]
    json.dump(snap, open(T/"snap.json","w")); json.dump(tmpl, open(T/"tmpl.json","w"))
    reqs = [("enerosSubmitConfigUpdate",{"basedOn":base,"operations":ops(upd("ctrlFix0",power=1))},None),("enerosWithdrawConfigUpdate",{"updateId":"x"},None),("enerosGetConfigUpdates",{},None),("enerosGetConfiguration",{},None),("enerosExportSnapshot",{},None),("enerosRestoreSnapshot",{"basedOn":base,"snapshot":snap},None),("enerosMakeTemplate",{},None),("enerosLoadTemplate",{"basedOn":base,"template":tmpl,"values":[]},None),("enerosEnterSecrets",{"basedOn":base,"secrets":[{"component":"influx0","setting":"apiKey","value":"x"}]},None),("enerosReleaseControllers",{"basedOn":base},None),("enerosReleaseTrip",{"limit":"limitTrip0","reason":"test"},"_enerosLimits")]
    for u in (op, vi, pa, no):
        bad = []
        for m, p, comp in reqs:
            ok, i = await tries(u.edge("edge0", m, p, comp))
            if ok: bad.append((m, i))
            last = i
        check(f"roles: {u.name} is refused for all {len(reqs)} engineer requests", not bad, bad or last)
    for u in (eng, op, vi, no):
        bad = []
        for m, p in (("enerosGetAccess",{}),("enerosAddRole",{"userId":U["viewer"]["id"],"role":"OPERATOR"}),("enerosRemoveRole",{"userId":U["viewer"]["id"],"role":"VIEWER"}),("enerosIssueEdgeKey",{}),("enerosRevokeEdgeKey",{})):
            ok, i = await tries(u.edge("edge0", m, p)); bad += [m] if ok else []; last = i
        ok, _ = await tries(u.call("enerosAddSite", {"siteId":"x","edgeId":"edge9","name":"X"})); bad += ["addSite"] if ok else []
        check(f"roles: {u.name} is refused for the 6 administrator requests", not bad, bad or last)
    for u, want in ((eng,1),(op,1),(vi,1),(no,0)):
        ok, i = await tries(u.edge("edge0","getEdgeConfig")); check(f"roles: {u.name} {'reads' if want else 'cannot read'} the site", ok == bool(want), i if not ok else "")
    for u in (eng, op, pa):
        ok, i = await tries(u.edge("edge0","updateComponentConfig",{"componentId":"ctrlFix0","properties":[{"name":"power","value":1}]})); check(f"change without a version refused: {u.name}", not ok, i)
    c = await current(eng, "edge0"); check("nothing changed by the refused requests", c["activeVersion"]==base)
    # on site
    ok, i = await tries((await Conn("nologin").open("ws://localhost:8085")).edge("0","getEdgeConfig")); check("local: request without a login refused", not ok, i)
    loc = await local(); check("local: login on site", True)
    r = await loc.edge("0","updateComponentConfig",{"componentId":"ctrlFix0","properties":[{"name":"power","value":4400}]})
    await asyncio.sleep(3); c2 = await current(eng, "edge0"); v = [x for x in (await eng.edge("edge0","enerosGetConfiguration",{"since":base}))["versions"]]
    check("on-site change has a version at Backend", c2["activeVersion"]!=base and len(v)==1 and v[0]["origin"]!="REMOTE", v)
    r = await submit(eng,"edge0",upd("ctrlPv0",powerLimit=9000),based=base); check("outdated update is superseded", r["state"]=="SUPERSEDED", r)
    a = await submit(eng,"edge0",upd("ctrlFix0",power=4600),based=c2["activeVersion"],wait=False); b = await submit(eng,"edge0",upd("ctrlPv0",powerLimit=9100),based=c2["activeVersion"],wait=False)
    a, b = await final(eng,"edge0",a), await final(eng,"edge0",b); check("two updates at once: first applied, second superseded", (a["state"],b["state"])==("ACTIVE","SUPERSEDED"), (a["state"],b["state"]))
    # limits
    t0 = time.time(); r = await submit(eng,"edge0",upd("ctrlFix0",power=5500),upd("ctrlPv0",powerLimit=9900)); check("update: higher setpoints accepted", r["state"]=="ACTIVE", r)
    await asyncio.sleep(12); p = [power(w) for w in writes("a",3,40149,t0)]; q = [w[0] for w in writes("a",4,40235,t0)]
    check("limits: battery never above 3000 W", p and max(p)==3000, (min(p),max(p),len(p))); check("limits: solar never above 8000 W", q and max(q)==80, (min(q),max(q),len(q)))
    for n, o in (("delete the battery limit",dele("limitBattery0")),("switch off the solar limit",upd("limitSetpoint0",enabled=False)),("limit without sense",upd("limitBattery0",minSoc=95))):
        r = await submit(eng,"edge0",o); check(f"limits: update refused: {n}", r["state"] in ("REJECTED","INVALID"), (r["state"],r.get("reason")))
    done()
asyncio.run(main())
