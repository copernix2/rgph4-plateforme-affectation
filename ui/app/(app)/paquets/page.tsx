"use client";

import { useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { BookOpen, RefreshCw, Upload } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { BoutonExport, BoutonModele, Chargement, Choix, EnTete, Erreur, Statut, Tuile, TONS, Vide, dateHeure, taille, Pagination, usePagination } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import { BreakoutCsweb } from "@/components/commun/breakout-csweb";
import type { Commune, EtatDepot, PreZd, TypePaquet } from "@/lib/types";

const LIBELLE_TYPE: Record<TypePaquet, string> = { RASTER_PREZD: "Carte (map)", VECTEUR_COMMUNE: "Mosaïque de commune", LIMITE_PREZD: "Limite (lim)", LIMITE_ILOT: "Îlot (ilot)", LIMITE_ILOTS_PREZD: "Îlots réunis (ilots)", CARTE_COMMUNE: "Carte de commune (map)", LIMITE_ZD: "ZD validée (zd)" };

/** État des fichiers d'une pré-ZD pour la tablette : complet, incomplet, critique (affectée sans carte). */
function etat(p: PreZd): { code: "complet" | "incomplet" | "critique" | "vide"; ton: string; texte: string } {
  const ilotsOk = p.nbIlots > 0 && p.nbIlotsAvecGeojson >= p.nbIlots;
  if (p.carte && p.avecLimite && ilotsOk) return { code: "complet", ton: TONS.ok, texte: "complet" };
  if (!p.carte && p.equipeId) return { code: "critique", ton: TONS.critique, texte: "affectée sans carte" };
  if (!p.carte && !p.avecLimite && p.nbIlotsAvecGeojson === 0) return { code: "vide", ton: TONS.neutre, texte: "aucun fichier" };
  return { code: "incomplet", ton: TONS.alerte, texte: "incomplet" };
}

export default function PagePaquets() {
  const { peut } = useAuth();
  // dépôt des cartes : administrateur et géomaticien seulement
  const gerer = peut("cartes.deposer");
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["pre-zd", "toutes"], queryFn: () => api.preZd() });
  const [region, setRegion] = useState(""); const [district, setDistrict] = useState(""); const [commune, setCommune] = useState(""); const [fEtat, setFEtat] = useState(""); const [texte, setTexte] = useState("");
  const [cible, setCible] = useState<PreZd | null>(null);
  const [histo, setHisto] = useState<PreZd | null>(null);
  const toutes = useMemo(() => q.data ?? [], [q.data]);
  const regions = useMemo(() => [...new Map(toutes.filter((p) => p.regionCode).map((p) => [p.regionCode!, p.regionNom ?? p.regionCode!])).entries()].sort((x, y) => x[1].localeCompare(y[1])), [toutes]);
  const districts = useMemo(() => [...new Map(toutes.filter((p) => p.districtCode && (!region || p.regionCode === region)).map((p) => [p.districtCode!, p.districtNom ?? p.districtCode!])).entries()].sort((x, y) => x[1].localeCompare(y[1])), [toutes, region]);
  const communes = useMemo(() => [...new Map(toutes.filter((p) => (!region || p.regionCode === region) && (!district || p.districtCode === district)).map((p) => [p.communeCode, p.communeNom ?? p.communeCode])).entries()].sort((x, y) => x[1].localeCompare(y[1])), [toutes, region, district]);
  const liste = toutes.filter((p) => (!region || p.regionCode === region) && (!district || p.districtCode === district) && (!commune || p.communeCode === commune)
    && (!fEtat || etat(p).code === fEtat) && (!texte || `${p.code} ${p.codeCsweb} ${p.communeNom} ${p.equipeCode ?? ""}`.toLowerCase().includes(texte.toLowerCase())));
  const pag = usePagination(liste, 25, `${region}|${district}|${commune}|${fEtat}|${texte}`);
  const n = (c: string) => toutes.filter((p) => etat(p).code === c).length;
  const bascule = (c: string) => setFEtat(fEtat === c ? "" : c);

  return (
    <>
      <EnTete titre="Paquets de cartes" description="Toutes les pré-ZD : la carte files/map/map_xxxxxxx.mbtiles déposée dans CSWeb, et les limites de la pré-ZD et des îlots gardées dans la plateforme, qui les écrit dans les cas REF_PREZD et ILOT au moment de l'affectation (aucun fichier de limite dans CSWeb). La colonne Cas CSWeb suit ces cas : version voulue et version reçue par CSWeb, îlots repris par la tablette (validés ou redessinés, que la plateforme ne réécrit plus). Un GeoJSON déposé ici met seulement la limite à jour (nouvelle version du cas, renvoyée d'office). Les versions précédentes restent conservées."
        actions={<>{gerer && <BoutonRapprochement />}<BoutonModele type="limite-prezd" libelle="Modèle lim" /><BoutonModele type="limite-ilot" libelle="Modèle ilot" />
          <BoutonExport nomFichier="fichiers_pre_zd" disabled={!q.data} colonnes={["Pré-ZD", "Code CSWeb", "Région", "District", "Commune", "Équipe", "Carte", "Limite", "Limite mise à jour", "Îlots avec limite", "Îlots", "REF_PREZD version", "REF_PREZD envoyée", "Cas ILOT", "ILOT en attente", "ILOT en erreur", "ILOT repris par la tablette", "État"]}
            lignes={() => liste.map((p) => [p.code, p.codeCsweb, p.regionNom ?? p.regionCode, p.districtNom, p.communeNom, p.equipeCode, p.carte ? `map_${p.codeCsweb}.mbtiles v${p.carte.version}` : "", p.avecLimite ? "oui" : "", p.suiviLimites?.limiteMajLe ? dateHeure(p.suiviLimites.limiteMajLe) : "", p.nbIlotsAvecGeojson, p.nbIlots, p.suiviLimites?.refPrezdVersion ?? "", p.suiviLimites?.refPrezdEnvoyee ?? "", p.suiviLimites?.ilotsCas ?? 0, p.suiviLimites?.ilotsEnAttente ?? 0, p.suiviLimites?.ilotsEnErreur ?? 0, p.suiviLimites?.ilotsRepris ?? 0, etat(p).texte])} /></>} />
      {/* deux onglets : les cartes (pré-ZD et communes) et le breakout CSWeb (administrateur et national) */}
      <Tabs defaultValue="cartes">
        {peut("systeme.lire") && <TabsList><TabsTrigger value="cartes">Cartes{q.data ? ` (${toutes.length} pré-ZD)` : ""}</TabsTrigger>
          <TabsTrigger value="breakout" title="Copie des cas des tablettes dans la base lue par le reporting">Breakout CSWeb</TabsTrigger></TabsList>}
        <TabsContent value="cartes" className="space-y-6">
        {q.data && <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-5">
          <Tuile titre="Pré-ZD" valeur={toutes.length} onClick={() => setFEtat("")} actif={!fEtat} />
          <Tuile titre="Fichiers complets" valeur={n("complet")} ton={TONS.ok} detail="carte, limite et tous les îlots" onClick={() => bascule("complet")} actif={fEtat === "complet"} />
          <Tuile titre="Incomplets" valeur={n("incomplet")} ton={n("incomplet") ? TONS.alerte : undefined} onClick={() => bascule("incomplet")} actif={fEtat === "incomplet"} />
          <Tuile titre="Affectées sans carte" valeur={n("critique")} ton={n("critique") ? TONS.critique : undefined} detail="la tablette n'aura pas de fond de carte" onClick={() => bascule("critique")} actif={fEtat === "critique"} />
          <Tuile titre="Sans aucun fichier" valeur={n("vide")} onClick={() => bascule("vide")} actif={fEtat === "vide"} />
        </CardContent></Card>}
        <CartesCommunes gerer={gerer} region={region} district={district} commune={commune} />
        <Card><CardContent className="space-y-4">
          <div className="flex flex-wrap items-center gap-2">
            <Choix value={region} onChange={(v) => { setRegion(v); setDistrict(""); setCommune(""); }} aria-label="Région"><option value="">Toutes les régions</option>{regions.map(([c, nom]) => <option key={c} value={c}>{nom}</option>)}</Choix>
            <Choix value={district} onChange={(v) => { setDistrict(v); setCommune(""); }} aria-label="District"><option value="">Tous les districts</option>{districts.map(([c, nom]) => <option key={c} value={c}>{nom}</option>)}</Choix>
            <Choix value={commune} onChange={setCommune} aria-label="Commune"><option value="">Toutes les communes</option>{communes.map(([c, nom]) => <option key={c} value={c}>{c} · {nom}</option>)}</Choix>
            <Choix value={fEtat} onChange={setFEtat} aria-label="État des fichiers"><option value="">Tous les états</option><option value="critique">Affectées sans carte</option><option value="incomplet">Incomplets</option><option value="complet">Complets</option><option value="vide">Sans aucun fichier</option></Choix>
            <Input placeholder="Pré-ZD, code CSWeb, commune, équipe" value={texte} onChange={(e) => setTexte(e.target.value)} className="max-w-xs" aria-label="Filtrer" />
          </div>
          {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucune pré-ZD pour ces filtres.</Vide> : (
            <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Pré-ZD</TableHead><TableHead>Région / district</TableHead><TableHead>Commune</TableHead><TableHead>Équipe</TableHead>
                <TableHead>Carte (map)</TableHead><TableHead>Limite</TableHead><TableHead>Îlots</TableHead><TableHead>Cas CSWeb</TableHead><TableHead>État</TableHead><TableHead /></TableRow></TableHeader>
              <TableBody>{pag.lignes.map((p) => { const e = etat(p); return (
                <TableRow key={p.code} style={{ boxShadow: `inset 3px 0 0 ${e.ton}` }}>
                  <TableCell className="font-medium">{p.code}<div className="text-xs font-normal text-muted-foreground">{p.codeCsweb}</div></TableCell>
                  <TableCell><div>{p.regionNom ?? p.regionCode ?? "—"}</div><div className="text-xs text-muted-foreground">{p.districtNom ?? p.districtCode}</div></TableCell>
                  <TableCell><Link href={`/communes/${p.communeCode}`} className="underline-offset-4 hover:underline">{p.communeNom}</Link></TableCell>
                  <TableCell>{p.equipeCode ?? <span className="text-muted-foreground">non affectée</span>}</TableCell>
                  <TableCell>{p.carte ? <Cellule ok texte={`map_${p.codeCsweb}.mbtiles`} detail={`v${String(p.carte.version).padStart(2, "0")} · ${taille(p.carte.tailleOctets)}${p.carte.zoneTamponM ? ` · tampon ${p.carte.zoneTamponM} m` : ""}`} /> : <Cellule ok={false} texte="absente" ton={p.equipeId ? TONS.critique : TONS.alerte} />}</TableCell>
                  <TableCell>{p.avecLimite ? <Cellule ok texte="en base" detail={p.suiviLimites?.limiteMajLe ? `mise à jour ${dateHeure(p.suiviLimites.limiteMajLe)}` : "envoyée dans REF_PREZD à l'affectation"} /> : <Cellule ok={false} texte="absente" ton={TONS.alerte} />}</TableCell>
                  <TableCell>{p.nbIlots === 0 ? <Cellule ok={false} texte="aucun îlot" ton={TONS.alerte} /> : <Cellule ok={p.nbIlotsAvecGeojson >= p.nbIlots} texte={`${p.nbIlotsAvecGeojson} / ${p.nbIlots} avec limite`} detail={p.suiviLimites?.ilotsMajLe ? `mise à jour ${dateHeure(p.suiviLimites.ilotsMajLe)}` : "cas ILOT à l'affectation"} ton={p.nbIlotsAvecGeojson >= p.nbIlots ? undefined : TONS.alerte} />}</TableCell>
                  <TableCell><CellCas p={p} /></TableCell>
                  <TableCell><Badge variant={e.code === "complet" ? "default" : "outline"} style={e.code === "complet" ? { background: e.ton } : { color: e.ton, borderColor: e.ton }}>{e.texte}</Badge></TableCell>
                  <TableCell className="text-right whitespace-nowrap">
                    {gerer && <Button size="sm" variant={p.carte ? "outline" : "default"} onClick={() => setCible(p)}><Upload className="size-4" />{p.carte ? "Remplacer / ajouter" : "Déposer"}</Button>}
                    <Button size="sm" variant="ghost" onClick={() => setHisto(p)}>Historique</Button>
                  </TableCell>
                </TableRow>); })}
              </TableBody></Table><Pagination {...pag} nb={pag.lignes.length} unite="pré-ZD" /></div>
          )}
        </CardContent></Card>
        </TabsContent>
        {peut("systeme.lire") && <TabsContent value="breakout" className="space-y-4">
          {peut("systeme.gerer") && <div className="flex justify-end"><BoutonDictionnaires /></div>}
          <BreakoutCsweb />
        </TabsContent>}
      </Tabs>
      {cible && <DialogueDepot p={cible} onClose={() => setCible(null)} onDone={() => { setCible(null); qc.invalidateQueries({ queryKey: ["pre-zd"] }); qc.invalidateQueries({ queryKey: ["paquets"] }); }} />}
      {histo && <DialogueHistorique p={histo} onClose={() => setHisto(null)} />}
    </>
  );
}

