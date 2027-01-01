import json, re, html, requests, pathlib
R = pathlib.Path(__file__).parent; CA = str(R/"tls/ca.crt"); KC = "https://localhost:8444"
S = requests.Session(); S.verify = CA; S.trust_env = False
def token():
    r = S.post(KC+"/realms/master/protocol/openid-connect/token", data={"grant_type":"password","client_id":"admin-cli","username":"kcadmin","password":(R/"kcadmin.txt").read_text().strip()}); r.raise_for_status(); return r.json()["access_token"]
def api(method, path, body=None, ok=True):
    r = S.request(method, KC+"/admin/realms/eneros"+path, json=body, headers={"Authorization":"Bearer "+token()})
    if ok and r.status_code >= 300: raise RuntimeError(f"{method} {path}: {r.status_code} {r.text}")
    return r
def user(name, password):
    api("POST", "/users", {"username":name,"enabled":True,"firstName":name,"lastName":"Test","email":name+"@example.invalid","emailVerified":True})
    uid = api("GET", "/users?exact=true&username="+name).json()[0]["id"]
    r = api("PUT", f"/users/{uid}/reset-password", {"type":"password","value":password,"temporary":False}, ok=False)
    return uid, r.status_code, r.text
def secret(client):
    cid = api("GET", "/clients?clientId="+client).json()[0]["id"]
    return api("GET", f"/clients/{cid}/client-secret").json()["value"]
def page_login(url, name, password):
    """Fills in Keycloak's own page. Returns the return address or the message on the page."""
    b = requests.Session(); b.verify = CA; b.trust_env = False
    r = b.get(url); m = re.search(r'<form[^>]*action="([^"]+)"', r.text)
    if not m: return None, "no form: "+r.text[:300]
    r = b.post(html.unescape(m[1]), data={"username":name,"password":password}, allow_redirects=False)
    if r.status_code in (302, 303): return r.headers["Location"], None
    t = re.search(r'id="input-error[^"]*".*?</div>', r.text, re.S)
    return None, re.sub(r"\s+", " ", re.sub(r"<[^>]*>", " ", html.unescape(t[0].split(">",1)[1] if t else str(r.status_code)))).strip()
