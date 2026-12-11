"use client";

import { Suspense, useCallback, useMemo, useRef, useState } from "react";
import dynamic from "next/dynamic";
import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { ChevronRight, Globe, Image as ImageIcon } from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, EnTete, Erreur, Tuile, TONS, Vide, dateHeure, nombre } from "@/components/commun/commun";
import { LegendeSituation, LegendeTaux, PastilleSituation } from "@/components/carte/legende";
import { COULEURS_SITUATION, LIBELLES_COLORATION, couleurTaux, type ColorationCarte } from "@/components/carte/couleurs";
import { api } from "@/lib/api/endpoints";
import type { NiveauCarte, UniteCarte } from "@/lib/types";

const CarteMapLibre = dynamic(() => import("@/components/carte/carte-maplibre"), { ssr: false, loading: () => <div className="h-[60dvh] min-h-[360px] w-full animate-pulse rounded-md border bg-muted" /> });

const LIBELLE_NIVEAU: Record<NiveauCarte, string> = { region: "Régions", district: "Districts", commune: "Communes", prezd: "Pré-ZD" };

export default function PageCarte() {
  return <Suspense fallback={<Chargement />}><Carte /></Suspense>;
}

function Carte() {
  const params = useSearchParams();
  const router = useRouter();
  const region = params.get("region"), district = params.get("district"), commune = params.get("commune");
  const niveau: NiveauCarte = commune ? "prezd" : district ? "commune" : region ? "district" : "region";
  const [survol, setSurvol] = useState<UniteCarte | null>(null);
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const districts = useQuery({ queryKey: ["districts"], queryFn: () => api.districts() });
  const [selection, setSelection] = useState<string | null>(null);
  const [erreurCarte, setErreurCarte] = useState<string | null>(null);
  const [coloration, setColoration] = useState<ColorationCarte>("situation");
  const exportateur = useRef<((titre: string) => Promise<Blob | null>) | null>(null);
  const onExportPret = useCallback((f: (titre: string) => Promise<Blob | null>) => { exportateur.current = f; }, []);
  const [exportEnCours, setExportEnCours] = useState(false);

  const q = useQuery({
    queryKey: ["carte", niveau, region, district, commune],
    queryFn: () => niveau === "prezd" ? api.cartePreZd(commune!) : niveau === "commune" ? api.carteCommunes(district!) : niveau === "district" ? api.carteDistricts(region!) : api.carteRegions(),
  });
  const geojson = useMemo(() => (q.data ? (JSON.parse(q.data.geojson) as GeoJSON.FeatureCollection) : null), [q.data]);
  const fokontany = useMemo(() => (q.data?.fokontanyGeojson ? (JSON.parse(q.data.fokontanyGeojson) as GeoJSON.FeatureCollection) : null), [q.data]);
  const unites = useMemo(() => q.data?.unites ?? [], [q.data]);
  const total = useMemo(() => unites.reduce((a, u) => ({ nbPreZd: a.nbPreZd + u.nbPreZd, aff: a.aff + u.preZdAffectees, enCours: a.enCours + u.preZdEnCours, term: a.term + u.preZdTerminees,
    ilots: a.ilots + u.nbIlots, ilotsT: a.ilotsT + u.ilotsTermines, structures: a.structures + u.structures, menages: a.menages + u.menages, zd: a.zd + (u.zdPrevues ?? 0) }),
    { nbPreZd: 0, aff: 0, enCours: 0, term: 0, ilots: 0, ilotsT: 0, structures: 0, menages: 0, zd: 0 }), [unites]);

  const descendre = (u: { niveau?: unknown; code?: unknown }) => {
    const code = String(u.code);
    if (u.niveau === "region") router.push(`/carte?region=${code}`);
    else if (u.niveau === "district") router.push(`/carte?region=${region ?? ""}&district=${code}`);
    else if (u.niveau === "commune") router.push(`/carte?region=${region ?? ""}&district=${district ?? ""}&commune=${code}`);
    else if (u.niveau === "prezd") router.push(`/carte/pre-zd/${code}`);
  };

  // fil d'Ariane : noms des entités (Analamanga, Antananarivo Avaradrano…) plutôt que leurs codes
  const nomRegion = (regions.data ?? []).find((r) => r.code === region)?.nom ?? (niveau === "district" ? q.data?.parentNom : undefined);
  const nomDistrict = (districts.data ?? []).find((d) => d.code === district)?.nom ?? (niveau === "commune" ? q.data?.parentNom : undefined);
  const fil: { libelle: string; href: string }[] = [{ libelle: "Madagascar", href: "/carte" }];
  if (region) fil.push({ libelle: nomRegion ?? region, href: `/carte?region=${region}` });
  if (district) fil.push({ libelle: nomDistrict ?? district, href: `/carte?region=${region}&district=${district}` });
  if (commune) fil.push({ libelle: q.data?.parentNom ?? commune, href: `/carte?region=${region}&district=${district}&commune=${commune}` });
  const sansGeom = geojson ? unites.length - geojson.features.length : 0;
  const titreCarte = `${fil[fil.length - 1].libelle} · ${LIBELLE_NIVEAU[niveau]} · ${LIBELLES_COLORATION[coloration]}`;
  const exporterPng = async () => {
    if (!exportateur.current) return;
    setExportEnCours(true);
    try {
      const b = await exportateur.current(titreCarte);
      if (!b) { toast.error("Export impossible : la carte n'est pas rendue"); return; }
      const a = document.createElement("a");
      a.href = URL.createObjectURL(b); a.download = `carte_${niveau}_${(commune ?? district ?? region ?? "madagascar")}_${coloration}.png`; a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 2000);
    } finally { setExportEnCours(false); }
  };
  const couleurUnite = (u: UniteCarte) => coloration === "situation" ? COULEURS_SITUATION[u.situation] : couleurTaux(coloration === "donnees" ? u.tauxDonnees : u.tauxAvancement, u.nbPreZd);
  const enPoint = geojson ? geojson.features.filter((f) => f.geometry?.type === "Point").length : 0;

  return (
    <>
      <EnTete titre="Carte de situation" description="Du pays à la concession : cliquez sur une région, un district, une commune, puis une pré-ZD pour descendre d'un niveau. La couleur donne la situation de chaque unité."
        actions={<>
          {q.data?.demo ? <Badge variant="outline">Données terrain de démonstration</Badge> : q.data && !q.data.sourceBreakout ? <Badge variant="outline">Données terrain non branchées</Badge> : null}
          <Choix aria-label="Coloration de la carte" value={coloration} onChange={(v) => setColoration(v as ColorationCarte)}>
            {(Object.keys(LIBELLES_COLORATION) as ColorationCarte[]).map((k) => <option key={k} value={k}>{LIBELLES_COLORATION[k]}</option>)}
          </Choix>
          <Button variant="outline" size="sm" onClick={exporterPng} disabled={exportEnCours || !geojson || geojson.features.length === 0} title="Image PNG de la carte avec son titre et sa légende, pour les réunions"><ImageIcon className="size-4" />{exportEnCours ? "Export…" : "Exporter en PNG"}</Button>
        </>} />
      <nav aria-label="Fil d'Ariane" className="flex flex-wrap items-center gap-1 text-sm">
        <Globe className="size-4 text-muted-foreground" />
        {fil.map((f, i) => <span key={f.href} className="inline-flex items-center gap-1">
          {i > 0 && <ChevronRight className="size-3.5 text-muted-foreground" />}
          {i === fil.length - 1 ? <span className="font-medium">{f.libelle}</span> : <Link href={f.href} className="text-primary hover:underline">{f.libelle}</Link>}</span>)}
        <span className="ml-2 text-muted-foreground">· {LIBELLE_NIVEAU[niveau]}</span>
      </nav>

      {q.error ? <Erreur erreur={q.error} /> : !q.data ? <Chargement /> : (
        <>
          <Card><CardContent className="grid grid-cols-2 divide-x divide-y sm:grid-cols-4 lg:grid-cols-8 lg:divide-y-0 p-0">
            <Tuile titre={LIBELLE_NIVEAU[niveau]} valeur={unites.length} />
            <Tuile titre="Pré-ZD" valeur={nombre(total.nbPreZd)} detail={total.zd ? `${nombre(total.zd)} ZD prévues` : undefined} />
            <Tuile titre="Affectées" valeur={nombre(total.aff)} ton={TONS.info} detail={total.nbPreZd ? `${Math.round(100 * total.aff / total.nbPreZd)} %` : undefined} />
            <Tuile titre="En cours" valeur={nombre(total.enCours)} ton={TONS.alerte} />
            <Tuile titre="Terminées" valeur={nombre(total.term)} ton={TONS.ok} />
            <Tuile titre="Îlots terminés" valeur={`${nombre(total.ilotsT)} / ${nombre(total.ilots)}`} />
            <Tuile titre="Structures relevées" valeur={nombre(total.structures)} />
            <Tuile titre="Ménages relevés" valeur={nombre(total.menages)} />
          </CardContent></Card>

          <div className="grid gap-4 lg:grid-cols-5">
            <Card className="lg:col-span-3"><CardContent className="space-y-2 pt-4">
              {unites.length === 0 ? <Vide>Aucune unité dans votre périmètre à ce niveau.</Vide> : geojson && geojson.features.length === 0
                ? <Vide>Aucun contour disponible pour ce niveau : importez les géométries des communes dans le Référentiel. La liste reste utilisable.</Vide>
                : <CarteMapLibre unites={geojson} fokontany={fokontany} selection={selection} coloration={coloration} onExportPret={onExportPret} onClicUnite={descendre} onSurvolUnite={(p) => setSurvol(p as UniteCarte | null)} onErreur={setErreurCarte} />}
              {erreurCarte && <p role="alert" className="text-sm text-destructive">{erreurCarte}</p>}
              <div className="flex flex-wrap items-center justify-between gap-2">
                {coloration === "situation" ? <LegendeSituation /> : <LegendeTaux titre={LIBELLES_COLORATION[coloration]} />}
                {fokontany && <span className="inline-flex items-center gap-1.5 text-xs text-muted-foreground"><span className="inline-block h-0 w-5 border-t-2 border-dashed border-[#7C2D12]" />Fokontany ({fokontany.features.length})</span>}
                {enPoint > 0 && <span className="inline-flex items-center gap-1.5 text-xs text-muted-foreground"><span className="inline-block size-2.5 rounded-full border-2 border-white bg-[#9AA5B1] shadow-[0_0_0_1px_#9AA5B1]" />Point = unité sans contour ({enPoint})</span>}
                {sansGeom > 0 && <span className="text-xs text-muted-foreground">{sansGeom} unité(s) sans position, visibles dans la liste.</span>}
              </div>
              <div className="min-h-6 text-sm text-muted-foreground" aria-live="polite">
                {survol ? <>{survol.nom} · <PastilleSituation situation={survol.situation} /> · {survol.nbPreZd ? <>{survol.preZdAffectees}/{survol.nbPreZd} pré-ZD affectées · {survol.tauxDonnees} % avec données · {survol.tauxAvancement} % d&apos;îlots terminés · {nombre(survol.menages)} ménages</> : survol.zdPrevues ? `${nombre(survol.zdPrevues)} ZD prévues, découpage non chargé` : "découpage non chargé"}</> : "Survolez une unité pour voir sa situation, cliquez pour descendre."}
              </div>
            </CardContent></Card>

            <Card className="lg:col-span-2"><CardContent className="pt-4">
              <div className="overflow-x-auto"><Table>
                <TableHeader><TableRow><TableHead>{LIBELLE_NIVEAU[niveau].replace(/s$/, "")}</TableHead><TableHead>Situation</TableHead><TableHead className="text-right">Pré-ZD aff.</TableHead><TableHead className="text-right">Données</TableHead><TableHead className="text-right">Avanc.</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead /></TableRow></TableHeader>
                <TableBody>{[...unites].sort((a, b) => a.tauxAvancement - b.tauxAvancement || a.nom.localeCompare(b.nom)).map((u) => (
                  <TableRow key={u.code} className="cursor-pointer" onMouseEnter={() => setSelection(u.code)} onMouseLeave={() => setSelection(null)} onClick={() => descendre(u)}>
                    <TableCell className="font-medium"><span className="mr-2 inline-block size-2.5 rounded-sm align-middle" style={{ background: couleurUnite(u) }} />{u.nom}{u.equipes.length > 0 && <span className="ml-1 text-xs text-muted-foreground">({u.equipes.join(", ")})</span>}</TableCell>
                    <TableCell className="text-xs">{u.situation === "SANS_DECOUPAGE" ? "Non chargé" : u.situation === "NON_AFFECTEE" ? "Non affectée" : u.situation === "PARTIELLE" ? "Partiellement affectée" : u.situation === "AFFECTEE" ? "Sans données" : u.situation === "EN_COURS" ? "En cours" : "Terminée"}</TableCell>
                    <TableCell className="text-right tabular-nums" title={u.zdPrevues ? `${nombre(u.zdPrevues)} ZD prévues` : undefined}>{u.nbPreZd ? `${u.preZdAffectees}/${u.nbPreZd}` : u.zdPrevues ? <span className="text-muted-foreground">0/{nombre(u.zdPrevues)}</span> : "–"}</TableCell>
                    <TableCell className="text-right tabular-nums" title="Part des pré-ZD avec données reçues">{u.nbPreZd ? `${u.tauxDonnees} %` : "–"}</TableCell>
                    <TableCell className="text-right tabular-nums">{u.tauxAvancement} %</TableCell>
                    <TableCell className="text-right tabular-nums" title={u.derniereDonnee ? `Dernière donnée : ${dateHeure(u.derniereDonnee)}` : undefined}>{nombre(u.menages)}</TableCell>
                    <TableCell className="text-right"><Button size="sm" variant="ghost">{u.niveau === "prezd" ? "Détails" : "Ouvrir"}</Button></TableCell>
                  </TableRow>))}
                </TableBody></Table></div>
            </CardContent></Card>
          </div>
        </>
      )}
    </>
  );
}
