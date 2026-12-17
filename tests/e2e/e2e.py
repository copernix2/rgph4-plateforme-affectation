"""
Scénario de bout en bout de la plateforme (API via Nginx, CSWeb simulé) : lancé par la CI (voir .github/workflows/ci.yml)
et à la main contre un déploiement de test : E2E_URL=https://localhost:8443 python3 tests/e2e/e2e.py
Le jeu de données démo doit être vierge (APP_DEMO=true sur une base neuve) : le scénario n'est pas rejouable sans « down -v ».
Variables : E2E_URL (défaut https://localhost:8443), E2E_ADMIN_MDP (mot de passe de l'admin, défaut AdminTest2026!), E2E_DEMO_MDP (Demo2026!).
"""
import time, json, ssl, urllib.request, sqlite3, os, uuid, sys, tempfile
B=os.environ.get("E2E_URL","https://localhost:8443"); ctx=ssl._create_unverified_context()
ADMIN_MDP=os.environ.get("E2E_ADMIN_MDP","AdminTest2026!"); DEMO_MDP=os.environ.get("E2E_DEMO_MDP","Demo2026!")
DONNEES=os.path.join(os.path.dirname(os.path.abspath(__file__)),"donnees"); TMP=tempfile.mkdtemp(prefix="e2e-")
op=urllib.request.build_opener(urllib.request.ProxyHandler({}), urllib.request.HTTPSHandler(context=ctx))
ok=0; ko=0
def req(m,p,tok=None,body=None,raw=None,ct=None):
    h={}
    if tok: h["Authorization"]="Bearer "+tok
    data=None
    if body is not None: data=json.dumps(body).encode(); h["Content-Type"]="application/json"
    if raw is not None: data=raw; h["Content-Type"]=ct
    r=urllib.request.Request(B+p,data=data,headers=h,method=m)
    try:
        with op.open(r) as x: c=x.status; t=x.read()
    except urllib.error.HTTPError as e: c=e.code; t=e.read()
    try: j=json.loads(t)
    except Exception: j=t
    return c,j
def check(lbl,cond,info=""):
    global ok,ko
    if cond: ok+=1; print("OK  ",lbl)
    else: ko+=1; print("FAIL",lbl,str(info)[:400])
def login(u,p=None):
    p=p or DEMO_MDP
    c,j=req("POST","/api/auth/login",body={"login":u,"motDePasse":p}); check("login "+u,c==200,j); return j.get("jetonAcces") if isinstance(j,dict) else None
def multipart(name,content,fields={}):
    b=uuid.uuid4().hex; out=b""
    for k,v in fields.items(): out+=f"--{b}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
    out+=f"--{b}\r\nContent-Disposition: form-data; name=\"fichier\"; filename=\"{name}\"\r\nContent-Type: application/octet-stream\r\n\r\n".encode()+content+f"\r\n--{b}--\r\n".encode()
    return out,"multipart/form-data; boundary="+b

# L'amorçage (compte admin, données démo) s'exécute juste après le démarrage : on attend qu'il soit terminé.
for _ in range(20):
    c,_j=req("POST","/api/auth/login",body={"login":"admin","motDePasse":ADMIN_MDP})
    if c==200: break
    time.sleep(1)
adm=login("admin",ADMIN_MDP)
c,j=req("GET","/api/auth/me",adm); check("me admin",c==200 and j.get("role")=="ADMIN",j)
c,j=req("POST","/api/auth/login",body={"login":"admin","motDePasse":"mauvais"}); check("mauvais mot de passe refusé",c in (400,401),c)
cen=login("national.demo")
c,eqs=req("GET","/api/equipes",cen); check("liste équipes",c==200 and len(eqs)>=2,eqs)
eq={e["code"]:e for e in eqs}; e1=eq["EQ-D01"]["id"]; e2=eq["EQ-D02"]["id"]
c,com=req("GET","/api/referentiel/communes",cen); check("communes",c==200 and len(com)>=2,com)
c,j=req("POST","/api/affectations/communes",cen,{"communeCode":"9901","equipeId":e1}); check("affecter commune 9901→EQ-D01",c in(200,201,204),j)
c,pz=req("GET","/api/pre-zd?commune=9901",cen); check("pré-ZD 9901",c==200 and len(pz)>0,pz)
codes=[p["code"] for p in pz]; print("  pré-ZD:",codes)
c,j=req("POST","/api/affectations/pre-zd",cen,{"preZdCodes":codes[:2],"equipeId":e1}); check("affecter 2 pré-ZD→EQ-D01",c in(200,201,204),j)
c,j=req("POST","/api/affectations/pre-zd",cen,{"preZdCodes":codes[:1],"equipeId":e2}); check("pré-ZD vers équipe sans la commune refusée",c>=400,(c,j))
# paquets
import math
PNG=bytes.fromhex("89504e470d0a1a0a0000000d49484452000001000000010008060000005c72a866000002624944415478daedd431010000040041fd9309615683021ab8e10afcf0d19503fc1422800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000600022800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000600022800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000600042800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000600080010006001800600080010006001800600080010006001800600080010006001800600080010006001800600080010006001800600080010006001800600080010006001800600080010006001800600060008001000600180060008001000600180060008001000600180060008001000600180060008001000600180060008001000600180060008001000600180060008001000600180060008001000600180060006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000800100060018006000c065013bd93508af437bc60000000049454e44ae426082")
def xyz(lon,lat,z):
    n=2**z; x=int((lon+180)/360*n); la=math.radians(lat); y=int((1-math.log(math.tan(la)+1/math.cos(la))/math.pi)/2*n); return x,y
TUILE=xyz(47.515,-18.915,14)
def mbt(path):
    if os.path.exists(path): os.remove(path)
    d=sqlite3.connect(path); d.execute("create table metadata(name text,value text)"); d.execute("create table tiles(zoom_level int,tile_column int,tile_row int,tile_data blob)")
    d.executemany("insert into metadata values(?,?)",[("format","png"),("bounds","47.50,-18.93,47.53,-18.90"),("minzoom","14"),("maxzoom","14")])
    d.execute("insert into tiles values(?,?,?,?)",(14,TUILE[0],(2**14-1)-TUILE[1],PNG)); d.commit(); d.close(); return open(path,"rb").read()
S=TMP
r=f"{codes[0]}_v01.mbtiles"; body,ct=multipart(r,mbt(os.path.join(S,r)),{"zoneTamponM":"200"})
c,p1=req("POST","/api/paquets",adm,raw=body,ct=ct); check("dépôt raster "+r,c in(200,201),p1)
body,ct=multipart("9901_v01_vect.mbtiles",mbt(os.path.join(S,"v.mbtiles")))
c,p2=req("POST","/api/paquets",adm,raw=body,ct=ct); check("dépôt vecteur 9901_v01_vect",c in(200,201),p2)
body,ct=multipart("mauvais_nom.mbtiles",b"SQLite format 3\x00"+b"0"*100)
c,j=req("POST","/api/paquets",adm,raw=body,ct=ct); check("nom de fichier invalide refusé",c>=400,(c,j))
body,ct=multipart(f"{codes[0]}_v02.mbtiles",b"pas une base sqlite"*10)
c,j=req("POST","/api/paquets",adm,raw=body,ct=ct); check("fichier non SQLite refusé",c>=400,(c,j))
for p in (p1,p2):
    if isinstance(p,dict) and "id" in p:
        c,j=req("POST",f"/api/paquets/{p['id']}/publier",adm); check("publier "+p.get("nomFichier","")+" : déposé dans CSWeb pendant la requête",c==200 and j.get("depotCsweb")=="DEPOSE" and j.get("deposeLe"),j)
