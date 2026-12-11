import csv, unicodedata, re, json, sys, collections, difflib
def norm(s):
    s=unicodedata.normalize('NFKD', s or '').encode('ascii','ignore').decode().lower()
    s=re.sub(r"\b(i|ii|iii|iv|v|vi)\b", lambda m:{'i':'1','ii':'2','iii':'3','iv':'4','v':'5','vi':'6'}[m.group(1)], s)
    s=re.sub(r'[^a-z0-9]+',' ',s).strip()
    s=re.sub(r'\b(er|e|eme|ere)\b','',s)   # 1er/2e arrondissement
    return re.sub(r'\s+',' ',s).strip()
instat=list(csv.DictReader(open('communes_madagascar.csv',encoding='utf-8-sig'),delimiter=';'))
cod=list(csv.DictReader(open('admin3_attributs.csv',encoding='utf-8'),delimiter=';'))
print(len(instat),'communes INSTAT ;',len(cod),'communes COD-AB')
# régions
ri={r['region_code']:r['region_nom'] for r in instat}; rc={r['adm1_pcode']:r['adm1_name'] for r in cod}
print('régions INSTAT',len(ri),'; COD',len(rc))
print('pcodes régions non INSTAT:', [ (p,n) for p,n in rc.items() if p[2:] not in ri])
print('régions INSTAT sans pcode:', [(c,n) for c,n in ri.items() if 'MG'+c not in rc])
# districts : par nom dans la région
di=collections.defaultdict(dict)
for r in instat: di[r['region_code']][r['district_code']]=r['district_nom']
dc=collections.defaultdict(dict)
for r in cod: dc[r['adm1_pcode'][2:]][r['adm2_pcode']]=r['adm2_name']
rmap={}  # région INSTAT -> pcode (par nom)
for c,n in ri.items():
    hit=[p for p,x in rc.items() if norm(x)==norm(n)]
    rmap[c]=hit[0] if hit else None
print('régions appariées', {c:rmap[c] for c in rmap})
tous={p:norm(n) for reg in dc for p,n in dc[reg].items()}
dmap={}  # district INSTAT -> pcode
for reg,ds in di.items():
    cands={p:norm(n) for p,n in dc.get((rmap.get(reg) or 'xx')[2:],{}).items()}
    for code,nom in ds.items():
        n=norm(nom); hit=[p for p,x in cands.items() if x==n] or [p for p,x in cands.items() if x.startswith(n+' ') or n.startswith(x+' ')]
        if not hit:
            m=difflib.get_close_matches(n,list(cands.values()),n=1,cutoff=0.8)
            hit=[p for p,x in cands.items() if m and x==m[0]]
        if not hit: hit=[p for p,x in tous.items() if x==n]
        if not hit:
            m=difflib.get_close_matches(n,list(tous.values()),n=1,cutoff=0.85)
            hit=[p for p,x in tous.items() if m and x==m[0]]
        if hit: dmap[code]=hit[0]
        else: print('district sans correspondance', reg, code, nom)
print('districts appariés', len(dmap), '/', sum(len(d) for d in di.values()))
# communes : par nom dans le district apparié, sinon dans la région
codbyd=collections.defaultdict(list)
for r in cod: codbyd[r['adm2_pcode']].append(r)
codbyr=collections.defaultdict(list)
for r in cod: codbyr[r['adm1_pcode']].append(r)
cmap={}; used=set(); nonapp=[]
def choisir(cands,n,cut):
    ex=[r for r in cands if norm(r['adm3_name'])==n and r['adm3_pcode'] not in used]
    if ex: return ex[0],'exact'
    noms={norm(r['adm3_name']):r for r in cands if r['adm3_pcode'] not in used}
    m=difflib.get_close_matches(n,list(noms),n=1,cutoff=cut)
    return (noms[m[0]],'proche') if m else (None,None)
arr=[r for r in cod if 'arrondissement' in norm(r['adm3_name'])]
for r in instat:
    if r['district_code']=='111':
        h=[x for x in arr if norm(x['adm3_name'])==norm(r['commune_nom'])]
        if h: cmap[r['commune_code']]=(h[0]['adm3_pcode'],'exact',h[0]['adm3_name']); used.add(h[0]['adm3_pcode'])
for passe,(cut) in enumerate([0.9,0.8]):
    for r in instat:
        if r['commune_code'] in cmap: continue
        n=norm(r['commune_nom']); d=dmap.get(r['district_code'])
        hit,how=choisir(codbyd.get(d,[]),n,cut) if d else (None,None)
        if not hit: hit,how=choisir(codbyr.get(rmap.get(r['region_code']),[]),n,cut+0.05)
        if hit: cmap[r['commune_code']]=(hit['adm3_pcode'],how,hit['adm3_name']); used.add(hit['adm3_pcode'])
