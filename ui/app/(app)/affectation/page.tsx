"use client";

import { Suspense, useMemo, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, Choix, EnTete, Erreur, Statut, Vide, Pagination, usePagination } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import type { Commune, PreZd } from "@/lib/types";
import { COULEURS_SITUATION, situationPreZd } from "@/lib/situation-pre-zd";
import { FILTRE_VIDE, FiltresCommunes, filtrerCommune, IntrantsCommune, SituationCommune, type FiltreCommunes } from "@/components/commun/communes";
import { useAuth } from "@/lib/auth";

export default function PageAffectation() {
  return <Suspense fallback={<Chargement />}><Affectation /></Suspense>;
}

/** Étape centrale : une commune entière, ou une partie (ensemble de pré-ZD), est confiée à une équipe. */
function Affectation() {
  const params = useSearchParams();
  const qc = useQueryClient();
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const equipes = useQuery({ queryKey: ["equipes"], queryFn: api.equipes });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  const [filtre, setFiltre] = useState("");
  const [codeChoisi, setCode] = useState<string | null>(null);
  // La commune ouverte vient de l'URL (?commune=) tant que l'utilisateur n'en a pas choisi une autre
  const code = codeChoisi ?? params.get("commune");
  const [mode, setMode] = useState<"toute" | "partie">("toute");
  const [equipe, setEquipe] = useState("");
  const [choisies, setChoisies] = useState<Set<string>>(new Set());
  const [rechEquipe, setRechEquipe] = useState(""); const [rechPreZd, setRechPreZd] = useState("");
  const [fEquipe, setFEquipe] = useState(""); const [fTexte, setFTexte] = useState("");
  // filtres : intrants, pré-ZD et territoire selon le niveau de l'utilisateur
  const { a } = useAuth();
  const niveau = a("ADMIN", "SUPERVISEUR_NATIONAL") ? "national" : a("SUPERVISEUR_REGIONAL") ? "regional" : "local";
  const [fGauche, setFGauche] = useState<FiltreCommunes>(FILTRE_VIDE);
  const [fBas, setFBas] = useState<FiltreCommunes>(FILTRE_VIDE);
  const preZd = useQuery({ queryKey: ["pre-zd", code], queryFn: () => api.preZd({ commune: code! }), enabled: !!code });
  const commune = useMemo(() => communes.data?.find((c) => c.code === code) ?? null, [communes.data, code]);
  const idParCode = useMemo(() => Object.fromEntries((equipes.data ?? []).map((e) => [e.code, e.id])), [equipes.data]);
  const rafraichir = () => { qc.invalidateQueries({ queryKey: ["communes"] }); qc.invalidateQueries({ queryKey: ["equipes"] }); qc.invalidateQueries({ queryKey: ["pre-zd"] }); };
  const libres = (preZd.data ?? []).filter((p) => !p.equipeId);
  // Équipes proposées : actives, filtrées par la recherche (code, chef, nom) ; l'équipe déjà choisie reste visible
  const equipesProposees = (equipes.data ?? []).filter((e) => e.actif)
    .filter((e) => String(e.id) === equipe || !rechEquipe || `${e.code} ${e.chef ?? ""} ${e.nom ?? ""}`.toLowerCase().includes(rechEquipe.toLowerCase()));
  // Pré-ZD montrées quel que soit le mode : libres (cochables en mode « partie », toutes incluses en mode « toute ») et déjà affectées (lecture seule)
  const preZdVisibles = (preZd.data ?? []).filter((p) => !rechPreZd || `${p.numero} ${p.code} ${p.equipeCode ?? ""}`.toLowerCase().includes(rechPreZd.toLowerCase()));

  const affecter = useMutation({
    mutationFn: () => api.affecterCommune(code!, Number(equipe), mode === "toute", mode === "partie" ? [...choisies] : undefined),
    onSuccess: () => {
      const eq = equipes.data?.find((e) => e.id === Number(equipe))?.code;
      toast.success(mode === "toute" ? `Commune ${commune?.nom} affectée à ${eq} avec ses ${libres.length} pré-ZD libres` : `${choisies.size} pré-ZD de ${commune?.nom} affectées à ${eq}`);
      setChoisies(new Set()); setEquipe(""); rafraichir();
    },
    onError: (e) => toast.error(messageErreur(e)),
  });
  const retirer = useMutation({
    mutationFn: ({ c, e }: { c: string; e: number }) => api.retirerCommune(c, e),
    onSuccess: (_, v) => { toast.success(`Équipe retirée de la commune ${v.c}`); rafraichir(); },
    onError: (e) => toast.error(messageErreur(e)),
  });

  // Colonne de gauche : seulement les communes qui restent à affecter (en entier ou en partie) ; la commune ouverte reste visible
  const restantes = (communes.data ?? []).filter((c) => c.situation !== "COMPLETE" || c.code === code);
  const aAffecter = restantes.filter((c) => c.code === code || filtrerCommune(c, fGauche))
    .filter((c) => !filtre || `${c.code} ${c.nom} ${c.districtNom} ${c.regionNom}`.toLowerCase().includes(filtre.toLowerCase()));
  // Tableau du bas : toutes les affectations faites
  const toutesAffectees = (communes.data ?? []).filter((c) => c.equipes.length > 0 || c.preZdAffectees > 0);
  const affectees = toutesAffectees
    .filter((c) => filtrerCommune(c, fBas) && (!fEquipe || c.equipes.includes(fEquipe))
      && (!fTexte || `${c.code} ${c.nom} ${c.districtNom} ${c.equipes.join(" ")}`.toLowerCase().includes(fTexte.toLowerCase())));
  const pagGauche = usePagination(aAffecter, 25, `${filtre}|${JSON.stringify(fGauche)}`);
  const pagBas = usePagination(affectees, 25, `${fTexte}|${fEquipe}|${JSON.stringify(fBas)}`);
  const basculer = (c: string) => setChoisies((s) => { const n = new Set(s); if (n.has(c)) n.delete(c); else n.add(c); return n; });
  // une commune sans pré-ZD ne s'affecte pas : son dossier SIG (ou ses pré-ZD) doit d'abord être importé
  const sansPreZd = !!commune && commune.nbPreZd === 0;
  const pret = !sansPreZd && !!equipe && (mode === "toute" ? libres.length > 0 : choisies.size > 0);

  return (
    <>
      <EnTete titre="Affectation des communes aux équipes" description="Le niveau central affecte une commune entière, ou une partie de la commune (un ensemble de pré-ZD), à une équipe. Seules les communes qui restent à affecter sont proposées ; les affectations faites sont listées en bas." />
      <div className="grid gap-4 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
        <Card className="min-w-0">
          <CardHeader><CardTitle className="text-base">Communes à affecter <span className="font-normal text-muted-foreground">({aAffecter.length}{aAffecter.length !== restantes.length ? ` sur ${restantes.length}` : ""})</span></CardTitle>
            <FiltresCommunes valeur={fGauche} onChange={setFGauche} communes={restantes} regions={regions.data} districts={districts.data} niveau={niveau} />
            <Input placeholder="Code, commune, district ou région" value={filtre} onChange={(e) => setFiltre(e.target.value)} aria-label="Filtrer les communes à affecter" /></CardHeader>
          <CardContent className="max-h-[70vh] overflow-y-auto p-0">
            {communes.error ? <div className="p-4"><Erreur erreur={communes.error} /></div> : !communes.data ? <div className="p-4"><Chargement /></div>
              : aAffecter.length === 0 ? <div className="p-4"><Vide>{communes.data.length === 0 ? "Aucune commune. Importez le référentiel depuis la page Référentiel." : restantes.length > 0 ? "Aucune commune ne correspond aux filtres." : "Toutes les communes du périmètre sont entièrement affectées."}</Vide></div> : (
              <><ul className="divide-y">{pagGauche.lignes.map((c) => <LigneCommune key={c.code} c={c} active={c.code === code} onClick={() => { setCode(c.code); setChoisies(new Set()); }} />)}</ul>
              <div className="px-3 pb-2"><Pagination {...pagGauche} nb={pagGauche.lignes.length} unite="communes" /></div></>)}
          </CardContent>
        </Card>
        <Card className="min-w-0">
          {!commune ? <CardContent><Vide>Choisissez une commune dans la liste.</Vide></CardContent> : (<>
            <CardHeader>
              <CardTitle className="flex flex-wrap items-baseline justify-between gap-2 text-base">
                <span>{commune.nom} <span className="text-sm font-normal text-muted-foreground">{commune.code} · {commune.regionNom ?? commune.regionCode} · {commune.districtNom}</span></span>
                <Link href={`/communes/${commune.code}`} className="text-sm font-medium text-primary underline-offset-4 hover:underline">Voir le détail de la commune →</Link>
              </CardTitle>
              <CardDescription className="flex flex-wrap items-center gap-2">Situation <SituationCommune c={commune} /></CardDescription>
              <div className="flex flex-wrap gap-1">{commune.equipes.length === 0 ? <span className="text-sm text-muted-foreground">Aucune équipe</span> : commune.equipes.map((eq) => (
                <Badge key={eq} variant="secondary" className="gap-1">{eq} · {(preZd.data ?? []).filter((p) => p.equipeCode === eq).length} pré-ZD
                  <button type="button" aria-label={`Retirer ${eq} de ${commune.nom}`} className="rounded hover:text-destructive" onClick={() => retirer.mutate({ c: commune.code, e: idParCode[eq] })}><X className="size-3" /></button>
                </Badge>))}</div>
            </CardHeader>
            <CardContent className="space-y-4 border-t pt-4">
              <div className="text-sm font-medium">{commune.situation === "PARTIELLE" ? "Poursuivre l'affectation" : "Nouvelle affectation"}</div>
              {!sansPreZd && !commune.carteCommune && <p className="rounded-md border border-red-300 bg-red-50 p-3 text-sm text-red-900">La carte de la commune <span className="font-mono">map_{commune.code}.mbtiles</span> est absente de CSWeb. L&apos;affectation reste possible, mais déposez-la dans <Link href="/paquets" className="underline">Paquets de cartes</Link> avant le départ de l&apos;équipe.</p>}
              {sansPreZd && <p className="rounded-md border border-amber-300 bg-amber-50 p-3 text-sm text-amber-900">Cette commune n&apos;a pas encore de pré-ZD : elle ne peut pas être affectée. Importez d&apos;abord son dossier SIG (ou ses pré-ZD) dans <Link href="/referentiel" className="underline">Référentiel</Link>.</p>}
              <div className="space-y-1">
                <Label htmlFor="eq">Équipe</Label>
                <div className="flex flex-wrap gap-2">
                  <Input placeholder="Rechercher une équipe (code, chef)" value={rechEquipe} onChange={(e) => setRechEquipe(e.target.value)} className="max-w-xs" aria-label="Rechercher une équipe" />
                  <Choix id="eq" className="min-w-64 flex-1" value={equipe} onChange={setEquipe}>
                    <option value="">Choisir une équipe…</option>
                    {equipesProposees.map((e) => <option key={e.id} value={e.id}>{e.code} · {e.chef ?? "sans chef"} · {e.nbPreZd} pré-ZD</option>)}
                  </Choix>
                </div>
                {equipes.data && equipesProposees.length === 0 && <p className="text-xs text-muted-foreground">Aucune équipe active ne correspond à la recherche.</p>}
              </div>
              <div className="flex flex-wrap gap-2">
                <label className={`flex flex-1 cursor-pointer items-center gap-2 rounded-md border p-3 text-sm ${mode === "toute" ? "border-primary bg-primary/5" : ""}`}>
                  <input type="radio" name="mode" checked={mode === "toute"} onChange={() => setMode("toute")} />{commune.situation === "PARTIELLE" ? "Tout le reste de la commune" : "Toute la commune"} <span className="text-muted-foreground">({libres.length} pré-ZD libres)</span></label>
                <label className={`flex flex-1 cursor-pointer items-center gap-2 rounded-md border p-3 text-sm ${mode === "partie" ? "border-primary bg-primary/5" : ""}`}>
                  <input type="radio" name="mode" checked={mode === "partie"} onChange={() => setMode("partie")} />Une partie : choisir les pré-ZD</label>
              </div>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="text-sm font-medium">Pré-ZD de la commune <span className="font-normal text-muted-foreground">({preZdVisibles.length}{preZdVisibles.length !== (preZd.data?.length ?? 0) ? ` sur ${preZd.data?.length ?? 0}` : ""})</span></div>
                <Input placeholder="Rechercher une pré-ZD (numéro, équipe)" value={rechPreZd} onChange={(e) => setRechPreZd(e.target.value)} className="max-w-xs" aria-label="Rechercher une pré-ZD" />
              </div>
              <Legende />
              {preZd.isLoading ? <Chargement lignes={2} /> : (preZd.data?.length ?? 0) === 0 ? <Vide>Aucune pré-ZD dans cette commune.</Vide> : preZdVisibles.length === 0 ? <Vide>Aucune pré-ZD ne correspond à la recherche.</Vide> : (
                <div className="grid grid-cols-2 gap-2 md:grid-cols-3">
                  {preZdVisibles.map((p) => <TuilePreZd key={p.code} p={p} mode={mode} cochee={mode === "toute" ? !p.equipeId : choisies.has(p.code)} onBascule={() => basculer(p.code)} />)}
                </div>)}
              {libres.length > 0 && <div className="text-xs text-muted-foreground">
                {mode === "toute" ? `Les ${libres.length} pré-ZD libres seront affectées.` : <>{choisies.size} sélectionnée{choisies.size > 1 ? "s" : ""} ·
                  <button type="button" className="ms-1 underline" onClick={() => setChoisies(new Set(libres.map((p) => p.code)))}>tout cocher</button>
                  {choisies.size > 0 && <> · <button type="button" className="underline" onClick={() => setChoisies(new Set())}>tout décocher</button></>}</>}
              </div>}
              {libres.length === 0 && (preZd.data?.length ?? 0) > 0 && <Vide>Toutes les pré-ZD de cette commune sont déjà affectées.</Vide>}
              <div className="flex flex-wrap items-end gap-3">
                <Button disabled={!pret || affecter.isPending} onClick={() => affecter.mutate()}>
                  {affecter.isPending ? "Affectation…" : mode === "toute" ? `Affecter ${libres.length} pré-ZD` : `Affecter ${choisies.size} pré-ZD`}{equipe && equipes.data ? ` à ${equipes.data.find((e) => String(e.id) === equipe)?.code ?? ""}` : ""}</Button>
                {!equipe && <span className="text-xs text-muted-foreground">Choisissez d&apos;abord l&apos;équipe.</span>}
              </div>
              <p className="text-xs text-muted-foreground">Une fois affectée, l&apos;équipe reçoit dans CSWeb ses pré-ZD, ses bâtis et son cahier commune ; les cartes des pré-ZD se récupèrent ensuite depuis la tablette.</p>
            </CardContent>
          </>)}
        </Card>
      </div>
      <Card>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Communes affectées <span className="font-normal text-muted-foreground">({affectees.length})</span></CardTitle>
          <CardDescription>Toutes les affectations faites, en entier ou en partie.</CardDescription></div>
          <BoutonExport nomFichier="communes_affectees" disabled={!communes.data} colonnes={["Code", "Commune", "Région", "District", "Pré-ZD", "Pré-ZD affectées", "Pré-ZD intrants complets", "Carte map", "Situation", "Équipes"]}
            lignes={() => affectees.map((c) => [c.code, c.nom, c.regionNom ?? c.regionCode, c.districtNom, c.nbPreZd, c.preZdAffectees, c.preZdIntrantsComplets, c.carteCommune ? `map_${c.code}.mbtiles` : "absente", c.situation, c.equipes.join(" ")])} /></CardHeader>
        <CardContent className="space-y-3">
          <div className="flex flex-wrap gap-2">
            <FiltresCommunes valeur={fBas} onChange={setFBas} communes={toutesAffectees} regions={regions.data} districts={districts.data} niveau={niveau} />
            <Choix value={fEquipe} onChange={setFEquipe} aria-label="Équipe"><option value="">Toutes les équipes</option>{equipes.data?.map((e) => <option key={e.id} value={e.code}>{e.code}</option>)}</Choix>
            <Input placeholder="Commune, district, équipe" value={fTexte} onChange={(e) => setFTexte(e.target.value)} className="max-w-xs" aria-label="Filtrer les communes affectées" />
          </div>
          {!communes.data ? <Chargement lignes={2} /> : affectees.length === 0 ? <Vide>Aucune commune affectée pour l&apos;instant.</Vide> : (
            <div className="tableau-cartes overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Code</TableHead><TableHead>Commune</TableHead><TableHead>Région</TableHead><TableHead>District</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead>Situation</TableHead><TableHead>Intrants</TableHead><TableHead>Équipes</TableHead><TableHead /></TableRow></TableHeader>
              <TableBody>{pagBas.lignes.map((c) => (
                <TableRow key={c.code}>
                  <TableCell data-label="Code" className="font-medium"><Link className="text-primary underline-offset-4 hover:underline" href={`/communes/${c.code}`}>{c.code}</Link></TableCell>
                  <TableCell data-label="Commune">{c.nom}</TableCell><TableCell data-label="Région">{c.regionNom ?? c.regionCode ?? "—"}</TableCell><TableCell data-label="District">{c.districtNom}</TableCell>
                  <TableCell data-label="Pré-ZD" className="text-right tabular-nums">{c.preZdAffectees} / {c.nbPreZd}</TableCell>
                  <TableCell data-label="Situation"><SituationCommune c={c} /></TableCell>
                  <TableCell data-label="Intrants"><IntrantsCommune c={c} /></TableCell>
                  <TableCell data-label="Équipes">{c.equipes.map((e) => <Badge key={e} variant="secondary" className="me-1">{e}</Badge>)}</TableCell>
                  <TableCell className="text-right">{c.situation === "PARTIELLE" && <Button size="sm" variant="outline" onClick={() => { setCode(c.code); setChoisies(new Set()); window.scrollTo({ top: 0, behavior: "smooth" }); }}>Poursuivre</Button>}</TableCell>
                </TableRow>))}
              </TableBody></Table><Pagination {...pagBas} nb={pagBas.lignes.length} unite="communes" /></div>)}
        </CardContent>
      </Card>
    </>
  );
}