body,ct=multipart(r,mbt(os.path.join(S,"x.mbtiles")))
c,j=req("POST","/api/paquets",adm,raw=body,ct=ct); check("même version refusée",c>=400,(c,j))
c,man=req("GET",f"/api/equipes/{e1}/manifeste",cen); check("manifeste EQ-D01",c==200 and len(man.get("pre_zd",[]))>=2,man)
check("manifeste contient raster publié", any(x.get("raster") for x in man.get("pre_zd",[])), man.get("pre_zd"))
check("manifeste : « fichier » = nom fixe dans CSWeb, sans version (le mobile télécharge « chemin »)", all(x["raster"]["fichier"]==x["raster"]["chemin"].split("/")[-1] and "_v0" not in x["raster"]["fichier"] for x in man.get("pre_zd",[]) if x.get("raster")), [x.get("raster") for x in man.get("pre_zd",[])][:2])
check("manifeste : univers de synchronisation = phase + numéro d'équipe", man.get("univers")==f"{man.get('phase')}{int(''.join(ch for ch in str(man.get('equipe','')) if ch.isdigit()) or 0):03d}" and len(str(man.get("univers")))==4, (man.get("univers"),man.get("phase"),man.get("equipe")))
c,j=req("GET","/api/equipes",cen); check("équipes : univers ZXXX exposé", c==200 and all(len(e.get("univers",""))==4 and e["univers"].startswith(str(e["phase"])) for e in j), [(e["code"],e.get("univers")) for e in j][:5])
c,j=req("GET","/api/parametres",cen); check("paramètres : phase par défaut lisible (terrain au départ)", c==200 and j.get("phaseParDefaut")==1, (c,j))
c,j=req("PUT","/api/parametres/phase-par-defaut",cen,{"phase":0}); check("phase par défaut : réservée à l'admin", c==403, c)
c,j=req("PUT","/api/parametres/phase-par-defaut",adm,{"phase":5}); check("phase par défaut : valeur hors 0/1 refusée", c==400, c)
c,j=req("PUT","/api/parametres/phase-par-defaut",adm,{"phase":0}); c2,j2=req("PUT","/api/parametres/phase-par-defaut",adm,{"phase":1}); check("phase par défaut : l'admin la change puis la remet", c==200 and j.get("phaseParDefaut")==0 and c2==200 and j2.get("phaseParDefaut")==1, (c,j,c2,j2))
# cas CSPro écrits dans CSWeb à l'affectation (REF_PREZD par pré-ZD, EQUIPE_TERRAIN par membre) : la passe de dépôt est synchrone via « publier »
c,_=req("POST",f"/api/equipes/{e1}/manifeste/publier",cen)
c,cas=req("GET",f"/api/equipes/{e1}/cas-csweb",cen); univ=man.get("univers")
rp={x["cle"]:x for x in cas if x["dictionnaire"]=="REF_PREZD_DICT"}
check("cas REF_PREZD : un par pré-ZD affectée, clé = univers ZXXX + code pré-ZD sur 8", c==200 and all((univ+cd.replace("_","").zfill(8)) in rp and rp[univ+cd.replace("_","").zfill(8)]["actif"] for cd in codes[:2]), (univ,list(rp)[:4]))
com=[x for x in cas if x["dictionnaire"]=="COM_DICT"]
check("cas COM_DICT (cahier commune) : un par commune affectée, clé = univers ZXXX + code commune, actif", len(com)==1 and com[0]["cle"].startswith(univ+"9901") and com[0]["actif"], [(x["cle"],x["actif"]) for x in com])
check("cas EQUIPE_TERRAIN : aucun pour les comptes de démonstration (logins hors ZXXXYY)", not [x for x in cas if x["dictionnaire"]=="EQUIPE_TERRAIN_DICT"], [x["cle"] for x in cas if x["dictionnaire"]=="EQUIPE_TERRAIN_DICT"])
check("cas CSWeb : envoyés ou en erreur explicite (dictionnaire à déclarer dans CSWeb)", all(x["envoyeVersion"]==x["version"] or x.get("erreur") for x in cas), [(x["cle"],x["version"],x["envoyeVersion"],x.get("erreur")) for x in cas][:3])
c,j=req("GET",f"/api/equipes/{e1}/cas-csweb",login("departemental.demo")); check("cas CSWeb réservés à l'administration",c==403,c)
# chef
ch=login("chef1.demo")
c,us=req("GET",f"/api/utilisateurs?equipeId={e1}",ch); check("chef liste son équipe",c==200,us)
ag=[u for u in (us if isinstance(us,list) else []) if u["role"]=="AGENT"]
c,il=req("GET",f"/api/pre-zd/{codes[0]}/ilots",ch); check("îlots de la pré-ZD",c==200 and len(il)>0,il)
ids=[i["id"] for i in il]
c,j=req("POST","/api/affectations/ilots",ch,{"ilotIds":ids[:3],"agentId":ag[0]["id"]}); check("lot de 3 îlots → "+ag[0]["login"],c in(200,201,204),j)
c,j=req("POST","/api/affectations/ilots",ch,{"ilotIds":ids[3:],"agentId":ag[1]["id"]}); check("reste des îlots → "+ag[1]["login"],c in(200,201,204),j)
ch2=login("chef2.demo")
c,j=req("POST","/api/affectations/ilots",ch2,{"ilotIds":ids[:1],"agentId":ag[0]["id"]}); check("chef d'une autre équipe refusé",c in(403,400,404),(c,j))
a=login(ag[0]["login"])
c,mi=req("GET","/api/mes-ilots",a); check("agent voit ses 3 îlots",c==200 and len(mi)==3,mi)
c,j=req("GET","/api/utilisateurs",a); check("agent n'accède pas aux comptes",c==403,c)
c,j=req("PATCH",f"/api/ilots/{ids[0]}/statut",a,{"statut":"TERMINE"}); check("agent ne modifie pas le statut (chef seulement)",c==403,(c,j))
nums=[i["numero"] for i in il]
# localités attendues par pré-ZD (sprint G3)
c,j=req("GET",f"/api/pre-zd/{codes[0]}/localites",cen); check("localités d'une pré-ZD : vide au départ",c==200 and j==[],j)
c,j=req("PUT",f"/api/pre-zd/{codes[0]}/localites",cen,[{"nom":"Ambohimanga","type":"VILLAGE","menagesEstimes":120,"longitude":47.52,"latitude":-18.9},{"nom":"Ankadibe","type":"HAMEAU"}]); check("saisie de 2 localités (national)",c==200 and [x["nom"] for x in j]==["Ambohimanga","Ankadibe"] and j[0]["source"]=="SAISIE",j)
c,j=req("PUT",f"/api/pre-zd/{codes[0]}/localites",cen,[{"nom":"A"},{"nom":"a"}]); check("localité en double refusée",c==400,(c,j))
c,j=req("PUT",f"/api/pre-zd/{codes[0]}/localites",ch,[{"nom":"X"}]); check("le chef ne modifie pas les localités",c==403,c)
c,j=req("GET",f"/api/pre-zd/{codes[0]}/localites",ch); check("le chef lit les localités de sa pré-ZD",c==200 and len(j)==2,j)
c,j=req("GET",f"/api/pre-zd/{codes[0]}/localites/proposition",cen); check("proposition depuis le SIG (liste, vide sans contours de fokontany)",c==200 and isinstance(j,list),j)
c,j=req("GET","/api/pre-zd?commune=9901",cen); check("la pré-ZD porte le nombre de localités",c==200 and any(p["code"]==codes[0] and p.get("nbLocalites")==2 for p in j),[(p["code"],p.get("nbLocalites")) for p in j][:4])
c,man=req("GET",f"/api/equipes/{e1}/manifeste",cen); check("manifeste : localités de la pré-ZD",c==200 and any(x["code"]==codes[0] and [l["nom"] for l in x.get("localites",[])]==["Ambohimanga","Ankadibe"] for x in man.get("pre_zd",[])),[(x["code"],x.get("localites")) for x in man.get("pre_zd",[])][:3])
csvl=("pre_zd_code;nom;type;menages_estimes;longitude;latitude\n"+f"{codes[1]};Soamahamanina;village;40;;\n{codes[1]};Mauvais;CHATEAU;;;\n9999_999;Ailleurs;;;;\n").encode("utf-8")
body,ct=multipart("localites.csv",csvl); c,j=req("POST","/api/localites/import",cen,raw=body,ct=ct); check("import CSV des localités : 1 pré-ZD, 1 localité, 2 erreurs",c==200 and j.get("preZd")==1 and j.get("localites")==1 and j.get("erreurs")==2,j)
c,m=req("GET","/api/referentiel/modeles/localites",cen); check("modèle CSV des localités",c==200 and "pre_zd_code;nom;type;menages_estimes;longitude;latitude" in str(m),(c,str(m)[:100]))
# découpage en ZD à l'échelle de la commune (07/12/2026) : îlots en code complet (code CSWeb de la pré-ZD + numéro), ZD à cheval sur 2 pré-ZD
c,il1=req("GET",f"/api/pre-zd/{codes[1]}/ilots",ch); il1=il1 if isinstance(il1,list) else []
k0=[codes[0].replace("_","")+n for n in nums]; k1=[codes[1].replace("_","")+i["numero"] for i in il1]
c,j=req("POST","/api/decoupages",ch,{"communeCode":"9901","zds":[{"numero":"1","ilots":k0[:2],"menages":120},{"numero":"2","ilots":k0[3:]+k1,"menages":110}]})
check("découpage de commune incomplet refusé",c>=400,(c,j))
c,d=req("POST","/api/decoupages",ch,{"communeCode":"9901","zds":[{"numero":"1","ilots":k0[:3],"menages":120},{"numero":"2","ilots":k0[3:]+k1,"menages":110}],"commentaire":"test"})
check("découpage de la commune soumis (ZD 2 à cheval sur 2 pré-ZD)",c in(200,201) and d.get("communeCode")=="9901" and set(d.get("preZds",[]))>=set(codes[:2]) and d.get("source")=="WEB",d)
c,j=req("GET","/api/decoupages?commune=9901",cen); check("découpages filtrés par commune",c==200 and any(x["id"]==d.get("id") for x in j),j)
c,j=req("POST",f"/api/decoupages/{d.get('id')}/valider",ch); check("chef ne peut pas valider",c==403,(c,j))
c,j=req("POST",f"/api/decoupages/{d.get('id')}/valider",cen); check("superviseur national valide le découpage",c==200,j)
c,pz=req("GET","/api/pre-zd?commune=9901",cen); st={p["code"]:p["statut"] for p in pz}; check("les 2 pré-ZD de l'équipe dans la commune passent VALIDEE",st.get(codes[0])=="VALIDEE" and st.get(codes[1])=="VALIDEE",st)
check("pré-ZD : clôture exposée (non clôturée)",all("cloture" in p and p["cloture"]["cloturee"] is False for p in pz if p["code"] in codes[:2]),[(p["code"],p.get("cloture")) for p in pz][:3])
c,j=req("POST","/api/systeme/csweb/remontee",cen); check("relecture des tablettes (ZD soumises, clôtures) à la demande",c==200 and "decoupagesRecus" in j,(c,j))
c,j=req("POST","/api/systeme/csweb/remontee",ch); check("relecture des tablettes refusée au chef",c==403,c)
# ZD validées (sprints G11/G12)
c,hp=req("GET",f"/api/paquets/pre-zd/{codes[0]}",cen); zdp=[x for x in hp if x.get("type")=="LIMITE_ZD"] if isinstance(hp,list) else []
check("limites zd_ des 2 ZD publiées à la validation (rattachées à la pré-ZD de leur premier îlot)",c==200 and {x.get("ilotNumero") for x in zdp}=={"1","2"} and all(x.get("cheminCsweb","").startswith("lim/zd_") and x.get("statut")=="PUBLIE" for x in zdp),[(x.get("ilotNumero"),x.get("cheminCsweb"),x.get("statut")) for x in zdp])
c,j=req("GET","/api/zd",cen); check("synthèse des ZD validées : 2 ZD, 2 pré-ZD, géométries présentes",c==200 and j.get("zd")==2 and j.get("preZd")==2 and j.get("sansGeometrie")==0 and j.get("menages")==230,j)
c,j=req("GET","/api/zd?commune=9902",cen); check("synthèse filtrée sur une autre commune : vide",c==200 and j.get("zd")==0,j)
c,gj=req("GET","/api/zd/export.geojson",cen); check("export GeoJSON des ZD : 2 entités avec géométrie et code_zd",c==200 and isinstance(gj,dict) and len(gj.get("features",[]))==2 and all(f["geometry"] and f["properties"]["code_zd"]=="9901_"+f["properties"]["zd"].zfill(3) for f in gj["features"]),gj if not isinstance(gj,dict) else list(gj)[:3])
depz=login("departemental.demo"); c,csv=req("GET","/api/zd/correspondance.csv",depz); lignes=csv.decode("utf-8-sig").strip().split("\n") if isinstance(csv,bytes) else []
check("table de correspondance pré-ZD → ZD → îlot (départemental)",c==200 and len(lignes)==1+len(nums)+len(il1) and lignes[0].startswith("code_zd;pre_zd;zd;ilot"),lignes[:3])
c,zp=req("GET","/api/zd/export.zip",cen)
import zipfile,io,struct
try:
    zf=zipfile.ZipFile(io.BytesIO(zp)); noms=sorted(zf.namelist()); shp=zf.read([n for n in noms if n.endswith(".shp")][0]); dbf=zf.read([n for n in noms if n.endswith(".dbf")][0])
    okshp=struct.unpack(">i",shp[:4])[0]==9994 and struct.unpack("<i",shp[32:36])[0]==5 and struct.unpack(">i",shp[24:28])[0]*2==len(shp) and struct.unpack("<i",dbf[4:8])[0]==2
except Exception as e: noms=str(e); okshp=False
check("export shapefile : zip avec .shp/.shx/.dbf/.prj/.cpg, en-tête polygone et 2 enregistrements",c==200 and okshp and {n.split(".")[-1] for n in noms}=={"shp","shx","dbf","prj","cpg"},noms)
c,j=req("GET","/api/zd?region=99",cen); check("synthèse filtrée par région 99 : les 2 ZD",c==200 and j.get("zd")==2,j)
c,j=req("GET","/api/zd?region=98",cen); check("synthèse filtrée sur une autre région : vide",c==200 and j.get("zd")==0,j)
c,j=req("GET","/api/zd/communes",cen); check("communes au découpage validé : 9901 avec 2 ZD",c==200 and [x["code"] for x in j]==["9901"] and j[0]["zd"]==2 and j[0]["ilots"]==len(nums)+len(il1),j)
c,j=req("GET","/api/zd/communes?region=98",cen); check("communes validées d'une autre région : aucune",c==200 and j==[],j)
c,dz=req("GET","/api/zd/communes/9901/dossier.zip",cen)
try:
    zf=zipfile.ZipFile(io.BytesIO(dz)); noms=sorted(zf.namelist()); ilg=json.loads(zf.read("ilots_9901.geojson"))
    okd=len(ilg["features"])==len(nums)+len(il1) and all(f["properties"]["code_zd"].startswith("9901_") for f in ilg["features"])