for r in instat:
    if r['commune_code'] not in cmap: nonapp.append(r)
print('communes appariées',len(cmap),'dont proches',sum(1 for v in cmap.values() if v[1]=='proche'),'; non appariées',len(nonapp))
print('COD-AB non utilisées', len(cod)-len(used))
json.dump({'districts':dmap,'communes':{k:v[0] for k,v in cmap.items()}},open('rapprochement.json','w'))
with open('rapprochement.csv','w',encoding='utf-8',newline='') as f:
    w=csv.writer(f,delimiter=';'); w.writerow(['commune_code','commune_nom','district_nom','region_nom','adm3_pcode','adm3_name','mode'])
    for r in instat:
        v=cmap.get(r['commune_code']); w.writerow([r['commune_code'],r['commune_nom'],r['district_nom'],r['region_nom']]+([v[0],v[2],v[1]] if v else ['','','NON APPARIEE']))
with open('non_appariees.csv','w',encoding='utf-8',newline='') as f:
    w=csv.writer(f,delimiter=';'); w.writerow(['commune_code','commune_nom','district','region'])
    for r in nonapp: w.writerow([r['commune_code'],r['commune_nom'],r['district_nom'],r['region_nom']])
for v in list(cmap.items())[:0]: pass
print('exemples proches:', [(k,v) for k,v in cmap.items() if v[1]=='proche'][:15])

# dernière passe : dans un district, les COD-AB restantes face aux INSTAT restantes (seuil bas, mais même district)
restes=collections.defaultdict(list)
for r in cod:
    if r['adm3_pcode'] not in used: restes[r['adm2_pcode']].append(r)
for r in list(nonapp):
    d=dmap.get(r['district_code']); c=restes.get(d,[])
    noms={norm(x['adm3_name']):x for x in c if x['adm3_pcode'] not in used}
    m=difflib.get_close_matches(norm(r['commune_nom']),list(noms),n=1,cutoff=0.68)
    if m:
        x=noms[m[0]]; cmap[r['commune_code']]=(x['adm3_pcode'],'proche',x['adm3_name']); used.add(x['adm3_pcode']); nonapp.remove(r)
        print('  passe finale :',r['commune_code'],r['commune_nom'],'→',x['adm3_name'])
print('après passe finale : appariées',len(cmap),'; non appariées',len(nonapp),'; COD-AB non utilisées',[(r['adm3_name'],r['adm2_name']) for r in cod if r['adm3_pcode'] not in used])
json.dump({'districts':dmap,'communes':{k:v[0] for k,v in cmap.items()}},open('rapprochement.json','w'))
with open('rapprochement.csv','w',encoding='utf-8',newline='') as f:
    w=csv.writer(f,delimiter=';'); w.writerow(['commune_code','commune_nom','district_nom','region_nom','adm3_pcode','adm3_name','mode'])
    for r in instat:
        v=cmap.get(r['commune_code']); w.writerow([r['commune_code'],r['commune_nom'],r['district_nom'],r['region_nom']]+([v[0],v[2],v[1]] if v else ['','','NON APPARIEE']))
with open('non_appariees.csv','w',encoding='utf-8',newline='') as f:
    w=csv.writer(f,delimiter=';'); w.writerow(['commune_code','commune_nom','district','region'])
    for r in nonapp: w.writerow([r['commune_code'],r['commune_nom'],r['district_nom'],r['region_nom']])
# GeoJSON pour la plateforme : propriété code = code INSTAT
gj=json.load(open('admin3_simplifie.geojson',encoding='utf-8'))
inv={v[0]:k for k,v in cmap.items()}
nomi={r['commune_code']:r['commune_nom'] for r in instat}
feats=[]
for f in gj['features']:
    p=f['properties']; code=inv.get(p['adm3_pcode'])
    if not code: continue
    feats.append({'type':'Feature','properties':{'code':code,'nom':nomi[code],'pcode':p['adm3_pcode'],'nom_cod_ab':p['adm3_name'],'source':'COD-AB HDX v01 (BNGRC/OCHA, CC BY-IGO)'},'geometry':f['geometry']})
json.dump({'type':'FeatureCollection','features':feats},open('communes_cod_ab.geojson','w',encoding='utf-8'),ensure_ascii=False,separators=(',',':'))
print('GeoJSON :',len(feats),'communes')
