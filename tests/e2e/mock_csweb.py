"""CSWeb Community simulé pour les tests : jeton OAuth du compte de service, comptes des tablettes (API /api/users),
dictionnaires et cas CSPro (POST /dictionaries/, POST et GET /dictionaries/{d}/cases).
Les fichiers (cartes, limites, manifestes) sont déposés par l'API directement dans le volume partagé (CSWEB_MODE_FICHIERS=volume)."""
import json, sys
from http.server import BaseHTTPRequestHandler, HTTPServer
users={}; dicts={}; cases={}; log=sys.stdout
class H(BaseHTTPRequestHandler):
    def _r(self,c,o=None):
        b=json.dumps({} if o is None else o).encode(); self.send_response(c); self.send_header("Content-Type","application/json"); self.send_header("Content-Length",str(len(b))); self.end_headers(); self.wfile.write(b)
    def _body(self):
        n=int(self.headers.get("Content-Length") or 0); return self.rfile.read(n) if n else b""
    def handle_one(self,m):
        b=self._body(); auth=self.headers.get("Authorization","")
        log.write(f"{m} {self.path} auth={'oui' if auth else 'non'} {b[:200]!r}\n")
        p=self.path
        if p.startswith("/api/"): p=p[4:]
        if m=="POST" and p=="/token":
            j=json.loads(b); ok=j.get("username")=="plateforme" and j.get("password")=="ServiceCsweb2026!"
            return self._r(200,{"access_token":"tok123","expires_in":3600,"token_type":"Bearer"}) if ok else self._r(401,{"code":401})
        if auth!="Bearer tok123": return self._r(401,{"code":401})
        if p.startswith("/users/"):
            u=p[len("/users/"):]
            if m=="PUT":
                if u not in users: return self._r(404,{"code":404})
                users[u]=json.loads(b); return self._r(200,{"code":200})
            if m=="DELETE": users.pop(u,None); return self._r(200,{"code":200})
        if p=="/users" and m=="POST":
            j=json.loads(b)
            # comme CSWeb Community : le rôle doit être une chaîne, sinon la validation JSON échoue et CSWeb répond 404
            if not isinstance(j.get("role"),str): return self._r(404,{"code":404,"message":"JSON does not validate: [role] string required"})
            users[j["username"]]=j; return self._r(200,{"code":200})
        if p=="/users" and m=="GET": return self._r(200,list(users.values()))
        # dictionnaires et cas, comme CSWeb Community : POST /dictionaries/ (texte du .dcf), POST /dictionaries/{d}/cases
        if p in("/dictionaries","/dictionaries/") and m=="POST":
            try: d=json.loads(b.decode("utf-8-sig"))
            except Exception: return self._r(400,{"code":400,"description":"dictionary_invalid"})
            dicts[d["name"]]=d; cases.setdefault(d["name"],{}); return self._r(200,{"code":200})
        if p.startswith("/dictionaries/") and p.endswith("/cases") and m=="POST":
            d=p[len("/dictionaries/"):-len("/cases")]
            if d not in dicts: return self._r(404,{"code":404,"description":"Dictionary does not exist"})
            liste=json.loads(b)
            for c in liste:
                for k in("id","caseids","clock"):
                    if k not in c: return self._r(404,{"code":404,"description":"JSON does not validate: "+k})
                if not isinstance(c.get("level-1"),str) or not c["level-1"]: return self._r(404,{"code":404,"description":"level-1"})
                cases[d][c["id"]]=c
            return self._r(200,{"code":200,"description":"Success"})
        if p.startswith("/dictionaries/") and p.endswith("/cases") and m=="GET":
            d=p[len("/dictionaries/"):-len("/cases")]
            u=(self.headers.get("x-csw-universe") or "").strip('"')
            return self._r(200,[c for c in cases.get(d,{}).values() if c.get("caseids","").startswith(u)])
        return self._r(404,{"code":404})
    def do_GET(self): self.handle_one("GET")
    def do_POST(self): self.handle_one("POST")
    def do_PUT(self): self.handle_one("PUT")
    def do_DELETE(self): self.handle_one("DELETE")
HTTPServer(("0.0.0.0",80),H).serve_forever()