except Exception as e: noms=str(e); okd=False
check("dossier d'une commune validée : GeoJSON + shapefile + correspondance + îlots avec leur ZD + LISEZMOI",c==200 and okd and noms==sorted(["zd_validees_9901.geojson","zd_validees_9901.shp","zd_validees_9901.shx","zd_validees_9901.dbf","zd_validees_9901.prj","zd_validees_9901.cpg","correspondance_zd_9901.csv","ilots_9901.geojson","LISEZMOI.txt"]),noms)
c,j=req("GET","/api/zd/communes/9902/dossier.zip",cen); check("dossier d'une commune non validée : 404",c==404,c)
c,j=req("GET","/api/zd",ch); check("chef sans accès aux exports de ZD",c==403,c)
c,j=req("GET","/api/outils/code-tablette?code=4826",ch); check("code tablette : réponse 5147 pour 4826 (chef)",c==200 and j.get("reponse")=="5147",j)
c,j=req("GET","/api/outils/code-tablette?code=482",cen); check("code tablette : 3 chiffres refusés",c==400,c)
c,j=req("GET","/api/reporting/synthese",cen); check("synthèse",c==200,j); print("  ",json.dumps(j,ensure_ascii=False)[:300])
c,j=req("GET","/api/reporting/equipes",cen); check("avancement équipes",c==200 and len(j)>=1,j)
c,j=req("GET",f"/api/reporting/equipes/{e1}/agents",ch); check("avancement agents (chef)",c==200,j)
sup=login("regional.demo")
c,j=req("GET","/api/reporting/equipes",sup); check("superviseur régional voit le reporting",c==200,j)
c,j=req("GET","/api/reporting/territoires",cen); check("territoires (national)",c==200 and any(x["districtCode"]=="9901" for x in j),j)
reg=[x for x in j if not x["districtCode"]]; check("ligne région 99 agrégée", any(x["regionCode"]=="99" and x["communesAffectees"]>=1 for x in reg), reg)
dep=login("departemental.demo")
c,j=req("GET","/api/reporting/territoires",dep); check("territoires (départemental, district 9901 seulement)",c==200 and all(x["regionCode"]=="99" for x in j) and any(x["districtCode"]=="9901" for x in j),j)
c,j=req("GET","/api/referentiel/communes",dep); check("départemental voit les communes de son district",c==200 and {x["code"] for x in j}=={"9901","9902"},j)
c,det=req("GET","/api/communes/9901/detail",dep); check("détail commune 9901",c==200 and det.get("nbPreZd",0)>0,det)
pzd={x["code"]:x for x in det.get("preZd",[])}
check("détail : pré-ZD affectée avec carte publiée", pzd.get(codes[0],{}).get("raster") is not None and pzd[codes[0]]["equipeCode"]=="EQ-D01", pzd.get(codes[0]))
check("détail : pré-ZD validée", pzd.get(codes[0],{}).get("statut")=="VALIDEE", pzd.get(codes[0]))
check("détail : alertes et compteurs", det.get("preZdAvecCarte")>=1 and det.get("preZdAffectees")>=2 and "equipes" in det, {k:det[k] for k in ("preZdAvecCarte","preZdAffectees","preZdAvecDonnees","sourceBreakout")})
c,j=req("GET","/api/communes/9901/donnees.csv",dep); check("export CSV sans breakout → 503",c==503,(c,j))
# sprint G1 : prêt pour le terrain
c,pr=req("GET","/api/communes/9901/preparation",dep); check("préparation commune 9901 : feu et 7 contrôles",c==200 and pr.get("feu") in ("VERT","ORANGE","ROUGE") and len(pr.get("controles",[]))==7,pr)
ctl={x["cle"]:x for x in pr.get("controles",[])}
check("préparation : pré-ZD non affectées → équipe MANQUE (feu rouge)", pr.get("feu")=="ROUGE" and ctl.get("equipe",{}).get("etat")=="MANQUE" and len(ctl["equipe"]["elements"])>0, ctl.get("equipe"))
check("préparation : cartes publiées et déposées comptées", ctl.get("cartes",{}).get("etat") in ("OK","MANQUE","ATTENTION") and "detail" in ctl.get("cartes",{}), ctl.get("cartes"))
check("préparation : synchro non vérifiable sans historique CSWeb (réserve)", ctl.get("synchro",{}).get("etat")=="ATTENTION", ctl.get("synchro"))
c,lp=req("GET","/api/communes/preparation",dep); check("préparation de toutes les communes du district",c==200 and {x["code"] for x in lp}=={"9901","9902"} and all("feu" in x for x in lp),lp)
c,j=req("GET","/api/communes/9999/preparation",dep); check("préparation commune hors périmètre refusée",c in (403,404),(c,j))
c,j=req("GET","/api/communes/9901/detail",ch2); check("chef d'équipe sans accès au détail commune",c==403,(c,j))
c,j=req("POST","/api/affectations/communes",dep,{"communeCode":"9902","equipeId":e2,"toutesLesPreZd":True}); check("départemental affecte une commune de son district (14/12)",c in(200,201,204),(c,j))
c,j=req("POST","/api/affectations/communes",cen,{"communeCode":"9902","equipeId":e2,"toutesLesPreZd":True}); check("affecter toute la commune 9902→EQ-D02",c in(200,201,204),j)
c,pz2=req("GET","/api/pre-zd?commune=9902",cen); check("toutes les pré-ZD de 9902 affectées à EQ-D02",c==200 and all(p.get("equipeCode")=="EQ-D02" for p in pz2),pz2)
c,j=req("POST","/api/affectations/communes",cen,{"communeCode":"9901","equipeId":e2,"preZdCodes":codes[2:3]}); check("affecter une partie (1 pré-ZD) 9901→EQ-D02",c in(200,201,204),j)
c,j=req("POST","/api/affectations/communes",cen,{"communeCode":"9901","equipeId":e2,"preZdCodes":[pz2[0]["code"]]}); check("pré-ZD d'une autre commune refusée",c>=400,(c,j))
# réaffectation : jamais deux équipes actives sur la même pré-ZD ; l'ancien cas passe au statut 9 puis revient (pré-ZD de EQ-D02 : celles de EQ-D01 dans 9901 sont découpées et validées)
c,_=req("POST",f"/api/equipes/{e2}/manifeste/publier",cen)  # cas REF_PREZD de EQ-D02 écrits avant la réaffectation
c,j=req("POST","/api/affectations/pre-zd",cen,{"preZdCodes":codes[2:3],"equipeId":e1}); check("réaffecter une pré-ZD EQ-D02→EQ-D01",c in(200,201,204),j)
c,_=req("POST",f"/api/equipes/{e2}/manifeste/publier",cen); c,_=req("POST",f"/api/equipes/{e1}/manifeste/publier",cen)
c,c1=req("GET",f"/api/equipes/{e2}/cas-csweb",cen); c,c2=req("GET",f"/api/equipes/{e1}/cas-csweb",cen); k8=codes[2].replace("_","").zfill(8)
a1=[x for x in c1 if x["dictionnaire"]=="REF_PREZD_DICT" and x["cle"].endswith(k8)]; a2=[x for x in c2 if x["dictionnaire"]=="REF_PREZD_DICT" and x["cle"].endswith(k8)]
check("réaffectation : cas de l'ancienne équipe retiré (statut 9, version montée), cas de la nouvelle actif", len(a1)==1 and not a1[0]["actif"] and not a1[0]["supprime"] and a1[0]["version"]>=2 and len(a2)==1 and a2[0]["actif"], (a1,a2))
c,j=req("POST","/api/affectations/pre-zd",cen,{"preZdCodes":codes[2:3],"equipeId":e2}); check("retour de la pré-ZD à EQ-D02",c in(200,201,204),j)
c,_=req("POST",f"/api/equipes/{e2}/manifeste/publier",cen); c,_=req("POST",f"/api/equipes/{e1}/manifeste/publier",cen)
c,c1=req("GET",f"/api/equipes/{e2}/cas-csweb",cen); c,c2=req("GET",f"/api/equipes/{e1}/cas-csweb",cen)
a1=[x for x in c1 if x["dictionnaire"]=="REF_PREZD_DICT" and x["cle"].endswith(k8)]; a2=[x for x in c2 if x["dictionnaire"]=="REF_PREZD_DICT" and x["cle"].endswith(k8)]
check("retour : le cas de EQ-D02 redevient actif avec une version plus haute, celui de EQ-D01 est retiré", a1[0]["actif"] and a1[0]["version"]>=3 and not a2[0]["actif"], (a1,a2))
c,pz=req("GET","/api/pre-zd?commune=9901",cen); eqc={p["code"]:p.get("equipeCode") for p in pz}; check("répartition 9901 : EQ-D01 et EQ-D02", eqc.get(codes[0])=="EQ-D01" and eqc.get(codes[2])=="EQ-D02", eqc)
ctl=login("controleur.demo")
c,j=req("GET","/api/decoupages",ctl); check("contrôleur liste les découpages de son district",c==200,j)
c,j=req("GET","/api/reporting/synthese",ctl); check("contrôleur sans accès à la synthèse",c==403,c)
c,j=req("GET","/api/pre-zd?commune=9902",dep); check("départemental voit les pré-ZD de 9902",c==200 and len(j)==len(pz2),j)
c,j=req("GET","/api/reporting/calendrier",cen); check("calendrier",c==200 and j.get("dureeJours")==30 and j.get("zdMenagesMax")==150,j)
c,j=req("GET","/api/reporting/anomalies",cen); check("anomalies (national)",c==200 and any(a["type"]=="PREZD_SANS_CARTE" and a["preZdCode"]==codes[1] for a in j),j)
print("  anomalies:",sorted({a["type"] for a in j}),len(j))
c,j=req("GET","/api/reporting/anomalies",dep); check("anomalies (départemental, district 9901)",c==200 and all(a["districtCode"]=="9901" for a in j) and len(j)>0,j)
c,j=req("GET","/api/reporting/anomalies",ctl); check("contrôleur voit les anomalies de son district",c==200,j)
c,j=req("GET","/api/reporting/anomalies",ch); check("chef sans accès aux anomalies",c==403,c)
# signalements (sprint G5)
c,sg=req("POST","/api/signalements",ch,{"categorie":"CARTE_ABSENTE","titre":"Carte absente sur la tablette","description":"La pré-ZD n'affiche pas de fond","preZdCode":codes[1]}); check("chef crée un signalement (responsable labo SIG, équipe déduite)",c==201 and sg.get("responsable")=="LABO_SIG" and sg.get("statut")=="A_TRAITER" and sg.get("equipeCode")=="EQ-D01" and sg.get("communeCode")=="9901",sg)
sid=sg.get("id") if isinstance(sg,dict) else 0
c,j=req("POST","/api/signalements",ch,{"categorie":"AUTRE","titre":""}); check("signalement sans titre refusé",c==400,(c,j))
c,j=req("GET","/api/signalements",ch2); check("chef2 ne voit pas le signalement de l'équipe 1",c==200 and all(x["id"]!=sid for x in j),j)
c,j=req("GET",f"/api/signalements/{sid}",ch2); check("détail hors périmètre refusé à chef2",c==403,(c,j))
c,j=req("GET","/api/signalements",dep); check("départemental voit le signalement de son district",c==200 and any(x["id"]==sid for x in j),j)
c,j=req("PATCH",f"/api/signalements/{sid}",ch,{"statut":"EN_COURS"}); check("le chef ne traite pas",c==403,(c,j))
c,j=req("PATCH",f"/api/signalements/{sid}",dep,{"statut":"RESOLU"}); check("résolution sans réponse refusée",c==400,(c,j))
c,j=req("PATCH",f"/api/signalements/{sid}",dep,{"statut":"EN_COURS","priorite":"HAUTE"}); check("départemental prend en charge",c==200 and j.get("statut")=="EN_COURS" and j.get("prisEnChargePar")=="departemental.demo" and j.get("priorite")=="HAUTE",j)
c,j=req("POST",f"/api/signalements/{sid}/commentaires",ch,{"texte":"Toujours rien après synchro"}); check("le chef commente",c==200 and len(j.get("commentaires",[]))==1,j)
raw,ct=multipart("photo.png",PNG); c,j=req("POST",f"/api/signalements/{sid}/photo",ch,raw=raw,ct=ct); check("photo jointe (PNG)",c==200 and j.get("photo") is True,j)
raw,ct=multipart("photo.txt",b"pas une image"); c,j=req("POST",f"/api/signalements/{sid}/photo",ch,raw=raw,ct=ct); check("photo non image refusée",c==400,(c,j))
c,j=req("GET",f"/api/signalements/{sid}/photo",dep); check("photo lue par le départemental",c==200,c)
c,j=req("PATCH",f"/api/signalements/{sid}",cen,{"statut":"RESOLU","reponse":"Carte redéposée dans CSWeb"}); check("national résout avec réponse",c==200 and j.get("statut")=="RESOLU" and j.get("resoluLe"),j)
c,j=req("GET","/api/signalements/synthese",cen); check("synthèse des signalements",c==200 and j.get("resolus",0)>=1 and "parResponsable" in j and isinstance(j.get("parDistrict"),list),j)
c,j=req("GET","/api/signalements?statut=RESOLU",ch); check("chef voit son signalement résolu",c==200 and any(x["id"]==sid and x["reponse"] for x in j),j)
# alertes métier (sprint G6)
c,j=req("GET","/api/alertes/regles",cen); check("règles d'alerte (types, rappel, canaux)",c==200 and "TABLETTE_SANS_SYNCHRO" in j.get("types",[]) and j.get("rappelHeures")==24 and isinstance(j.get("canauxActifs"),list),j)
c,j=req("POST","/api/alertes/verifier",cen); check("vérification forcée : retard du district 9901 consigné (sans canal) + résumé quotidien",c==200 and any(a["type"]=="RETARD_DISTRICT" and a["districtCode"]=="9901" and a["statut"]=="SANS_CANAL" and a["nbAnomalies"]>0 for a in j.get("alertes",[])) and any(a["type"]=="RESUME_QUOTIDIEN" for a in j.get("alertes",[])),j)
c,j=req("POST","/api/alertes/verifier",cen); check("seconde vérification forcée : nouveau résumé, mêmes retards",c==200 and len(j.get("alertes",[]))>=2,j)
c,j=req("GET","/api/alertes",cen); check("historique des alertes",c==200 and len(j)>=3 and j[0].get("sujet","").startswith("[RGPH-4]"),j)
c,j=req("GET","/api/alertes",ch); check("chef sans accès aux alertes",c==403,c)
c,j=req("POST","/api/alertes/tester",cen); check("test réservé à l'admin",c==403,c)
c,j=req("POST","/api/alertes/tester",adm); check("admin envoie un test (consigné sans canal)",c==200 and j.get("alertes") and j["alertes"][0]["type"]=="TEST",j)
# appareils (sprint G7)
c,j=req("GET","/api/appareils",dep); check("appareils des tablettes du district (source synchro non branchée)",c==200 and j.get("tablettes",0)>=2 and all(l["equipeCode"] in ("EQ-D01","EQ-D02") for l in j.get("lignes",[])) and j.get("source") in ("NON_CONFIGUREE","DISPONIBLE","PANNE","VUE_ABSENTE"),j)
c,j=req("GET","/api/appareils",ch); check("chef sans accès aux appareils",c==403,c)
# export des structures (sprint G13)
c,j=req("GET","/api/exports/structures",cen); check("synthèse nationale des structures (démo) : structures, ménages, par type, source",c==200 and j.get("structures",0)>0 and j.get("menages",0)>0 and j.get("preZd",0)>=1 and sum(j.get("parType",{}).values())==j["structures"] and j.get("sources")==["DEMO"],j)
nat_total=j.get("structures",0) if c==200 else 0
c,j=req("GET","/api/exports/structures?district=9901",dep); check("synthèse du district (départemental) = synthèse nationale sur la zone démo",c==200 and j.get("structures")==nat_total,j)
c,j=req("GET","/api/exports/structures?commune=9999",dep); check("commune hors périmètre : aucune structure",c==200 and j.get("structures")==0,j)
c,j=req("GET","/api/exports/structures?du=2030-01-01&au=2030-01-02",cen); check("filtre de dates hors période : aucune structure",c==200 and j.get("structures")==0,j)
c,j=req("GET","/api/exports/structures?du=2026-12-03&au=2026-12-01",cen); check("dates inversées refusées",c==400,(c,j))
c,csv=req("GET","/api/exports/structures/export.csv",cen); lignes=csv.decode("utf-8-sig").strip().split("\n") if isinstance(csv,bytes) else []
check("export CSV national des structures : en-tête et une ligne par structure",c==200 and len(lignes)==1+nat_total and lignes[0].startswith("region;region_nom;district;district_nom;commune;commune_nom;pre_zd;ilot;numero;type;type_libelle;latitude;longitude") and lignes[1].split(";")[4]=="9901",lignes[:2])
c,gj=req("GET","/api/exports/structures/export.geojson",cen); check("export GeoJSON national : un point par structure avec type_libelle",c==200 and isinstance(gj,dict) and len(gj.get("features",[]))==nat_total and all(f["geometry"]["type"]=="Point" and f["properties"]["type_libelle"] for f in gj["features"]),gj if not isinstance(gj,dict) else list(gj)[:3])
c,j=req("GET","/api/exports/structures",ch); check("chef sans accès aux exports de structures",c==403,c)
c,j=req("GET","/api/reporting/agents",cen); check("performance des agents",c==200 and any(a["login"]==ag[0]["login"] and a["nbIlots"]==3 and a["equipeCode"]=="EQ-D01" for a in j),j)
c,j=req("GET","/api/reporting/agents",ch); check("chef ne voit que ses agents",c==200 and all(a["equipeId"]==e1 for a in j) and len(j)>=2,j)
c,j=req("GET","/api/reporting/territoires",cen); check("territoires : ménages estimés et îlots", any(x["regionCode"]=="99" and not x["districtCode"] and x["menagesEstimes"]==1600 and x["nbIlots"]==48 for x in j), j)
c,j=req("GET","/api/reporting/equipes",cen); check("équipes : district", all(e.get("districtCode")=="9901" for e in j), j)
c,j=req("GET","/api/journal?taille=100",adm); check("journal",c==200 and j.get("totalElements",0)>5,j)
print("  actions:",sorted({x["action"] for x in j.get("content",[])}))
c,j=req("POST","/api/utilisateurs",adm,{"login":"agent.test","nom":"Test","role":"AGENT","equipeId":e1,"motDePasse":"MotDePasse123"}); check("un agent ne se crée pas directement : vivier puis équipe",c==400,(c,j))
c,j=req("POST","/api/utilisateurs",adm,{"login":"dep.test","nom":"Test","role":"SUPERVISEUR_DEPARTEMENTAL","districtCode":"9901","motDePasse":"MotDePasse123"}); check("créer un superviseur départemental",c in(200,201) and j.get("regionCode")=="99",j)
c,j=req("POST","/api/utilisateurs",adm,{"login":"dep2.test","nom":"Test","role":"SUPERVISEUR_DEPARTEMENTAL","motDePasse":"MotDePasse123"}); check("départemental sans district refusé",c==400,(c,j))
c,j=req("POST","/api/utilisateurs",cen,{"login":"admin2","nom":"X","role":"ADMIN","motDePasse":"MotDePasse123"}); check("national ne crée pas d'ADMIN",c==403 or c==400,(c,j))
# --- import des comptes web en un fichier (comme le team.xlsx de Kairos, demande du 12/12) : login;nom;prenom;telephone;email;profil;zone;mot_de_passe
csvc=("login;nom;prenom;telephone;email;profil;zone;mot_de_passe\n"
      "imp.reg;IMPORT;Reg;0340000011;;superviseur régional;99;\n"
      "imp.dep;IMPORT;Dep;;;SUPERVISEUR_DEPARTEMENTAL;9901;MotDePasseImport1\n"
      "imp.ctl;IMPORT;Ctl;;;CONTROLEUR;9901;\n"
      "imp.geo;IMPORT;Geo;;;GEOMATICIEN;;\n"
      "dep.test;Test;Nouveau;;;SUPERVISEUR_DEPARTEMENTAL;9901;\n"
      "imp.agent;IMPORT;Ag;;;AGENT;;\n"
      "imp.zone;IMPORT;Zo;;;SUPERVISEUR_REGIONAL;9999;\n"
      "Bad Login;IMPORT;X;;;ADMIN;;\n").encode("utf-8")