function LigneCommune({ c, active, onClick }: { c: Commune; active: boolean; onClick: () => void }) {
  return (
    <li>
      <button type="button" onClick={onClick} className={`flex w-full items-center gap-3 px-4 py-2.5 text-left text-sm hover:bg-muted/60 ${active ? "border-s-2 border-primary bg-primary/5" : ""}`}>
        <span className="min-w-0 flex-1"><span className="block truncate font-medium">{c.nom}</span><span className="block text-xs text-muted-foreground">{c.code} · {c.nbPreZd} pré-ZD · {c.regionNom ?? c.regionCode} / {c.districtNom}</span></span>
        <span className="flex flex-col items-end gap-1"><SituationCommune c={c} /><IntrantsCommune c={c} /></span>
      </button>
    </li>
  );
}

/** Légende des couleurs : la situation d'une pré-ZD suit les données disponibles pour la tablette (carte, limite, îlots, limites d'îlots). */
function Legende() {
  return (
    <div className="flex flex-wrap items-center gap-3 text-xs text-muted-foreground">
      {(["complete", "partielle", "vide"] as const).map((n) => <span key={n} className="inline-flex items-center gap-1"><span className="inline-block size-3 rounded-sm border" style={{ background: COULEURS_SITUATION[n].fond, borderColor: COULEURS_SITUATION[n].couleur }} />{COULEURS_SITUATION[n].libelle}</span>)}
      <span className="inline-flex items-center gap-1"><span className="inline-block size-3 rounded-sm border border-dashed bg-muted" />Déjà affectée</span>
    </div>
  );
}

