import json, secrets, kc
U = {}
for n in ("padmin","engineer","operator","viewer","norole","lockme"):
    p = "Test-"+secrets.token_hex(8); uid, code, t = kc.user(n, p); assert code == 204, (n, code, t); U[n] = {"id":uid,"password":p}
json.dump(U, open("users.json","w"), indent=1)
json.dump({"login":kc.secret("eneros"),"audit":kc.secret("eneros-audit"),"mgr":secrets.token_hex(24)}, open("secrets.json","w"))
print({n:u["id"] for n,u in U.items()})