body,ct=multipart("comptes.csv",csvc); c,ic=req("POST","/api/utilisateurs/import",adm,raw=body,ct=ct)
check("import des comptes : 4 créés, 1 mis à jour, 3 erreurs (agent, zone inconnue, login invalide)", c==200 and ic["crees"]==4 and ic["existants"]==1 and ic["erreurs"]==3, ic if c!=200 else [(l["login"],l["statut"],l["message"]) for l in ic["lignes"]])
lic={l["login"]:l for l in (ic["lignes"] if c==200 else [])}
check("mot de passe tiré au hasard renvoyé une fois pour imp.reg, pas pour imp.dep (fourni)", bool(lic.get("imp.reg",{}).get("motDePasse")) and not lic.get("imp.dep",{}).get("motDePasse"), {k:bool(v.get("motDePasse")) for k,v in lic.items()})
check("contrôleur importé : code tablette à 4 chiffres", (lic.get("imp.ctl",{}).get("motDePasse") or "").isdigit() and len(lic.get("imp.ctl",{}).get("motDePasse") or "")==4, lic.get("imp.ctl"))
c,j=req("GET","/api/utilisateurs",adm); ur={u["login"]:u for u in (j if c==200 else [])}
check("imp.reg : superviseur régional de la région 99 ; dep.test : prénom mis à jour", ur.get("imp.reg",{}).get("role")=="SUPERVISEUR_REGIONAL" and ur.get("imp.reg",{}).get("regionCode")=="99" and ur.get("dep.test",{}).get("prenom")=="Nouveau", (ur.get("imp.reg"),ur.get("dep.test")))
if lic.get("imp.reg",{}).get("motDePasse"):
    treg=login("imp.reg",lic["imp.reg"]["motDePasse"]); c,j=req("GET","/api/auth/me",treg); check("connexion avec le mot de passe généré, à changer à la première connexion", c==200 and j.get("motDePasseAChanger") is True, j)
body,ct=multipart("comptes.csv",csvc); c,ic2=req("POST","/api/utilisateurs/import",adm,raw=body,ct=ct); check("import des comptes rejoué : 0 créé, 5 mis à jour", c==200 and ic2["crees"]==0 and ic2["existants"]==5, ic2 if c!=200 else {k:ic2[k] for k in ("crees","existants","erreurs")})
body,ct=multipart("comptes.csv",csvc); c,j=req("POST","/api/utilisateurs/import",cen,raw=body,ct=ct); check("national n'importe pas les comptes", c==403, c)
# --- rôles et droits comme KATS (12/12) : catalogue de permissions, rôles paramétrables par l'ADMIN, comptes multi-rôles, effet immédiat
c,m=req("GET","/api/droits",adm); check("matrice des droits : ≥ 40 permissions, 8 rôles système, journal", c==200 and len(m["permissions"])>=40 and len([r for r in m["roles"] if r["systeme"]])==8 and isinstance(m["journal"],list), (c, len(m.get("permissions",[])), len(m.get("roles",[]))) if c==200 else m)
c,j=req("GET","/api/droits",cen); check("matrice des droits refusée au superviseur national", c==403, c)
radm=next((r for r in m["roles"] if r["code"]=="ADMIN"),{}); rdep=next((r for r in m["roles"] if r["code"]=="SUPERVISEUR_DEPARTEMENTAL"),{})
tab={p["code"] for p in m["permissions"] if p["domaine"]=="TABLETTE"}
check("rôle ADMIN : droits du 03/12 (tout le web sauf décider les découpages et récupérer une commune, rien de tablette) ; départemental : ni comptes.gerer ni cartes.telecharger", set(radm.get("permissions",[]))=={p["code"] for p in m["permissions"]}-tab-{"decoupages.decider","communes.recuperer"} and len(tab)==3 and "comptes.gerer" not in rdep.get("permissions",[]) and "cartes.telecharger" not in rdep.get("permissions",[]), (len(radm.get("permissions",[])), rdep.get("permissions")))
c,j=req("PUT",f"/api/droits/roles/{radm.get('id')}",adm,{"libelle":"Administrateur","description":None,"permissions":[p for p in radm.get("permissions",[]) if p!="comptes.gerer"]}); check("l'ADMIN ne peut pas perdre comptes.gerer (verrouillée)", c==400, (c,j))
c,j=req("POST","/api/droits/roles",adm,{"code":"csweb test","libelle":"x","permissions":[]}); check("code de rôle invalide refusé", c==400, c)
c,rn=req("POST","/api/droits/roles",adm,{"code":"CSWEB_TEST","libelle":"Contrôle CSWeb (test)","description":"Rôle créé par l'e2e","permissions":["cartes.telecharger","zd.lire"]}); check("création du rôle CSWEB_TEST avec 2 permissions", c==200 and rn.get("code")=="CSWEB_TEST" and sorted(rn.get("permissions",[]))==["cartes.telecharger","zd.lire"] and rn.get("systeme") is False, rn)
c,j=req("POST","/api/droits/roles",adm,{"code":"CSWEB_TEST","libelle":"doublon","permissions":[]}); check("rôle en doublon refusé", c in (400,409), c)
c,j=req("GET","/api/utilisateurs",adm); udep=next((u for u in j if u["login"]=="departemental.demo"),{})
c,j=req("GET",f"/api/equipes/{e1}/cas-csweb",dep); check("avant attribution : départemental sans cartes.telecharger", c==403, c)
corps={"nom":udep.get("nom"),"prenom":udep.get("prenom"),"telephone":udep.get("telephone"),"email":udep.get("email"),"role":"SUPERVISEUR_DEPARTEMENTAL","equipeId":None,"regionCode":udep.get("regionCode"),"districtCode":udep.get("districtCode"),"actif":True,"roles":["CSWEB_TEST"]}
c,j=req("PUT",f"/api/utilisateurs/{udep.get('id')}",adm,corps); check("rôle CSWEB_TEST attribué à departemental.demo (profil de base inchangé)", c==200 and j.get("roles")==["CSWEB_TEST"] and j.get("role")=="SUPERVISEUR_DEPARTEMENTAL", j)
c,j=req("GET","/api/auth/me",dep); check("effet immédiat sans reconnexion : /me expose cartes.telecharger", c==200 and "cartes.telecharger" in (j.get("permissions") or []) and "comptes.gerer" not in (j.get("permissions") or []), j.get("permissions") if c==200 else j)
c,j=req("GET",f"/api/equipes/{e1}/cas-csweb",dep); check("après attribution : cas CSWeb ouverts au départemental", c==200, c)
c,j=req("DELETE",f"/api/droits/roles/{rn.get('id')}",adm); check("suppression refusée tant que le rôle est attribué", c in (400,409), c)
c,j=req("PUT",f"/api/droits/roles/{rn.get('id')}",adm,{"libelle":"Contrôle CSWeb (test)","description":None,"permissions":["zd.lire"]}); check("permission retirée du rôle", c==200 and j.get("permissions")==["zd.lire"], j)
c,j=req("GET",f"/api/equipes/{e1}/cas-csweb",dep); check("retrait immédiat : cas CSWeb de nouveau refusés", c==403, c)
c,m=req("GET","/api/droits",adm); check("journal des droits : ROLE_CREE, ROLES_ATTRIBUES et ROLE_MODIFIE tracés, rôle CSWEB_TEST = 1 compte", {"ROLE_CREE","ROLES_ATTRIBUES","ROLE_MODIFIE"} <= {e["action"] for e in m["journal"]} and next((r["comptes"] for r in m["roles"] if r["code"]=="CSWEB_TEST"),None)==1, ([e["action"] for e in m["journal"][:6]], [(r["code"],r["comptes"]) for r in m["roles"] if not r["systeme"]]))
csvr=("login;nom;prenom;telephone;email;profil;zone;mot_de_passe\nimp.multi;IMPORT;Multi;;;SUPERVISEUR_REGIONAL,CSWEB_TEST;99;\nimp.inconnu;IMPORT;Inc;;;SUPERVISEUR_REGIONAL,ROLE_INEXISTANT;99;\n").encode("utf-8")
body,ct=multipart("comptes.csv",csvr); c,ic3=req("POST","/api/utilisateurs/import",adm,raw=body,ct=ct); check("import : profil « SUPERVISEUR_REGIONAL,CSWEB_TEST » accepté, rôle inconnu en erreur", c==200 and ic3["crees"]==1 and ic3["erreurs"]==1, ic3 if c!=200 else [(l["login"],l["statut"],l["message"]) for l in ic3["lignes"]])
c,j=req("GET","/api/utilisateurs",adm); um=next((u for u in j if u["login"]=="imp.multi"),{}); check("imp.multi : régional + rôle CSWEB_TEST", um.get("role")=="SUPERVISEUR_REGIONAL" and um.get("roles")==["CSWEB_TEST"], um)
corps["roles"]=[]; c,j=req("PUT",f"/api/utilisateurs/{udep.get('id')}",adm,corps); um["roles"]=[]
c,j=req("PUT",f"/api/utilisateurs/{um.get('id')}",adm,{"nom":um.get("nom"),"prenom":um.get("prenom"),"telephone":None,"email":None,"role":"SUPERVISEUR_REGIONAL","equipeId":None,"regionCode":"99","districtCode":None,"actif":True,"roles":[]})
c,j=req("DELETE",f"/api/droits/roles/{rn.get('id')}",adm); check("rôle retiré des comptes puis supprimé", c in (200,204), (c,j))
c,j=req("DELETE",f"/api/droits/roles/{radm.get('id')}",adm); check("un rôle système ne se supprime pas", c==400, c)
# --- mots de passe des comptes web (sprint G17) : mot de passe initial à changer, mot de passe oublié, verrou visible et déblocage
c,j=req("GET","/api/utilisateurs",adm); dt=[u for u in j if u["login"]=="dep.test"]; check("nouveau compte web : mot de passe initial à changer",bool(dt) and dt[0].get("motDePasseAChanger") is True,dt)
dtt=login("dep.test","MotDePasse123")
c,j=req("GET","/api/auth/me",dtt); check("/me signale le mot de passe initial",c==200 and j.get("motDePasseAChanger") is True,j)
c,j=req("POST","/api/auth/mot-de-passe",dtt,{"ancien":"MotDePasse123","nouveau":"MotDePasse456"}); check("changement du mot de passe initial",c==204,(c,j))
c,j=req("GET","/api/auth/me",dtt); check("drapeau levé après changement",c==200 and j.get("motDePasseAChanger") is False,j)
c,j=req("POST","/api/auth/mot-de-passe-oublie",body={"identifiant":"dep.test"}); check("mot de passe oublié sans SMTP : réponse neutre",c==200 and j.get("courrielDisponible") is False and "superviseur" in j.get("message",""),j)
c,j2=req("POST","/api/auth/mot-de-passe-oublie",body={"identifiant":"inconnu.xyz"}); check("mot de passe oublié : même réponse pour un compte inconnu",c==200 and j2==j,j2)
c,j=req("GET","/api/auth/reinitialiser/jeton-bidon"); check("jeton de réinitialisation inconnu : invalide",c==200 and j.get("valide") is False,j)
c,j=req("POST","/api/auth/reinitialiser",body={"jeton":"jeton-bidon","motDePasse":"MotDePasse789"}); check("réinitialisation avec un jeton inconnu refusée",c==400,(c,j))
for _ in range(10): req("POST","/api/auth/login",body={"login":"dep.test","motDePasse":"faux"})
c,j=req("POST","/api/auth/login",body={"login":"dep.test","motDePasse":"MotDePasse456"}); check("10 échecs : connexion bloquée (429)",c==429,(c,j))
c,j=req("GET","/api/utilisateurs",adm); dt=[u for u in j if u["login"]=="dep.test"]; check("verrou visible dans la liste des comptes",bool(dt) and bool(dt[0].get("verrouilleJusquA")),dt)
c,j=req("POST",f"/api/utilisateurs/{dt[0]['id']}/deverrouiller",adm,{}); check("déblocage par l'administrateur",c==200 and not j.get("verrouilleJusquA"),(c,j))
dtt=login("dep.test","MotDePasse456"); check("connexion possible après déblocage (login et adresse libérés)",bool(dtt))
c,j=req("GET","/api/journal?taille=50",adm); check("déblocage journalisé",c==200 and any(x.get("action")=="COMPTE_DEVERROUILLE" for x in (j.get("content",[]) if isinstance(j,dict) else [])),j if c!=200 else "")