/** Une pré-ZD de la commune : couleur selon sa situation, cochable si elle est libre et que l'on choisit une partie ; une pré-ZD déjà affectée reste visible avec son équipe. */
function TuilePreZd({ p, mode, cochee, onBascule }: { p: PreZd; mode: "toute" | "partie"; cochee: boolean; onBascule: () => void }) {
  const s = situationPreZd(p);
  const c = COULEURS_SITUATION[s.niveau];
  const titre = `${p.code} · ${c.libelle}${s.manques.length ? ` · manque : ${s.manques.join(", ")}` : ""}${p.nbLocalites ? ` · ${p.nbLocalites} localité(s)` : ""}`;
  const affectee = !!p.equipeId;
  const classes = `flex items-center gap-2 rounded-md border-s-4 px-3 py-2 text-sm ${affectee ? "border border-dashed bg-muted/60 text-muted-foreground" : "border"} ${!affectee && cochee ? "ring-2 ring-primary/40" : ""}`;
  return (
    <label title={titre} data-situation={s.niveau} className={`${classes} ${affectee || mode === "toute" ? "" : "cursor-pointer"}`} style={{ borderInlineStartColor: c.couleur, background: affectee ? undefined : c.fond }}>
      <input type="checkbox" checked={affectee ? false : cochee} disabled={affectee || mode === "toute"} onChange={onBascule} aria-label={`Pré-ZD ${p.numero}`} />
      <span className="min-w-0 flex-1">
        <span className="font-medium">{p.numero}</span><span className="text-muted-foreground"> · {p.menagesEstimes ?? "?"} mén.</span>
        <span className="block truncate text-xs" style={{ color: affectee ? undefined : c.couleur }}>{affectee ? <>{p.equipeCode} <Statut valeur={p.statut} /></> : s.manques.length ? `manque : ${s.manques.join(", ")}` : c.libelle}</span>
      </span>
    </label>
  );
}
