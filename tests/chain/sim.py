"""Simulated Modbus/TCP devices for archive issue 190. Unit 3 battery (SMA), 4 solar inverter (Huawei), 5 relay board (KMtronic).
Usage: sim.py <modbus port> <control port> <write log>. Control: one line JSON {"coil":[0,true]} {"hold":[unit,reg,value]} {"writes":true}"""
import asyncio, json, struct, sys, time
MB, CT, LOG = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
regs = {3: {}, 4: {}, 5: {}}
coils = [False]*8
def u32(unit, reg, v):
    v &= 0xffffffff
    regs[unit][reg], regs[unit][reg+1] = v >> 16, v & 0xffff
for r, v in {30051:8007, 30053:9332, 30057:123456, 30059:1, 30199:0, 30201:307, 30211:0, 30213:0, 30215:0, 30231:6000,
             30595:1000, 30597:2000, 30775:0, 30777:0, 30779:0, 30781:0, 30783:23000, 30785:23000, 30787:23000, 30803:5000,
             30807:0, 30809:0, 30811:0, 30835:303, 30843:0, 30845:50, 30847:100, 30849:250, 30851:4800, 30877:1461,
             30997:250, 30999:250, 31001:4800, 40189:6000, 40191:6000}.items(): u32(3, r, v)
for i in range(32274, 32308): regs[4][i] = 0
for i in range(6): regs[4][32274+i] = 230
regs[4][32283] = 500; u32(4, 32290, 7000)
log = open(LOG, "a", buffering=1); writes = []
def wrote(unit, reg, vals):
    e = {"t": round(time.time(), 3), "unit": unit, "reg": reg, "vals": vals}
    writes.append(e); log.write(json.dumps(e)+"\n")
def answer(unit, pdu):
    f = pdu[0]
    if unit not in regs: return bytes([f | 0x80, 0x0b])
    if f in (3, 4):
        a, n = struct.unpack(">HH", pdu[1:5])
        return bytes([f, 2*n]) + b"".join(struct.pack(">H", regs[unit].get(a+i, 0)) for i in range(n))
    if f in (1, 2):
        a, n = struct.unpack(">HH", pdu[1:5]); b = 0
        for i in range(n): b |= int(coils[a+i]) << i
        return bytes([f, 1, b])
    if f == 5:
        a, v = struct.unpack(">HH", pdu[1:5]); coils[a] = v == 0xff00; wrote(unit, a, [coils[a]]); return pdu[:5]
    if f == 6:
        a, v = struct.unpack(">HH", pdu[1:5]); regs[unit][a] = v; wrote(unit, a, [v]); return pdu[:5]
    if f == 16:
        a, n = struct.unpack(">HH", pdu[1:5]); vs = struct.unpack(f">{n}H", pdu[6:6+2*n])
        for i, v in enumerate(vs): regs[unit][a+i] = v
        wrote(unit, a, list(vs))
        if unit == 3 and a <= 40149 < a+n:   # the battery follows its setpoint
            p = regs[3][40149] << 16 | regs[3][40150]
            u32(3, 30775, p); u32(3, 30777, p)
        return pdu[:5]
    return bytes([f | 0x80, 1])
async def modbus(r, w):
    try:
        while True:
            h = await r.readexactly(7); tid, _, ln, unit = struct.unpack(">HHHB", h)
            res = answer(unit, await r.readexactly(ln-1))
            w.write(struct.pack(">HHHB", tid, 0, len(res)+1, unit) + res); await w.drain()
    except (asyncio.IncompleteReadError, ConnectionError): pass
    finally: w.close()
async def control(r, w):
    c = json.loads(await r.readline()); out = {"ok": True}
    if "coil" in c: coils[c["coil"][0]] = c["coil"][1]
    if "hold" in c: u32(*c["hold"])
    if "coils" in c: out["coils"] = coils
    w.write(json.dumps(out).encode()+b"\n"); await w.drain(); w.close()
async def main():
    a = await asyncio.start_server(modbus, "127.0.0.1", MB); b = await asyncio.start_server(control, "127.0.0.1", CT)
    async with a, b: await asyncio.gather(a.serve_forever(), b.serve_forever())
asyncio.run(main())