# ---- retours du 01/12 : situation des communes, fichiers par pré-ZD, import des comptes, modèles ----
def multiparts(fichiers,fields={},champ="fichiers"):
    b=uuid.uuid4().hex; out=b""
    for k,v in fields.items(): out+=f"--{b}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
    for name,content in fichiers:
        out+=f"--{b}\r\nContent-Disposition: form-data; name=\"{champ}\"; filename=\"{name}\"\r\nContent-Type: application/octet-stream\r\n\r\n".encode()+content+b"\r\n"
    return out+f"--{b}--\r\n".encode(),"multipart/form-data; boundary="+b
c,com=req("GET","/api/referentiel/communes",cen); sit={x["code"]:x for x in com}
check("commune 9902 : situation COMPLETE (toutes pré-ZD affectées)", sit["9902"]["situation"]=="COMPLETE" and sit["9902"]["preZdAffectees"]==sit["9902"]["nbPreZd"], sit.get("9902"))
check("commune 9901 : situation PARTIELLE + région", sit["9901"]["situation"]=="PARTIELLE" and sit["9901"]["regionNom"]=="Région démo", sit.get("9901"))
c,pz=req("GET","/api/pre-zd",cen); pzd={p["code"]:p for p in pz}
check("pré-ZD : code CSWeb, district, région", pzd[codes[0]]["codeCsweb"]==codes[0].replace("_","") and pzd[codes[0]]["districtNom"]=="District démo" and pzd[codes[0]]["regionCode"]=="99", pzd.get(codes[0]))
check("pré-ZD : carte publiée visible (carte.version)", pzd[codes[0]].get("carte") and pzd[codes[0]]["carte"]["version"]==1 and pzd[codes[0]].get("limite") is None, pzd[codes[0]].get("carte"))
poly=lambda d: json.dumps({"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Polygon","coordinates":[[[47.5,-18.9],[47.5+d,-18.9],[47.5+d,-18.9-d],[47.5,-18.9-d],[47.5,-18.9]]]}}]}).encode()
cible=codes[1]; c7=cible.replace("_","")
body,ct=multiparts([("carte_quelconque.mbtiles",mbt(os.path.join(S,"m2.mbtiles"))),("lim_"+c7+".geojson",poly(0.02)),("ilot_"+c7+"_01.geojson",poly(0.01)),("ilot_"+c7+"_2.geojson",poly(0.005))],{"zoneTamponM":"150"})
c,depo=req("POST",f"/api/paquets/pre-zd/{cible}",adm,raw=body,ct=ct); check("dépôt carte + lim + 2 îlots pour "+cible+" (plus de fichier ilots_ réuni)",c==200 and len(depo)==4,depo)
if c==200:
    chemins={d["cheminCsweb"] for d in depo}
    check("carte DEPOSE dans CSWeb, GeoJSON gardés en base seulement (SANS_OBJET : limites dans REF_PREZD/ILOT)", all(d.get("depotCsweb")==("DEPOSE" if d["cheminCsweb"].endswith(".mbtiles") else "SANS_OBJET") for d in depo), [(d["cheminCsweb"],d.get("depotCsweb"),d.get("depotErreur")) for d in depo])
    check("chemins CSWeb map/ et lim/", chemins=={"map/map_"+c7+".mbtiles","lim/lim_"+c7+".geojson","lim/ilot_"+c7+"_01.geojson","lim/ilot_"+c7+"_02.geojson"}, chemins)
    reunis=[d for d in depo if d["type"]=="LIMITE_ILOTS_PREZD"]
    check("plus de fichier ilots_<prezd>.geojson généré (refonte : limites dans les cas ILOT)", len(reunis)==0, reunis)
c,pz=req("GET","/api/pre-zd?commune=9901",cen); pzd={p["code"]:p for p in pz}
check("pré-ZD "+cible+" : carte, limite, 6 îlots avec GeoJSON (contours démo + 2 déposés)", pzd[cible].get("carte") and pzd[cible].get("limite") and pzd[cible]["nbIlotsAvecGeojson"]==6 and pzd[cible]["nbIlots"]==6, {k:pzd[cible][k] for k in ("carte","limite","nbIlotsAvecGeojson","nbIlots")})
body,ct=multiparts([("lim_"+c7+".geojson",poly(0.03))]); c,dep2=req("POST",f"/api/paquets/pre-zd/{cible}",adm,raw=body,ct=ct)
check("remplacement de la limite → v2, ancienne retirée", c==200 and dep2[0]["version"]==2 and dep2[0]["remplace"], dep2)
body,ct=multiparts([("lim_"+c7+".geojson",b"pas du json")]); c,j=req("POST",f"/api/paquets/pre-zd/{cible}",adm,raw=body,ct=ct); check("GeoJSON invalide refusé",c>=400,(c,j))
body,ct=multiparts([("x.mbtiles",b"pas sqlite"*5)]); c,j=req("POST",f"/api/paquets/pre-zd/{cible}",adm,raw=body,ct=ct); check("MBTiles invalide refusé (dépôt pré-ZD)",c>=400,(c,j))
body,ct=multiparts([("lim.geojson",poly(0.01))]); c,j=req("POST",f"/api/paquets/pre-zd/{cible}",dep,raw=body,ct=ct); check("départemental ne dépose pas",c==403,c)
c,h=req("GET",f"/api/paquets/pre-zd/{cible}",dep); check("historique des fichiers (départemental)",c==200 and len(h)>=5 and sum(1 for x in h if x["statut"]=="RETIRE")==1,(c,len(h) if isinstance(h,list) else h))
check("historique : les cartes publiées sont DEPOSE, les GeoJSON et le retiré SANS_OBJET", all((x["depotCsweb"]=="DEPOSE") if x["statut"]=="PUBLIE" and x["nomFichier"].endswith(".mbtiles") else (x["depotCsweb"]=="SANS_OBJET") for x in h), [(x["nomFichier"],x["statut"],x["depotCsweb"]) for x in h])
# carte de commune : un nom hors convention est accepté et renommé (avertissement rouge côté écran) ; rapprochement avec le dossier CSWeb
body,ct=multiparts([("carte_de_la_commune.mbtiles",mbt(os.path.join(S,"m2.mbtiles")))],champ="fichier"); c,cc=req("POST","/api/paquets/commune/9901",adm,raw=body,ct=ct)
check("carte de commune : nom quelconque accepté et renommé map/map_9901.mbtiles", c==200 and cc.get("cheminCsweb")=="map/map_9901.mbtiles" and cc.get("nomOrigine")=="carte_de_la_commune.mbtiles" and cc.get("depotCsweb")=="DEPOSE", (c,cc))
body,ct=multiparts([("carte.txt",b"x")],champ="fichier"); c,j=req("POST","/api/paquets/commune/9901",adm,raw=body,ct=ct); check("carte de commune : autre chose qu'un .mbtiles refusé",c>=400,(c,j))
c,rp=req("POST","/api/paquets/rapprochement",adm); # le volume CSWeb de la pile de test peut contenir des fichiers copiés à la main lors d'essais précédents : seuls les fichiers déposés par la plateforme doivent être reconnus inchangés
check("rapprochement CSWeb (admin) : les fichiers déposés par la plateforme sont inchangés", c==200 and rp.get("cswebLisible") and rp.get("examines")>=2 and rp.get("inchanges")>=2 and not any(e.startswith(("map/map_"+c7+".", "lim/lim_"+c7+".", "lim/ilot_"+c7+"_")) for e in rp.get("enregistres",[])), rp)
c,j=req("GET","/api/paquets/rapprochement",cen); check("dernier rapprochement lisible (national)", c==200 and j.get("le")==rp.get("le"), (c,j))
c,j=req("POST","/api/paquets/rapprochement",dep); check("rapprochement refusé au départemental",c==403,c)
c,j=req("POST","/api/systeme/depots/relancer",cen); check("relance des dépôts : rien en attente", c==200 and j["cswebActif"] and j["echecs"]==0 and j["enAttente"]==0, j)
c,j=req("POST","/api/systeme/depots/relancer",dep); check("relance des dépôts refusée au départemental", c==403, c)
c,pz=req("GET","/api/pre-zd?commune=9901",cen); sl=next((p.get("suiviLimites") or {} for p in pz if p["code"]==codes[0]),{}) if c==200 else {}
check("suivi des limites : REF_PREZD de la pré-ZD affectée écrit et reçu par CSWeb, limite datée", sl.get("refPrezdVersion") and (sl.get("refPrezdEnvoyee") or 0)>=sl["refPrezdVersion"] and sl.get("limiteMajLe") and sl.get("ilotsCas",0)>=1 and sl.get("ilotsEnErreur")==0, sl)
c,man=req("GET",f"/api/equipes/{e1}/manifeste",cen); mp={x["code"]:x for x in man.get("pre_zd",[])}
check("manifeste : limite + chemin map/ + îlots avec limite", mp[cible].get("limite") and mp[cible]["raster"]["chemin"]=="map/map_"+c7+".mbtiles" and sum(1 for i in mp[cible]["ilots"] if i.get("limite"))==2, mp.get(cible))
c,an=req("GET","/api/reporting/anomalies",cen); check("anomalie PREZD_SANS_CARTE levée pour "+cible, not any(a["type"]=="PREZD_SANS_CARTE" and a["preZdCode"]==cible for a in an), [a for a in an if a["preZdCode"]==cible])
# modèles
for t in ["communes","pre-zd","ilots","agents","comptes","geometries-prezd","limite-ilot"]:
    r=urllib.request.Request(B+"/api/referentiel/modeles/"+t,headers={"Authorization":"Bearer "+cen})
    try:
        with op.open(r) as x: c=x.status; cd=x.headers.get("Content-Disposition",""); t2=x.read()
    except urllib.error.HTTPError as e: c=e.code; cd=""; t2=b""
    check("modèle "+t, c==200 and "modele_" in cd and len(t2)>20, (c,cd))
# vivier des agents de terrain (CSV nom;prenom;telephone;email;zone), puis composition des équipes par l'admin
csv=("nom;prenom;telephone;email;zone\n"
     "RAKOTO;Jean;0340000001;;9901\nRABE;Marie;0340000002;;9901\nRANDRIA;Paul;;;9901\n"
     "RASOA;Lala;;;99\nRAZAFY;Hery;;;\n;SansNom;;;\nX;Y;;;9999\n").encode("utf-8")