/**
 * Fichiers copiés directement dans le dossier map/ ou lim/ de CSWeb (sans passer par cet écran) : la plateforme les reconnaît
 * à leur nom toutes les 10 minutes ; ce bouton lance la recherche tout de suite et met à jour les lignes.
 */
/** Déclare (ou met à jour) dans CSWeb les dictionnaires CARTO2027 que la plateforme alimente : à relancer quand leur structure change. */
function BoutonDictionnaires() {
  const qc = useQueryClient();
  const m = useMutation({
    mutationFn: () => api.declarerDictionnairesCsweb(),
    onSuccess: (r) => {
      const ok = r.filter((x) => x.ok).map((x) => x.dictionnaire);
      if (ok.length) toast.success(`Dictionnaire(s) déclaré(s) ou mis à jour dans CSWeb : ${ok.join(", ")}`, { duration: 10_000 });
      r.filter((x) => !x.ok).forEach((x) => toast.error(`${x.dictionnaire} : ${x.erreur}`));
      qc.invalidateQueries({ queryKey: ["systeme"] });
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  return (
    <Button variant="outline" disabled={m.isPending} onClick={() => m.mutate()} title="Dépose dans CSWeb les dictionnaires REF_PREZD, BATI, AFFECT et EQUIPE_TERRAIN embarqués dans la plateforme (ce que les tablettes reçoivent par syncdata)">
      <BookOpen className="size-4" />{m.isPending ? "Déclaration…" : "Dictionnaires CSPro dans CSWeb"}
    </Button>
  );
}

function BoutonRapprochement() {
  const qc = useQueryClient();
  const dernier = useQuery({ queryKey: ["rapprochement-csweb"], queryFn: () => api.dernierRapprochementCsweb() });
  const m = useMutation({
    mutationFn: () => api.rapprocherCsweb(),
    onSuccess: (r) => {
      if (!r.cswebLisible) toast.warning("Le dossier de fichiers de CSWeb n'est pas lisible par la plateforme (CSWeb non branché, ou mode API) : rien à rapprocher.");
      else if (r.nouveaux === 0) toast.info(`${r.examines} fichier(s) examiné(s) dans CSWeb : aucune nouveauté${r.ignores.length ? ` · ${r.ignores.length} nom(s) hors convention ignoré(s)` : ""}.`);
      else toast.success(`${r.nouveaux} fichier(s) trouvé(s) dans CSWeb et enregistré(s) : ${r.enregistres.join(" ; ")}`, { duration: 12_000 });
      r.erreurs.slice(0, 3).forEach((e) => toast.error(e));
      qc.invalidateQueries();
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const d = dernier.data;
  return (
    <Button variant="outline" disabled={m.isPending} onClick={() => m.mutate()} title={d ? `Dernier rapprochement : ${dateHeure(d.le)} · ${d.examines} fichier(s), ${d.nouveaux} nouveau(x)` : "Reconnaît les cartes copiées directement dans map/ de CSWeb"}>
      <RefreshCw className={`size-4 ${m.isPending ? "animate-spin" : ""}`} />{m.isPending ? "Lecture de CSWeb…" : "Fichiers déposés dans CSWeb"}
    </Button>
  );
}

/**
 * Cas CSPro écrits par la plateforme pour la pré-ZD : REF_PREZD (sa limite, RP_LIM) avec la version voulue et la version reçue par CSWeb,
 * et les cas ILOT (limites d'îlots, IL_GEO). Un îlot « repris par la tablette » (validé ou redessiné par le chef) n'est plus réécrit.
 */
function CellCas({ p }: { p: PreZd }) {
  const s = p.suiviLimites;
  if (!s || (s.refPrezdVersion == null && s.ilotsCas === 0)) return <Cellule ok={false} texte={p.equipeId ? "en préparation" : "à l'affectation"} ton={p.equipeId ? TONS.alerte : TONS.neutre} />;
  const refOk = s.refPrezdVersion != null && (s.refPrezdEnvoyee ?? 0) >= s.refPrezdVersion;
  const ilotsEnvoyes = s.ilotsCas - s.ilotsEnAttente - s.ilotsEnErreur;
  const erreur = s.refPrezdErreur || s.ilotsEnErreur > 0;
  const ton = erreur ? TONS.critique : refOk && s.ilotsEnAttente === 0 ? undefined : TONS.alerte;
  const lignes = [
    s.refPrezdVersion == null ? "REF_PREZD absent" : `REF_PREZD v${s.refPrezdVersion}${refOk ? " reçu" : s.refPrezdErreur ? " en erreur" : " en attente"}`,
    `ILOT ${ilotsEnvoyes}/${s.ilotsCas} reçus${s.ilotsEnErreur ? ` · ${s.ilotsEnErreur} en erreur` : ""}${s.ilotsRepris ? ` · ${s.ilotsRepris} repris par la tablette` : ""}`,
  ];
  const quand = [s.refPrezdEnvoyeLe, s.ilotsEnvoyesLe].filter(Boolean).sort().at(-1);
  return (
    <div className="text-sm" style={ton ? { color: ton } : undefined} title={s.refPrezdErreur ?? undefined}>
      <div className="font-mono text-xs">{lignes[0]}</div><div className="text-xs">{lignes[1]}</div>
      {quand && <div className="text-xs text-muted-foreground">envoi {dateHeure(quand)}</div>}
    </div>
  );
}

function Cellule({ ok, texte, detail, ton }: { ok: boolean; texte: string; detail?: string; ton?: string }) {
  return <div className="text-sm" style={!ok ? { color: ton ?? TONS.alerte } : undefined}><div className={ok ? "font-mono text-xs" : "font-medium"}>{texte}</div>{detail && <div className="text-xs text-muted-foreground">{detail}</div>}</div>;
}

/** Dépôt (ou remplacement) des fichiers d'une pré-ZD : plusieurs fichiers à la fois, publiés aussitôt dans CSWeb. */
function DialogueDepot({ p, onClose, onDone }: { p: PreZd; onClose: () => void; onDone: () => void }) {
  const champ = useRef<HTMLInputElement>(null);
  const [fichiers, setFichiers] = useState<File[]>([]);
  const [tampon, setTampon] = useState(String(p.carte?.zoneTamponM ?? 200));
  const [pct, setPct] = useState(0);
  const aCarte = fichiers.some((f) => f.name.toLowerCase().endsWith(".mbtiles"));
  /** Nom que CSWeb donnera au fichier (null si le format n'est pas pris en charge). */
  const nomCsweb = (f: File): { dossier: string; nom: string } | null => {
    const n = f.name;
    if (/\.mbtiles$/i.test(n)) return { dossier: "map", nom: `map_${p.codeCsweb}.mbtiles` };
    const ilot = /^ilot[_-].*?[_-]([0-9A-Za-z]{1,6})\.(geo)?json$/i.exec(n);
    if (ilot) return { dossier: "lim", nom: `ilot_${p.codeCsweb}_${ilot[1]}.geojson` };
    const zd = /^zd[_-].*?[_-]([0-9]{1,4})\.(geo)?json$/i.exec(n);
    if (zd) return { dossier: "lim", nom: `zd_${p.codeCsweb}_${zd[1]}.geojson` };
    if (/\.(geo)?json$/i.test(n)) return { dossier: "lim", nom: `lim_${p.codeCsweb}.geojson` };
    return null;
  };
  const valides = fichiers.every((f) => nomCsweb(f) !== null);
  const renommes = fichiers.filter((f) => { const c = nomCsweb(f); return c && c.nom.toLowerCase() !== f.name.toLowerCase(); });
  const envoyer = useMutation({
    mutationFn: () => api.deposerFichiersPreZd(p.code, fichiers, aCarte ? Number(tampon) : undefined, setPct),
    onSuccess: (r) => {
      const nonDeposes = r.filter((x) => x.depotCsweb !== "DEPOSE");
      if (nonDeposes.length === 0) toast.success(`${r.length} fichier(s) déposé(s) dans CSWeb pour ${p.code} : ${r.map((x) => x.cheminCsweb).join(", ")}`);
      else toast.warning(`${r.length} fichier(s) enregistré(s) pour ${p.code}, mais ${nonDeposes.length} n'ont pas atteint CSWeb (${nonDeposes[0].depotErreur ?? "CSWeb non branché"}) ; la plateforme réessaiera automatiquement.`, { duration: 10_000 });
      onDone();
    },
    onError: (e) => { toast.error(messageErreur(e)); setPct(0); },
  });
  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader><DialogTitle>Fichiers de la pré-ZD {p.code}</DialogTitle>
          <DialogDescription>Déposez la carte (.mbtiles), la limite (lim_*.geojson) et les limites d&apos;îlots (ilot_*_zzzz.geojson). Le nom final dans CSWeb est attribué par la plateforme ; chaque fichier remplace celui en vigueur.</DialogDescription></DialogHeader>
        <div className="space-y-3">
          <div className="space-y-1"><Label htmlFor="fichiers">Fichiers</Label>
            <Input id="fichiers" ref={champ} type="file" multiple accept=".mbtiles,.geojson,.json" onChange={(e) => setFichiers(Array.from(e.target.files ?? []))} /></div>
          {fichiers.length > 0 && <ul className="space-y-1 text-xs">{fichiers.map((f) => { const c = nomCsweb(f); const renomme = c && c.nom.toLowerCase() !== f.name.toLowerCase(); return (
            <li key={f.name} className="flex justify-between gap-2"><span className="truncate">{f.name} <span className="text-muted-foreground">({taille(f.size)})</span></span>
              <span className="font-mono" style={{ color: !c ? TONS.critique : renomme ? TONS.critique : undefined }}>{!c ? "format non pris en charge" : `→ ${c.dossier}/${c.nom}`}</span></li>); })}</ul>}
          {renommes.length > 0 && <div role="alert" className="rounded border px-3 py-2 text-xs font-medium" style={{ color: TONS.critique, borderColor: TONS.critique, background: `${TONS.critique}0D` }}>
            Attention : {renommes.length === 1 ? "le fichier" : `${renommes.length} fichiers`} {renommes.map((f) => `« ${f.name} »`).join(", ")} ne {renommes.length === 1 ? "porte" : "portent"} pas le nom attendu pour la pré-ZD {p.code}. {renommes.length === 1 ? "Il sera renommé" : "Ils seront renommés"} dans CSWeb ({renommes.map((f) => nomCsweb(f)!.nom).join(", ")}) : vérifiez que c&apos;est bien {renommes.length === 1 ? "le fichier" : "les fichiers"} de cette pré-ZD avant de publier.</div>}
          {aCarte && <div className="space-y-1"><Label htmlFor="tampon">Zone tampon de la carte (m)</Label><Input id="tampon" className="w-28" inputMode="numeric" value={tampon} onChange={(e) => setTampon(e.target.value.replace(/\D/g, ""))} /></div>}
          <div className="text-xs text-muted-foreground">Actuellement : carte {p.carte ? `v${p.carte.version}` : "absente"} · limite {p.avecLimite ? "en base" : "absente"} · {p.nbIlotsAvecGeojson} / {p.nbIlots} îlots avec limite.</div>
        </div>
        <DialogFooter><Button variant="outline" onClick={onClose}>Annuler</Button>
          <Button disabled={fichiers.length === 0 || !valides || envoyer.isPending || (aCarte && !tampon)} onClick={() => envoyer.mutate()}><Upload className="size-4" />{envoyer.isPending ? `Envoi ${pct} %` : `Publier ${fichiers.length} fichier(s)`}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/** État du fichier côté CSWeb : la tablette ne le reçoit que s'il est bien déposé. */
function DepotCsweb({ etat, erreur, le }: { etat: EtatDepot; erreur?: string; le?: string }) {
  if (etat === "DEPOSE") return <span className="text-sm" style={{ color: TONS.ok }}>déposé<div className="text-xs text-muted-foreground">{dateHeure(le)}</div></span>;
  if (etat === "ECHEC") return <span className="text-sm font-medium" style={{ color: TONS.critique }} title={erreur}>échec, relance automatique<div className="max-w-56 truncate text-xs font-normal">{erreur}</div></span>;
  return <span className="text-sm font-medium" style={{ color: TONS.alerte }}>en attente<div className="text-xs font-normal text-muted-foreground">CSWeb pas encore à jour</div></span>;
}

function DialogueHistorique({ p, onClose }: { p: PreZd; onClose: () => void }) {
  const q = useQuery({ queryKey: ["historique", p.code], queryFn: () => api.historiquePreZd(p.code) });
  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="sm:max-w-3xl">
        <DialogHeader><DialogTitle>Historique des fichiers · {p.code}</DialogTitle><DialogDescription>Toutes les versions déposées, avec leur empreinte MD5 (celle que la tablette vérifie).</DialogDescription></DialogHeader>
        {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : q.data.length === 0 ? <Vide>Aucun fichier déposé pour cette pré-ZD.</Vide> : (
          <div className="max-h-[60vh] overflow-auto"><Table>
            <TableHeader><TableRow><TableHead>Type</TableHead><TableHead>Chemin CSWeb</TableHead><TableHead>Version</TableHead><TableHead className="text-right">Taille</TableHead><TableHead>MD5</TableHead><TableHead>Statut</TableHead><TableHead>Dans CSWeb</TableHead><TableHead>Déposé</TableHead></TableRow></TableHeader>
            <TableBody>{q.data.map((x) => (
              <TableRow key={x.id}><TableCell>{LIBELLE_TYPE[x.type]}{x.ilotNumero ? ` ${x.ilotNumero}` : ""}</TableCell><TableCell className="font-mono text-xs">{x.cheminCsweb ?? x.nomFichier}</TableCell>
                <TableCell>v{String(x.version).padStart(2, "0")}</TableCell><TableCell className="text-right tabular-nums">{taille(x.tailleOctets)}</TableCell>
                <TableCell className="font-mono text-xs" title={x.md5}>{x.md5.slice(0, 10)}…</TableCell><TableCell><Statut valeur={x.statut} /></TableCell>
                <TableCell>{x.statut !== "PUBLIE" ? <span className="text-muted-foreground">—</span> : <DepotCsweb etat={x.depotCsweb} erreur={x.depotErreur} le={x.deposeLe} />}</TableCell>
                <TableCell>{dateHeure(x.creeLe)}<div className="text-xs text-muted-foreground">{x.creePar}{x.commentaire ? ` · ${x.commentaire}` : ""}</div></TableCell></TableRow>))}
            </TableBody></Table></div>)}
      </DialogContent>
    </Dialog>
  );
}

/** Carte de chaque commune découpée en pré-ZD : files/map/map_ccccc.mbtiles (ccccc = code de la commune). */
function CartesCommunes({ gerer, region, district, commune }: { gerer: boolean; region: string; district: string; commune: string }) {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const [cible, setCible] = useState<Commune | null>(null);
  const [voirTout, setVoirTout] = useState(false);
  const decoupees = (q.data ?? []).filter((c) => c.nbPreZd > 0 && (!region || c.regionCode === region) && (!district || c.districtCode === district) && (!commune || c.code === commune));
  const absentes = decoupees.filter((c) => !c.carteCommune);
  const liste = voirTout ? decoupees : absentes;
  if (q.error) return <Erreur erreur={q.error} />;
  if (!q.data || decoupees.length === 0) return null;
  return (
    <Card>
      <CardHeader className="flex flex-row flex-wrap items-start justify-between gap-2"><div className="space-y-1.5">
        <CardTitle className="text-base">Cartes des communes <span className="font-normal text-muted-foreground">({decoupees.length - absentes.length} / {decoupees.length} présentes)</span></CardTitle>
        <CardDescription>Fichier files/map/map_ccccc.mbtiles de chaque commune découpée en pré-ZD. Une carte absente n&apos;empêche pas l&apos;affectation, mais elle est signalée dans les communes et le tableau de bord. Un fichier copié directement dans le dossier map/ de CSWeb est aussi reconnu.</CardDescription></div>
        <Button size="sm" variant="ghost" onClick={() => setVoirTout(!voirTout)}>{voirTout ? "Voir les absentes seulement" : "Voir toutes les communes"}</Button></CardHeader>
      <CardContent>{liste.length === 0 ? <Vide>Toutes les communes découpées ont leur carte.</Vide> : (
        <div className="overflow-x-auto"><Table>
          <TableHeader><TableRow><TableHead>Commune</TableHead><TableHead>Région / district</TableHead><TableHead>Fichier attendu</TableHead><TableHead>État</TableHead><TableHead /></TableRow></TableHeader>
          <TableBody>{liste.map((c) => (
            <TableRow key={c.code} style={{ boxShadow: `inset 3px 0 0 ${c.carteCommune ? TONS.ok : TONS.critique}` }}>
              <TableCell><Link href={`/communes/${c.code}`} className="font-medium underline-offset-4 hover:underline">{c.nom}</Link><div className="text-xs text-muted-foreground">{c.code} · {c.nbPreZd} pré-ZD{c.equipes.length ? ` · ${c.equipes.join(", ")}` : ""}</div></TableCell>
              <TableCell><div>{c.regionNom ?? c.regionCode}</div><div className="text-xs text-muted-foreground">{c.districtNom}</div></TableCell>
              <TableCell className="font-mono text-xs">map/map_{c.code}.mbtiles</TableCell>
              <TableCell>{c.carteCommune ? <Badge style={{ background: TONS.ok }}>Présente</Badge> : <Badge variant="outline" style={{ color: TONS.critique, borderColor: TONS.critique }}>Absente</Badge>}</TableCell>
              <TableCell className="text-right">{gerer && <Button size="sm" variant={c.carteCommune ? "outline" : "default"} onClick={() => setCible(c)}><Upload className="size-4" />{c.carteCommune ? "Remplacer" : "Déposer"}</Button>}</TableCell>
            </TableRow>))}
          </TableBody></Table></div>)}
      </CardContent>
      {cible && <DialogueCarteCommune c={cible} onClose={() => setCible(null)} onDone={() => { setCible(null); ["communes", "anomalies", "territoires"].forEach((k) => qc.invalidateQueries({ queryKey: [k] })); }} />}
    </Card>
  );
}

function DialogueCarteCommune({ c, onClose, onDone }: { c: Commune; onClose: () => void; onDone: () => void }) {
  const [fichier, setFichier] = useState<File | null>(null);
  const [pct, setPct] = useState(0);
  const attendu = `map_${c.code}.mbtiles`;
  const mbtiles = !!fichier && /\.mbtiles$/i.test(fichier.name);
  const conforme = mbtiles && fichier!.name.toLowerCase() === attendu.toLowerCase();
  const envoyer = useMutation({
    mutationFn: () => api.deposerCarteCommune(c.code, fichier!, setPct),
    onSuccess: (r) => { toast.success(`Carte de ${c.nom} publiée dans CSWeb : ${r.cheminCsweb} (v${r.version})`); onDone(); },
    onError: (e) => { toast.error(messageErreur(e)); setPct(0); },
  });
  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader><DialogTitle>Carte de la commune {c.nom}</DialogTitle>
          <DialogDescription>Fichier attendu : <span className="font-mono">{attendu}</span>. Il est publié aussitôt dans CSWeb (map/{attendu}) et remplace la version en vigueur.</DialogDescription></DialogHeader>
        <div className="space-y-2"><Label htmlFor="carte-commune">Fichier MBTiles</Label>
          <Input id="carte-commune" type="file" accept=".mbtiles" onChange={(e) => setFichier(e.target.files?.[0] ?? null)} />
          {fichier && !mbtiles && <p className="text-xs font-medium" style={{ color: TONS.critique }}>« {fichier.name} » n&apos;est pas un fichier .mbtiles.</p>}
          {fichier && mbtiles && !conforme && <div role="alert" className="rounded border px-3 py-2 text-xs font-medium" style={{ color: TONS.critique, borderColor: TONS.critique, background: `${TONS.critique}0D` }}>
            Attention : « {fichier.name} » ne porte pas le nom attendu. La carte sera renommée <span className="font-mono">{attendu}</span> dans CSWeb : vérifiez que c&apos;est bien la carte de la commune {c.nom} ({c.code}) avant de publier.</div>}
          {fichier && mbtiles && <p className="text-xs text-muted-foreground">{taille(fichier.size)}{conforme ? " · nom conforme" : ""}</p>}</div>
        <DialogFooter><Button variant="outline" onClick={onClose}>Annuler</Button>
          <Button disabled={!mbtiles || envoyer.isPending} onClick={() => envoyer.mutate()}><Upload className="size-4" />{envoyer.isPending ? `Envoi ${pct} %` : "Publier la carte"}</Button></DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