body,ct=multipart("agents.csv",csv); c,imp=req("POST","/api/agents-terrain/import",cen,raw=body,ct=ct)
check("import du vivier : 5 agents créés, 2 erreurs (nom manquant, zone inconnue)", c==200 and imp["crees"]==5 and imp["erreurs"]==2, imp if c!=200 else {k:imp[k] for k in ("crees","existants","erreurs")})
c,imp2=req("POST","/api/agents-terrain/import",cen,raw=body,ct=ct); check("import rejoué : 5 existants, aucun doublon", c==200 and imp2["crees"]==0 and imp2["existants"]==5, imp2 if c!=200 else {k:imp2[k] for k in ("crees","existants","erreurs")})
body,ct=multipart("agents.csv",csv); c,j=req("POST","/api/agents-terrain/import",ch,raw=body,ct=ct); check("chef d'équipe n'importe pas le vivier",c==403,c)
c,viv=req("GET","/api/agents-terrain?disponibles=true",cen); check("vivier : agents disponibles listés", c==200 and len(viv)>=5, viv if c!=200 else len(viv))
vid={(a["nom"],a["prenom"]):a["id"] for a in (viv if c==200 else [])}
chefT=None
if len(vid)>=5:
    c,eqc=req("POST","/api/equipes",ch,{"phase":1,"chefId":vid[("RAKOTO","Jean")],"agentIds":[vid[("RABE","Marie")],vid[("RANDRIA","Paul")]]}); check("un chef d'équipe ne compose pas d'équipe",c==403,c)
    c,eqc=req("POST","/api/equipes",adm,{"phase":1,"chefId":vid[("RAKOTO","Jean")],"agentIds":[vid[("RABE","Marie")],vid[("RANDRIA","Paul")]]})
    check("équipe terrain composée : code 003 (EQ-D01/EQ-D02 occupent 1 et 2), zone du chef 9901", c in(200,201) and eqc["equipe"]["code"]=="003" and eqc["equipe"]["districtCode"]=="9901" and eqc["equipe"]["regionCode"]=="99", eqc)
    if c in(200,201):
        cp={x["login"]:x for x in eqc["comptes"]}
        check("logins ZXXXYY : chef 100300, agents 100301 et 100302", set(cp)=={"100300","100301","100302"} and cp["100300"]["role"]=="CHEF_EQUIPE", list(cp))
        check("code tablette à 4 chiffres rendu une fois", len(cp["100300"]["motDePasse"])==4 and cp["100300"]["motDePasse"].isdigit(), cp["100300"])
        check("comptes synchronisés dans CSWeb (rôle accepté)", all(not x.get("cswebErreur") for x in cp.values()), [(k,v.get("cswebErreur")) for k,v in cp.items()])
        c,j=req("POST","/api/auth/login",body={"login":"100300","motDePasse":cp["100300"]["motDePasse"]}); check("le chef composé se connecte avec son code",c==200 and j.get("utilisateur",{}).get("role")=="CHEF_EQUIPE" and j["utilisateur"].get("phase")==1,(c,j if c!=200 else j["utilisateur"]))
        e3=eqc["equipe"]["id"]
        c,_=req("POST",f"/api/equipes/{e3}/manifeste/publier",cen); c,cas3=req("GET",f"/api/equipes/{e3}/cas-csweb",adm)
        check("cas EQUIPE_TERRAIN : un par chef et agent (clé = login ZXXXYY)", c==200 and {x["cle"].strip() for x in cas3 if x["dictionnaire"]=="EQUIPE_TERRAIN_DICT" and x["actif"]}>={"100300","100301","100302"}, [(x["dictionnaire"],x["cle"]) for x in cas3])
        c,j=req("POST",f"/api/equipes/{e3}/membres",cen,{"agentIds":[vid[("RAZAFY","Hery")]]}); check("national ajoute un agent du vivier : login 100303 à la suite", c in(200,201) and [x["login"] for x in j["comptes"]]==["100303"], j)
        c,j=req("POST","/api/equipes",adm,{"phase":1,"chefId":vid[("RAKOTO","Jean")]}); check("chef déjà membre d'une équipe refusé",c==409,c)
        c,j=req("POST","/api/equipes",adm,{"phase":0,"chefId":vid[("RASOA","Lala")]}); check("équipe de formation (phase 0) : code 001 et login 000100, région 99 seule", c in(200,201) and j["equipe"]["code"]=="001" and j["comptes"][0]["login"]=="000100" and j["equipe"]["regionCode"]=="99" and not j["equipe"].get("districtCode"), j)
        c,m=req("GET",f"/api/equipes/{e3}/membres",cen); check("membres : le superviseur relit les codes tablette", c==200 and len(m)==4 and all(len(x.get("motDePasse") or "")==4 for x in m), m)
        c,m2=req("GET",f"/api/equipes/{e3}/membres",ch); check("un chef ne voit pas les codes tablette", c==403 or (c==200 and all(not x.get("motDePasse") for x in m2)), (c,m2))
        c,j=req("GET","/api/reporting/equipes",cen); check("avancement équipes porte la phase", c==200 and any(e["equipeCode"]=="003" and e["phase"]==1 for e in j), [(e["equipeCode"],e.get("phase")) for e in j])
        c,us=req("GET","/api/utilisateurs",cen); chefT=[u for u in us if u["login"]=="100300"]; chefT=chefT[0] if chefT else None

# --- comptes tablette : rôle CSWeb en chaîne, code à 4 chiffres, recréation dans CSWeb
if chefT:
    c,j=req("POST",f"/api/utilisateurs/{chefT['id']}/mot-de-passe",cen,{"motDePasse":"123"}); check("code tablette à 3 chiffres refusé",c==400,(c,j))
    c,j=req("POST",f"/api/utilisateurs/{chefT['id']}/mot-de-passe",cen,{"motDePasse":"6543"}); check("code tablette à 4 chiffres accepté et poussé dans CSWeb",c==200 and j.get("cswebSynchroLe") and not j.get("cswebErreur"),(c,j))
    c,j=req("POST","/api/auth/login",body={"login":"100300","motDePasse":"6543"}); check("le chef se connecte avec le code à 4 chiffres",c==200,c)
    c,rc=req("POST",f"/api/utilisateurs/{chefT['id']}/compte-tablette",cen,{}); check("recréation du compte tablette : nouveau code à 4 chiffres rendu une fois",c==200 and len(rc.get("motDePasse",""))==4 and rc["motDePasse"].isdigit() and rc["utilisateur"]["cswebSynchroLe"],(c,rc))
    if c==200:
        c,j=req("POST","/api/auth/login",body={"login":"100300","motDePasse":rc["motDePasse"]}); check("le chef se connecte avec le code recréé",c==200,c)
    c,j=req("POST",f"/api/utilisateurs/{chefT['id']}/compte-tablette",ch,{}); check("un chef ne recrée pas de compte tablette",c==403,c)
c,us=req("GET","/api/utilisateurs",cen); web=[u for u in us if u["login"]=="regional.demo"]
if web:
    c,j=req("POST",f"/api/utilisateurs/{web[0]['id']}/mot-de-passe",adm,{"motDePasse":"1234567"}); check("mot de passe web de 7 caractères refusé",c==400,(c,j))
    c,j=req("POST",f"/api/utilisateurs/{web[0]['id']}/compte-tablette",adm,{}); check("pas de compte tablette pour un profil web",c==400,(c,j))

# --- carte en cascade
c,j=req("GET","/api/carte/regions",cen); check("carte régions : 1 région avec contour", c==200 and len(j["unites"])==1 and j["unites"][0]["code"]=="99" and len(json.loads(j["geojson"])["features"])==1, j if c!=200 else [(u["code"],u["situation"],u["nbPreZd"],u["preZdAffectees"]) for u in j["unites"]])
if c==200:
    u=j["unites"][0]; check("région : 8 pré-ZD, situation agrégée EN_COURS ou TERMINEE, démo signalée", u["nbPreZd"]==8 and u["preZdAffectees"]>=2 and u["situation"] in ("EN_COURS","TERMINEE") and j["demo"] is True, (u,j["demo"]))
    f=json.loads(j["geojson"])["features"][0]; check("propriétés GeoJSON = indicateurs", f["properties"]["code"]=="99" and "tauxAvancement" in f["properties"], f["properties"])
c,j=req("GET","/api/carte/districts?region=99",cen); check("carte districts de la région 99", c==200 and len(j["unites"])==1 and j["parentNom"]=="Région démo", j if c!=200 else j["unites"])
c,j=req("GET","/api/carte/communes?district=9901",cen); check("carte communes : 2 communes, contours présents", c==200 and len(j["unites"])==2 and len(json.loads(j["geojson"])["features"])==2, j if c!=200 else [(u["code"],u["situation"]) for u in j["unites"]])
c,j=req("GET","/api/carte/pre-zd?commune=9901",cen); check("carte pré-ZD de la commune 9901 : 4 pré-ZD", c==200 and len(j["unites"])==4 and j["niveau"]=="prezd", j if c!=200 else [(u["code"],u["situation"],u["structures"]) for u in j["unites"]])
if c==200:
    aff=[u for u in j["unites"] if u["situation"]!="NON_AFFECTEE"]; non=[u for u in j["unites"] if u["situation"]=="NON_AFFECTEE"]
    check("pré-ZD affectées avec structures démo > 0, non affectées à 0", aff and all(u["structures"]>0 for u in aff) and all(u["structures"]==0 for u in non), [(u["code"],u["situation"],u["structures"]) for u in j["unites"]])
c,t=req("GET",f"/api/carte/pre-zd/{codes[0]}",cen); check("tableau de bord pré-ZD : concessions, répartitions, îlots GeoJSON, limite", c==200 and t["concessions"]>0 and t["parType"] and t["parAgent"] and t["parJour"] and len(json.loads(t["ilotsGeojson"])["features"])==6 and t["limiteGeojson"] and t["carteDisponible"], t if c!=200 else {k:t[k] for k in ("concessions","batiments","menages","personnes","carteDisponible")})
c,fc=req("GET",f"/api/carte/pre-zd/{codes[0]}/concessions",cen); check("concessions GeoJSON = même nombre que le tableau", c==200 and len(fc["features"])==t.get("concessions"), (c, len(fc.get("features",[])) if c==200 else fc))
if c==200 and fc["features"]:
    pr=fc["features"][0]["properties"]; c,f=req("GET",f"/api/carte/pre-zd/{codes[0]}/concessions/{pr['cle']}",cen)
    check("fiche d'une concession", c==200 and f["cle"]==pr["cle"] and f["typeLibelle"] and "Clé CSPro" in f["details"], f)
    c,f=req("GET",f"/api/carte/pre-zd/{codes[0]}/concessions/INEXISTANTE",cen); check("concession inconnue → 404", c==404, c)
c,f=req("GET",f"/api/carte/pre-zd/{codes[0]}/fond",cen); check("fond raster : métadonnées du MBTiles publié", c==200 and f["format"]=="png" and f["zoomMax"]==14 and len(f["emprise"])==4, f)
r2=urllib.request.Request(B+f"/api/carte/pre-zd/{codes[0]}/tuiles/14/{TUILE[0]}/{TUILE[1]}",headers={"Authorization":"Bearer "+cen})
try:
    with op.open(r2) as x: ct2=x.headers.get("Content-Type"); n2=len(x.read()); c2=x.status
except urllib.error.HTTPError as e: c2=e.code; ct2=None; n2=0
check("tuile 14 lue dans le MBTiles (PNG)", c2==200 and ct2=="image/png" and n2>60, (c2,ct2,n2))
try:
    with op.open(urllib.request.Request(B+f"/api/carte/pre-zd/{codes[0]}/tuiles/14/0/0",headers={"Authorization":"Bearer "+cen})) as x: c3=x.status
except urllib.error.HTTPError as e: c3=e.code
check("tuile absente → 204 (vide)", c3==204, c3)
c,f=req("GET","/api/carte/pre-zd/9902_004/fond",cen); check("pré-ZD sans raster → 404", c==404, c)
c,j=req("GET","/api/carte/regions",cen); check("choroplèthe : taux de pré-ZD avec données sur chaque unité et dans le GeoJSON",c==200 and all("tauxDonnees" in u and 0<=u["tauxDonnees"]<=100 for u in j["unites"]) and all("tauxDonnees" in f["properties"] for f in json.loads(j["geojson"])["features"]),j if c!=200 else [(u["code"],u.get("tauxDonnees")) for u in j["unites"]])
c,j=req("GET","/api/carte/regions",sup); check("régional : sa région seulement", c==200 and [u["code"] for u in j["unites"]]==["99"], j if c!=200 else [u["code"] for u in j["unites"]])
c,j=req("GET","/api/carte/communes?district=9901",dep); check("départemental voit les communes de son district", c==200 and len(j["unites"])==2, j if c!=200 else len(j["unites"]))
c,j=req("GET","/api/carte/regions",ch); check("chef d'équipe : pas d'accès à la carte", c==403, c)
# --- rapport de coordination hebdomadaire (sprint G9)
c,r=req("POST","/api/rapports/hebdomadaire",cen,{}); check("génération du rapport hebdomadaire national",c in(200,201) and r.get("id") and r.get("regionCode") is None and r.get("tailleOctets",0)>1000,r)
c,pdf=req("GET",f"/api/rapports/{r['id']}/fichier",cen); check("téléchargement du PDF",c==200 and isinstance(pdf,bytes) and pdf[:4]==b"%PDF",(c,type(pdf)))
c,rp=req("POST","/api/rapports/hebdomadaire?du=2026-11-01&au=2026-11-30",cen,{}); check("rapport sur une période choisie",c in(200,201) and rp.get("periodeDu")=="2026-11-01" and rp.get("periodeAu")=="2026-11-30" and "01/11/2026" in rp.get("titre",""),rp)
c,j=req("POST","/api/rapports/hebdomadaire?du=2026-12-03&au=2026-12-01",cen,{}); check("période inversée refusée",c==400,(c,j))
c,rr=req("POST","/api/rapports/hebdomadaire",sup,{}); check("rapport régional limité à la région du superviseur",c in(200,201) and rr.get("regionCode")=="99" and "99" in rr.get("titre",""),rr)
c,j=req("GET","/api/rapports",cen); check("archive : les deux rapports visibles du national",c==200 and {x["id"] for x in j}>={r["id"],rr["id"]},j if c!=200 else len(j))
c,j=req("GET","/api/rapports",ch); check("chef d'équipe : pas d'accès aux rapports",c==403,c)
c,j=req("GET","/api/journal?taille=20",adm); check("journal : RAPPORT_GENERE",c==200 and any(x.get("action")=="RAPPORT_GENERE" for x in j.get("content",[])),[x.get("action") for x in j.get("content",[])][:8])
# --- fiches de visite de contrôle (sprint G10)
import datetime as _dt
hier=(_dt.date.today()-_dt.timedelta(days=1)).isoformat()
c,v=req("POST","/api/visites",ctl,{"equipeId":e1,"preZdCode":codes[0],"dateVisite":hier,"ilotsVerifies":nums[:2],"structuresVerifiees":15,"conforme":True,"constats":"Limites respectées, cartes à jour","recommandations":"Poursuivre"}); check("le contrôleur consigne une visite de l'équipe EQ-D01",c in(200,201) and v.get("equipeCode")=="EQ-D01" and v.get("ilotsVerifies")==nums[:2] and v.get("controleurLogin")=="controleur.demo",v)
c,j=req("POST","/api/visites",ctl,{"equipeId":e1,"preZdCode":codes[0],"dateVisite":"2030-01-01","constats":"x"}); check("visite dans le futur refusée",c==400,(c,j))
c,j=req("POST","/api/visites",ctl,{"equipeId":e1,"preZdCode":codes[0],"dateVisite":hier,"ilotsVerifies":["999"],"constats":"x"}); check("îlot inconnu refusé",c==400,(c,j))
c,j=req("POST","/api/visites",ch,{"equipeId":e1,"dateVisite":hier,"constats":"x"}); check("le chef ne consigne pas de visite",c==403,c)
c,j=req("GET",f"/api/visites?equipe={e1}",ch); check("le chef voit les visites de son équipe",c==200 and len(j)==1 and j[0]["id"]==v.get("id"),j)
c,j=req("GET",f"/api/visites?equipe={e2}",ch); check("le chef ne voit pas les visites d'une autre équipe",c==403,c)
c,j=req("PUT",f"/api/visites/{v.get('id')}",dep,{"equipeId":e1,"dateVisite":hier,"constats":"modifié par un autre"}); check("un autre superviseur ne modifie pas la fiche du contrôleur",c==403,(c,j))
c,j=req("PUT",f"/api/visites/{v.get('id')}",ctl,{"equipeId":e1,"preZdCode":codes[0],"dateVisite":hier,"ilotsVerifies":nums[:1],"conforme":False,"constats":"Un îlot mal délimité","recommandations":"Reprendre l'îlot "+nums[0]}); check("le contrôleur corrige sa fiche",c==200 and j.get("conforme") is False and j.get("modifieLe"),j)
c,j=req("GET","/api/visites",cen); check("liste nationale des visites",c==200 and any(x["id"]==v.get("id") for x in j),j)
# --- suivi du matériel (sprint G2)
c,j=req("GET","/api/materiel",cen); check("registre du matériel vide au départ",c==200 and j.get("total")==0,j)
c,eqp=req("POST","/api/materiel",cen,{"type":"TABLETTE","numeroSerie":"SN-TEST-001","modele":"Tab A9","identifiantAppareil":"deviceabc123"}); check("ajout d'une tablette au registre",c in(200,201) and eqp.get("etat")=="EN_STOCK" and eqp.get("numeroSerie")=="SN-TEST-001",eqp)
c,j=req("POST","/api/materiel",cen,{"type":"GPS","numeroSerie":"sn-test-001"}); check("numéro de série en double refusé (sans tenir compte de la casse)",c==409,(c,j))
c,j=req("POST","/api/materiel",ch,{"type":"GPS","numeroSerie":"X"}); check("le chef n'accède pas au registre",c==403,c)
marie=vid.get(("RABE","Marie"))
c,j=req("POST",f"/api/materiel/{eqp['id']}/mouvements",cen,{"type":"REMISE","agentTerrainId":marie,"commentaire":"remise avant terrain"}); check("remise de la tablette à un agent : état REMIS, équipe déduite",c==200 and j.get("etat")=="REMIS" and j.get("detenteurLogin")=="100301" and j.get("equipeCode")=="003" and j.get("districtCode")=="9901",j)
c,j=req("POST",f"/api/materiel/{eqp['id']}/mouvements",cen,{"type":"REMISE","agentTerrainId":marie}); check("seconde remise refusée",c==409,(c,j))
c,j=req("GET","/api/materiel?appareil=DEVICEABC123",dep); check("le départemental retrouve la tablette depuis l'identifiant d'appareil",c==200 and j.get("total")==1 and j["lignes"][0]["numeroSerie"]=="SN-TEST-001",j)
c,j=req("POST",f"/api/materiel/{eqp['id']}/mouvements",dep,{"type":"PANNE","commentaire":"écran cassé"}); check("le départemental déclare la panne (son district)",c==200 and j.get("etat")=="EN_PANNE" and j.get("detenteurLogin")=="100301",j)
c,j=req("POST",f"/api/materiel/{eqp['id']}/mouvements",cen,{"type":"RETOUR"}); check("retour en stock",c==200 and j.get("etat")=="EN_STOCK" and not j.get("detenteur"),j)
c,j=req("GET",f"/api/materiel/{eqp['id']}/mouvements",cen); check("historique : entrée, remise, panne, retour",c==200 and [m["type"] for m in j]==["RETOUR","PANNE","REMISE","ENTREE"],[m.get("type") for m in j] if isinstance(j,list) else j)
csvm=("type;numero_serie;modele;identifiant_appareil;zone\nPOWER_BANK;PB-TEST-001;Anker;;9901\nTABLETTE;SN-TEST-001;Tab A9 (maj);deviceabc123;\nVELO;V-1;;;\n").encode("utf-8")
body,ct=multipart("materiel.csv",csvm); c,j=req("POST","/api/materiel/import",cen,raw=body,ct=ct); check("import CSV du matériel : 1 créé, 1 existant, 1 erreur",c==200 and j.get("crees")==1 and j.get("existants")==1 and j.get("erreurs")==1,j)
c,j=req("GET","/api/materiel",cen); check("synthèse du matériel : 2 équipements, par type",c==200 and j.get("total")==2 and j.get("parType",{}).get("POWER_BANK")==1 and j.get("parType",{}).get("TABLETTE")==1,j)
c,m=req("GET","/api/referentiel/modeles/materiel",cen); check("modèle CSV du matériel",c==200 and "type;numero_serie;modele;identifiant_appareil;zone" in str(m),(c,str(m)[:100]))
# --- clôture de la phase de formation (sprint G4)
c,j=req("GET","/api/phases/formation",cen); check("aperçu de la phase 0 réservé à l'admin",c==403,c)
c,ap=req("GET","/api/phases/formation",adm); check("aperçu de la phase 0 : 1 équipe de formation (001) et son compte",c==200 and ap.get("equipes")==1 and ap.get("codesEquipes")==["001"] and ap.get("comptes")>=1,ap)
c,b=req("POST","/api/phases/formation/clore",adm); check("clôture de la phase 0 : bilan et archive",c==200 and b.get("touche",{}).get("equipes")==1 and str(b.get("archive","")).startswith("archives/phase0_") and b.get("closPar")=="admin",b)
c,j=req("GET","/api/equipes",cen); check("plus aucune équipe de formation après clôture",c==200 and not any(e.get("phase")==0 for e in j),[(e["code"],e.get("phase")) for e in j])
c,j=req("GET","/api/utilisateurs",adm); check("compte 000100 supprimé",c==200 and not any(u["login"]=="000100" for u in j),[u["login"] for u in j if u["login"].startswith("0")])
c,j=req("GET","/api/agents-terrain",cen); check("la personne de l'équipe 001 est rendue au vivier (disponible)",c==200 and any(x.get("nom")=="RASOA" and x.get("disponible") for x in j),[(x.get("nom"),x.get("disponible")) for x in j][:6] if isinstance(j,list) else j)
c,j=req("POST","/api/phases/formation/clore",adm); check("seconde clôture refusée : rien à clore",c==409,(c,j))
c,j=req("GET","/api/journal?taille=100",adm); check("journal : PHASE_FORMATION_CLOSE",c==200 and any(x.get("action")=="PHASE_FORMATION_CLOSE" for x in j.get("content",[])),[x.get("action") for x in j.get("content",[])][:10])
# --- Dossier SIG d'une commune (shapefiles réels de Masindray, 11614) ---
S=DONNEES
zipc=open(S+"/SHP_COM_MASINDRAY.zip","rb").read()
body,ct=multipart("SHP_COM_MASINDRAY.zip",zipc); c,r=req("POST","/api/referentiel/import/sig-commune",dep,raw=body,ct=ct)
check("départemental n'importe pas de dossier SIG", c==403, c)
c,r=req("POST","/api/referentiel/import/sig-commune",adm,raw=body,ct=ct)
check("import dossier SIG Masindray : 11 fokontany, 15 pré-ZD, 414 îlots, 9957 bâtis, 429 limites publiées",
      c==200 and r.get("commune")=="11614" and r.get("fokontany")==11 and r.get("preZd")==15 and r.get("ilots")==414 and r.get("batiments")==9957 and r.get("limitesPubliees")==429, r)
c,r2=req("POST","/api/referentiel/import/sig-commune",adm,raw=body,ct=ct)
check("import SIG rejoué : mêmes effectifs, pas de doublon", c==200 and r2.get("preZd")==15 and r2.get("ilots")==414 and r2.get("batiments")==9957, r2)
c,regs=req("GET","/api/referentiel/regions",cen); check("région 11 Analamanga créée", any(x["code"]=="11" and x["nom"]=="Analamanga" for x in regs), regs)
c,dis=req("GET","/api/referentiel/districts?region=11",cen); check("district 116 Antananarivo Avaradrano", [ (d["code"],d["nom"]) for d in dis]==[("116","Antananarivo Avaradrano")], dis)
c,coms=req("GET","/api/referentiel/communes?district=116",cen); check("commune 11614 Masindray, rurale, 15 pré-ZD", len(coms)==1 and coms[0]["nom"]=="Masindray" and coms[0]["milieu"]=="RURAL" and coms[0]["nbPreZd"]==15, coms)
c,pz=req("GET","/api/pre-zd?commune=11614",cen); pzm={p["code"]:p for p in pz}
check("pré-ZD 11614_002 : population 1044, ménages 699, îlots avec limite en base (plus de fichier lim/ publié)", pzm.get("11614_002",{}).get("populationEstimee")==1044 and pzm["11614_002"]["menagesEstimes"]==699 and pzm["11614_002"]["limite"] is None and pzm["11614_002"]["avecLimite"] and (pzm["11614_002"].get("suiviLimites") or {}).get("limiteMajLe") and (pzm["11614_002"].get("suiviLimites") or {}).get("ilotsCas")==0 and pzm["11614_002"]["nbIlotsAvecGeojson"]==pzm["11614_002"]["nbIlots"]>0, pzm.get("11614_002"))
c,j=req("GET","/api/carte/regions",cen); check("carte régions : Analamanga avec contour (union des communes)", c==200 and any(u["code"]=="11" and u["avecGeometrie"] for u in j["unites"]), [ (u["code"],u["avecGeometrie"]) for u in j["unites"]])
c,j=req("GET","/api/carte/pre-zd?commune=11614",cen); check("carte pré-ZD Masindray : 15 unités, 11 fokontany en surimpression", c==200 and len(j["unites"])==15 and j.get("fokontanyGeojson") and len(json.loads(j["fokontanyGeojson"])["features"])==11, (len(j["unites"]), bool(j.get("fokontanyGeojson"))) if c==200 else j)
# bâtis SIG comme concessions (pré-ZD non affectée : la source SIG s'applique quand même)
c,t=req("GET","/api/carte/pre-zd/11614_004",cen); nb4=t.get("concessions") if c==200 else None
check("tableau pré-ZD 11614_004 : source SIG, bâtis = concessions, ménages/personnes estimés", c==200 and t["source"]=="SIG" and nb4 and nb4>100 and t["batiments"]==nb4 and t["menages"]>0 and t["personnes"]>0 and len(t["parIlot"])>5, {k:t.get(k) for k in ("source","concessions","batiments","menages","personnes")} if c==200 else t)
c,g=req("GET","/api/carte/pre-zd/11614_004/concessions",cen); feats=(json.loads(g) if isinstance(g,str) else g)["features"] if c==200 else []
check("concessions GeoJSON 11614_004 = bâtis", c==200 and len(feats)==nb4 and all(abs(f["geometry"]["coordinates"][0]-47.62)<0.1 for f in feats[:50]), (c,len(feats)))
cle=feats[0]["properties"]["cle"] if feats else "x"
c,f=req("GET",f"/api/carte/pre-zd/11614_004/concessions/{cle}",cen); check("fiche bâti SIG : clé CODEBATI 16 chiffres, type bâtiment, îlot", c==200 and len(f["cle"])==16 and f["type"]==1 and f["ilotNumero"] and f["latitude"]<0, f if c!=200 else (f["cle"],f["ilotNumero"]))
# dépôt d'un vrai MBTiles du labo (jpg, zoom 1-19) : fichier hors dépôt (485 Mo), chemin dans E2E_MBTILES ; sauté s'il est absent (CI)
MBTILES=os.environ.get("E2E_MBTILES","/mnt/user-data/uploads/mbtiles/map_11614004.mbtiles")
if os.path.isfile(MBTILES):
    mbt=open(MBTILES,"rb").read()
    body,ct=multiparts([("map_11614004.mbtiles",mbt)],{"zoneTamponM":"150"}); c,dep4=req("POST","/api/paquets/pre-zd/11614_004",adm,raw=body,ct=ct)
    check("dépôt MBTiles réel map_11614004 → map/map_11614004.mbtiles", c==200 and dep4[0]["cheminCsweb"]=="map/map_11614004.mbtiles", dep4)
    c,f=req("GET","/api/carte/pre-zd/11614_004/fond",cen); check("fond réel : jpg, zoom max 19, emprise Masindray", c==200 and f["format"]=="jpg" and f["zoomMax"]==19 and 47.5<f["emprise"][0]<47.7, f)
    import math
    def xyz(lon,lat,z):
        n=2**z; x=int((lon+180)/360*n); y=int((1-math.log(math.tan(math.radians(lat))+1/math.cos(math.radians(lat)))/math.pi)/2*n); return x,y
    tx,ty=xyz((f["emprise"][0]+f["emprise"][2])/2,(f["emprise"][1]+f["emprise"][3])/2,16)
    try:
        with op.open(urllib.request.Request(B+f"/api/carte/pre-zd/11614_004/tuiles/16/{tx}/{ty}",headers={"Authorization":"Bearer "+cen})) as x: c5=x.status; ct5=x.headers.get("Content-Type"); n5=len(x.read())
    except urllib.error.HTTPError as e: c5=e.code; ct5=None; n5=0
    check("tuile 16 réelle lue (image/jpeg)", c5==200 and ct5=="image/jpeg" and n5>500, (c5,ct5,n5))
else: print("  (MBTiles réel absent : contrôles du fond réel sautés)")
c,m=req("GET","/api/referentiel/modeles/sig-commune",cen); check("modèle du dossier SIG téléchargeable", c==200 and "Dossier SIG" in str(m), (c,m))
# --- Liste nationale des communes (xlsx du labo converti en CSV : 1727 communes, points, nb fokontany, nb ZD) ---
csvc=open(S+"/communes_madagascar.csv","rb").read()
body,ct=multipart("communes_madagascar.csv",csvc); c,r=req("POST","/api/referentiel/import/communes",adm,raw=body,ct=ct)
check("import liste des communes : 22 régions, 114 districts, 1726 communes créées (Analamanga/116/Masindray existaient), 1727 points",
      c==200 and r.get("regions")==22 and r.get("districts")==114 and r.get("communes")==1726 and r.get("points")==1727, r)
c,m=req("GET","/api/referentiel/modeles/communes",cen); check("modèle communes avec colonnes longitude;latitude;nb_fokontany;nb_zd;population_projetee", c==200 and "longitude;latitude;nb_fokontany;nb_zd;population_projetee" in str(m), (c,str(m)[:120]))
# population projetée (demande d'Oumar du 06/12) : colonne facultative de l'import, affichée sur le web pour le contrôle
csvp="region_code;region_nom;district_code;district_nom;commune_code;commune_nom;milieu;longitude;latitude;nb_fokontany;nb_zd;population_projetee\n11;Analamanga;111;Antananarivo Renivohitra;11105;5e Arrondissement;URBAIN;47.539501;-18.880245;27;224;98500\n"
body,ct=multipart("communes_pop.csv",csvp.encode()); c,r=req("POST","/api/referentiel/import/communes",adm,raw=body,ct=ct)
c,coms=req("GET","/api/referentiel/communes?district=111",cen); c5=next((x for x in coms if x["code"]=="11105"),{})
check("population projetée de la commune 11105 importée et exposée (98 500)", c5.get("populationProjetee")==98500, c5.get("populationProjetee"))
c,dc=req("GET","/api/communes/11105/detail",cen); check("détail de commune : population projetée", c==200 and dc.get("populationProjetee")==98500, (c,dc.get("populationProjetee")))
c,j=req("GET","/api/carte/regions",cen); fts=json.loads(j["geojson"])["features"] if c==200 else []
types={f["properties"]["code"]:f["geometry"]["type"] for f in fts}
check("carte régions : 24 unités (23 + région test), toutes positionnées, Analamanga en contour, les autres en point",
      c==200 and len(j["unites"])==24 and len(fts)==24 and types.get("11") in ("Polygon","MultiPolygon") and types.get("41")=="Point", (len(j["unites"]) if c==200 else j, len(fts), types.get("11"), types.get("41")))
u41=next((u for u in j["unites"] if u["code"]=="41"),{}); check("région 41 sans découpage : SANS_DECOUPAGE, ZD prévues > 0", u41.get("situation")=="SANS_DECOUPAGE" and u41.get("zdPrevues",0)>0 and u41.get("nbPreZd")==0, u41)
c,j=req("GET","/api/carte/communes?district=111",cen); check("carte communes district 111 : 6 arrondissements en point avant le dossier SIG", c==200 and len(j["unites"])==6 and all(f["geometry"]["type"]=="Point" for f in json.loads(j["geojson"])["features"]) and len(json.loads(j["geojson"])["features"])==6, j if c!=200 else [(u["code"],u["zdPrevues"]) for u in j["unites"]])
c,j=req("GET","/api/carte/communes?district=116",dep); check("départemental (district 9901) ne voit pas le district 116", c==200 and len(j["unites"])==0, j if c!=200 else len(j["unites"]))
c,j=req("GET","/api/carte/regions",dep); check("départemental : une seule région listée", c==200 and [u["code"] for u in j["unites"]]==["99"], j if c!=200 else [u["code"] for u in j["unites"]])
# --- Dossier SIG du 5e arrondissement (11105) : préfixe lim_zdp_ pour les pré-ZD ---
zip5=open(S+"/SHP_5E_ARRONDISSEMENT.zip","rb").read()
body,ct=multipart("SHP_5E_ARRONDISSEMENT.zip",zip5); c,r=req("POST","/api/referentiel/import/sig-commune",adm,raw=body,ct=ct)
check("import dossier SIG 5e arrondissement (lim_zdp) : 1 fokontany, 15 pré-ZD, 423 îlots, 5149 bâtis", c==200 and r.get("commune")=="11105" and r.get("fokontany")==1 and r.get("preZd")==15 and r.get("ilots")==423 and r.get("batiments")==5149 and r.get("limitesPubliees")>=430, r)
c,coms=req("GET","/api/referentiel/communes?district=111",cen); c5=next((x for x in coms if x["code"]=="11105"),{})
check("commune 11105 5e Arrondissement, urbaine, 15 pré-ZD", c5.get("milieu")=="URBAIN" and c5.get("nbPreZd")==15, c5)
c,j=req("GET","/api/carte/communes?district=111",cen); f5=next((f for f in json.loads(j["geojson"])["features"] if f["properties"]["code"]=="11105"),None); u5=next((u for u in j["unites"] if u["code"]=="11105"),{})
check("carte : 11105 passe en contour, 15 pré-ZD, 224 ZD prévues, NON_AFFECTEE", f5 and f5["geometry"]["type"] in ("Polygon","MultiPolygon") and u5.get("nbPreZd")==15 and u5.get("zdPrevues")==224 and u5.get("situation")=="NON_AFFECTEE", (f5 and f5["geometry"]["type"], u5))
c,t=req("GET","/api/carte/pre-zd/11105_004",cen); check("tableau pré-ZD 11105_004 : source SIG, bâtis 446 ≈ NBATI_AV", c==200 and t["source"]=="SIG" and t["concessions"]>400, {k:t.get(k) for k in ("source","concessions","menages")} if c==200 else t)
c,j=req("GET","/api/systeme/etat",ch); check("état système lisible par tout profil : CSWeb branché (mock), pas de breakout, aucun dépôt en attente ni en échec", c==200 and j["cswebActif"] is True and j["sourceBreakout"] is False and j["depotsEnAttente"]==0 and j["depotsEnEchec"]==0, j)
c,j=req("GET","/api/systeme/etat"); check("état système refusé sans jeton", c==401, c)
c,j=req("POST","/api/systeme/csweb/dictionnaires",adm); check("dictionnaires CSPro (re)déclarés dans CSWeb par l'administrateur : 11 OK (5 de la plateforme + CAHIER_FOKONTANY, ILOT, UD, LOC, MEN, CAHIER_DISTRICT du mobile)", c==200 and len(j)==11 and all(d["ok"] for d in j) and {"COM_DICT","CAHIER_FOKONTANY_DICT","ILOT_DICT","UD_DICT","LOC_DICT","MEN_DICT"} <= {d["dictionnaire"] for d in j}, j)
c,j=req("POST","/api/systeme/csweb/dictionnaires",cen); check("déclaration des dictionnaires refusée au superviseur national", c==403, c)
c,j=req("GET","/api/systeme/sonde"); check("sonde publique sans jeton : OK ou DEGRADE avec codes seulement",c in (200,503) and j.get("etat") in ("OK","DEGRADE") and isinstance(j.get("problemes"),list) and all(isinstance(x,str) for x in j["problemes"]),(c,j))
c,j=req("GET","/api/systeme/etat",ch); check("état système : problèmes de surveillance et sauvegarde exposés", "problemes" in j and isinstance(j["problemes"],list) and "sauvegarde" in j,{k:j.get(k) for k in ("problemes","sauvegarde")})
check("état système : réplication lue sur la base (principale, sans secondaire)", j.get("replication") is not None and j["replication"].get("primaire") is True and j["replication"].get("secondaires")==[] and not any(p.get("code","").startswith("REPLICATION") for p in j["problemes"]), j.get("replication"))
# --- 14/12 : les coordonnateurs créent les équipes de leur territoire (saisie ou import equipe;fonction) et font les affectations ---
csv=("nom;prenom;telephone;email;zone;equipe;fonction\n"
     "RAVELO;Chef;;;9901;R1;CHEF\nRAVELO;Agent1;;;9901;R1;AGENT\nRAVELO;Agent2;;;9901;R1;\n"
     "RAVELO;SansChef;;;9901;R2;AGENT\nRAVELO;Libre;;;9901;;\n").encode("utf-8")
body,ct=multipart("equipes.csv",csv); c,imp=req("POST","/api/agents-terrain/import",sup,raw=body,ct=ct)
eqi={x["repere"]:x for x in (imp.get("equipes") or [])} if c==200 else {}
check("import du régional : 5 agents, équipe R1 créée (chef + 2 agents), R2 refusée sans chef", c==200 and imp["crees"]==5 and eqi.get("R1",{}).get("statut")=="CREEE" and len(eqi["R1"]["composee"]["comptes"])==3 and eqi.get("R2",{}).get("statut")=="ERREUR", imp if c!=200 else eqi)
body,ct=multipart("equipes.csv",csv); c,imp2=req("POST","/api/agents-terrain/import",sup,raw=body,ct=ct)
check("import rejoué : équipe R1 déjà créée, pas de doublon", c==200 and {x["repere"]:x["statut"] for x in imp2.get("equipes",[])}.get("R1")=="EXISTANTE", imp2 if c!=200 else imp2.get("equipes"))
eR1=eqi.get("R1",{}).get("composee",{}).get("equipe",{}).get("id")
if eR1:
    c,j=req("POST","/api/affectations/communes",sup,{"communeCode":"9901","equipeId":eR1}); check("le régional affecte une commune de sa région à son équipe",c in(200,201,204),(c,j))
    c,j=req("POST","/api/affectations/communes",sup,{"communeCode":"11105","equipeId":eR1}); check("commune hors de sa région refusée au régional",c==403,(c,j))
c,viv=req("GET","/api/agents-terrain?disponibles=true",dep); lib=[x for x in viv if x["nom"]=="RAVELO"] if c==200 else []
if len(lib)>=2:
    c,j=req("POST","/api/equipes",dep,{"chefId":lib[0]["id"],"agentIds":[lib[1]["id"]]}); check("le départemental crée une équipe de son district depuis le vivier", c in(200,201) and j["equipe"]["districtCode"]=="9901" and len(j["comptes"])==2, (c,j))
# --- 16/12 : matricule au vivier (import avec son modèle) et notes de l'évaluation QCM relues dans CSWeb ---
csv=("nom;prenom;telephone;email;zone;equipe;fonction;matricule\n"
     "RAKOTOBE;Mat1;;;9901;;;e2e-01\nRAKOTOBE;Mat2;;;9901;;;E2E01\n").encode("utf-8")
body,ct=multipart("matricules.csv",csv); c,imp=req("POST","/api/agents-terrain/import",sup,raw=body,ct=ct)
check("import avec matricule normalisé (E2E01) : même matricule = même personne, pas de doublon", c==200 and imp["crees"]==1 and imp["existants"]==1 and imp["erreurs"]==0, imp)
c,viv=req("GET","/api/agents-terrain",sup); check("matricule visible au vivier", c==200 and any(x.get("matricule")=="E2E01" for x in viv), c)
check("note QCM exposée au vivier (sans épreuve : vide)", c==200 and all("pourcentageQcm" in x for x in viv) and next(x for x in viv if x.get("matricule")=="E2E01")["pourcentageQcm"] is None, c)
c,j=req("GET","/api/referentiel/modeles/agents",sup); check("modèle d'import des agents avec la colonne matricule", c==200, c)
c,j=req("POST","/api/evaluations/lire",sup); check("relecture des épreuves QCM dans CSWeb à la demande", c==200 and "casLus" in j, (c,j))
c,j=req("GET","/api/evaluations",sup); check("notes QCM lisibles par le régional (seuil 50 %)", c==200 and j["seuilReussite"]==50 and isinstance(j["notes"],list), (c,j))
c,j=req("PUT","/api/evaluations/999999/agent",sup,{"agentId":1,"reporterMatricule":False}); check("rattacher une note inconnue : 404", c==404, c)
c,j=req("GET","/api/evaluations",ch); check("notes QCM refusées au chef d'équipe (permission evaluations.lire)", c==403, c)
# --- 17/12 : banque de questions (modèle CSV) et détail par question ---
c,mod=req("GET","/api/referentiel/modeles/qcm",adm); check("modèle de la banque QCM téléchargeable", c==200, c)
csv=("numero;theme;question;reponse_a;reponse_b;reponse_c;reponse_d;bonne;active\n1;Identifiants;\"Que veut dire Z ; dans ZXXXYY ?\";Agent;District;Région;Phase;D;1\n").encode("utf-8")
body,ct=multipart("banque.csv",csv); c,j=req("POST","/api/evaluations/banque",adm,raw=body,ct=ct); check("banque QCM importée par l'administrateur (texte avec ; entre guillemets)", c==200 and j["questions"]==1, (c,j))
body,ct=multipart("banque.csv",csv); c,j=req("POST","/api/evaluations/banque",sup,raw=body,ct=ct); check("import de la banque refusé au régional", c==403, c)
c,j=req("GET","/api/evaluations/banque",sup); check("banque lisible par le régional", c==200 and j and j[0]["libelle"].startswith("Que veut dire Z ;"), (c,j))
c,j=req("GET","/api/evaluations/questions",sup); check("bilan par question lisible", c==200 and isinstance(j,list), (c,j))
for pth in ["/","/login","/tableau-de-bord","/carte"]:
    r=urllib.request.Request(B+pth)
    try:
        with op.open(r) as x: c=x.status; hdr=x.headers
    except urllib.error.HTTPError as e: c=e.code; hdr=e.headers
    check("UI "+pth,c in(200,307,308),c)
print("HSTS:",hdr.get("Strict-Transport-Security"))
print(f"\n{ok} OK, {ko} FAIL")
sys.exit(1 if ko else 0)
