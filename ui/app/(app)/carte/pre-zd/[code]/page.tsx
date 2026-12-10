"use client";

import { use, useMemo, useState } from "react";
import dynamic from "next/dynamic";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { ChevronRight, Globe, X } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Chargement, EnTete, Erreur, Statut, Tuile, TONS, Vide, dateHeure, nombre } from "@/components/commun/commun";
import { LegendeClasses } from "@/components/carte/legende";
import { COULEURS_CLASSE, COULEURS_TYPE } from "@/components/carte/couleurs";
import { api } from "@/lib/api/endpoints";
import type { Repartition } from "@/lib/types";

const CarteMapLibre = dynamic(() => import("@/components/carte/carte-maplibre"), { ssr: false, loading: () => <div className="h-[60dvh] min-h-[360px] w-full animate-pulse rounded-md border bg-muted" /> });

/** Répartition en barres horizontales (une couleur, longueurs proportionnelles). */
function Barres({ titre, lignes, couleur }: { titre: string; lignes: Repartition[]; couleur?: (cle: string) => string }) {
  const max = Math.max(1, ...lignes.map((l) => l.nombre));
  return <Card><CardHeader className="pb-2"><CardTitle className="text-sm">{titre}</CardTitle></CardHeader>
    <CardContent className="space-y-1.5">
      {lignes.length === 0 ? <p className="text-xs text-muted-foreground">Aucune donnée.</p> : lignes.map((l) => <div key={l.cle} className="grid grid-cols-[minmax(0,1fr)_3rem] items-center gap-2 text-xs">
        <div><div className="flex justify-between"><span className="truncate">{l.libelle}</span></div>
          <div className="h-2 rounded-sm bg-muted"><div className="h-2 rounded-sm" style={{ width: `${(100 * l.nombre) / max}%`, background: couleur ? couleur(l.cle) : TONS.info }} /></div></div>
        <span className="text-right tabular-nums">{nombre(l.nombre)}</span></div>)}
    </CardContent></Card>;
}

export default function PagePreZdCarte({ params }: { params: Promise<{ code: string }> }) {
  const { code } = use(params);
  const [cle, setCle] = useState<string | null>(null);
  const [erreurCarte, setErreurCarte] = useState<string | null>(null);
  const tb = useQuery({ queryKey: ["carte-prezd", code], queryFn: () => api.tableauPreZd(code) });
  const pts = useQuery({ queryKey: ["carte-prezd-concessions", code], queryFn: () => api.concessionsPreZd(code) });
  const batis = useQuery({ queryKey: ["carte-prezd-batis", code], queryFn: () => api.batisPreZd(code) });
  const fond = useQuery({ queryKey: ["carte-prezd-fond", code], queryFn: () => api.fondPreZd(code) });
  const fiche = useQuery({ queryKey: ["concession", code, cle], queryFn: () => api.concession(code, cle!), enabled: !!cle });
  const ilots = useMemo(() => (tb.data ? (JSON.parse(tb.data.ilotsGeojson) as GeoJSON.FeatureCollection) : null), [tb.data]);
  const limite = useMemo(() => (tb.data?.limiteGeojson ? (JSON.parse(tb.data.limiteGeojson) as GeoJSON.Feature) : null), [tb.data]);
  const t = tb.data;
  const parJour = useMemo(() => (t?.parJour ?? []).map((j) => ({ cle: j.jour, libelle: new Date(j.jour).toLocaleDateString("fr-FR", { day: "2-digit", month: "short" }), nombre: j.structures })), [t]);
  const communeCode = code.split("_")[0];

  return (
    <>
      <EnTete titre={`${t?.unite.nom ?? "Pré-ZD"} · ${t?.communeNom ?? code}`} description="Tableau de bord de la pré-ZD : unités relevées par les agents, en couleur suivant le type de bâtiment, sur les bâtiments initiaux détectés au bureau (points blancs). Cliquez sur un point pour ouvrir sa fiche."
        actions={<>{t?.source === "SIG" && <Badge variant="outline">Bâtis SIG du bureau (données test)</Badge>}{t?.source === "DEMO" && <Badge variant="outline">Données terrain de démonstration</Badge>}{t?.source === "AUCUNE" && <Badge variant="outline">Données terrain non branchées</Badge>}
          <Button asChild variant="outline" size="sm"><Link href={`/pre-zd?commune=${communeCode}`}>Fiche pré-ZD</Link></Button></>} />
      <nav aria-label="Fil d'Ariane" className="flex flex-wrap items-center gap-1 text-sm">
        <Globe className="size-4 text-muted-foreground" /><Link href="/carte" className="text-primary hover:underline">Madagascar</Link>
        {t?.regionNom && <><ChevronRight className="size-3.5 text-muted-foreground" /><span>{t.regionNom}</span></>}
        {t?.districtNom && <><ChevronRight className="size-3.5 text-muted-foreground" /><span>{t.districtNom}</span></>}
        <ChevronRight className="size-3.5 text-muted-foreground" /><Link href={`/carte?commune=${communeCode}`} className="text-primary hover:underline">{t?.communeNom ?? communeCode}</Link>
        <ChevronRight className="size-3.5 text-muted-foreground" /><span className="font-medium">{t?.unite.nom ?? code}</span>
      </nav>

      {tb.error ? <Erreur erreur={tb.error} /> : !t ? <Chargement /> : (
        <>
          <Card><CardContent className="grid grid-cols-2 divide-x divide-y sm:grid-cols-4 lg:grid-cols-8 lg:divide-y-0 p-0">
            <Tuile titre="Statut" valeur={<Statut valeur={t.statut} />} detail={t.equipeCode ? `Équipe ${t.equipeCode}` : "Non affectée"} />
            <Tuile titre="Concessions" valeur={nombre(t.concessions)} detail={t.pointsASupprimer ? `${t.pointsASupprimer} à supprimer` : undefined} />
            <Tuile titre="Bâtiments" valeur={nombre(t.batiments)} ton={COULEURS_TYPE[1]} />
            <Tuile titre="Infrastructures" valeur={nombre(t.infrastructures)} ton={COULEURS_TYPE[2]} detail={t.sitesSansAbri ? `${t.sitesSansAbri} site(s) sans-abri` : undefined} />
            <Tuile titre="Ménages" valeur={nombre(t.menages)} detail={t.menagesEstimes ? `estimés : ${nombre(t.menagesEstimes)}` : undefined} ton={t.menagesEstimes && t.menages > 1.3 * t.menagesEstimes ? TONS.alerte : undefined} />
            <Tuile titre="Personnes" valeur={nombre(t.personnes)} detail={t.populationEstimee ? `estimées : ${nombre(t.populationEstimee)}` : undefined} />
            <Tuile titre="Îlots terminés" valeur={`${t.unite.ilotsTermines} / ${t.unite.nbIlots}`} ton={TONS.ok} />
            <Tuile titre="Avancement" valeur={`${t.unite.tauxAvancement} %`} detail={t.unite.derniereDonnee ? `dernier relevé ${dateHeure(t.unite.derniereDonnee)}` : undefined} />
          </CardContent></Card>

          <div className="grid gap-4 lg:grid-cols-5">
            <Card className="lg:col-span-3"><CardContent className="space-y-2 pt-4">
              {!limite && !ilots?.features.length && !pts.data?.features.length && !batis.data?.features.length
                ? <Vide>Ni limite, ni îlots, ni concessions géolocalisées pour cette pré-ZD : déposez la limite et les îlots dans « Paquets de cartes ».</Vide>
                : <CarteMapLibre onErreur={setErreurCarte} className="h-[60dvh] min-h-[360px] w-full rounded-md border" ilots={ilots} limite={limite} points={pts.data ?? null}
                    batis={t.source === "SIG" ? null : batis.data ?? null}
                    fond={fond.data ? { tuiles: fond.data.tuiles, zoomMin: fond.data.zoomMin, zoomMax: fond.data.zoomMax, emprise: fond.data.emprise } : null}
                    onClicPoint={(p) => setCle(String(p.cle))} />}
              {erreurCarte && <p role="alert" className="text-sm text-destructive">{erreurCarte}</p>}
              <div className="flex flex-wrap items-center justify-between gap-2"><LegendeClasses lignes={t.parType} batisInitiaux={t.source === "SIG" ? 0 : batis.data?.features.length ?? 0} />
                <span className="text-xs text-muted-foreground">{fond.data ? "Fond : carte MBTiles de la pré-ZD" : t.carteDisponible ? "Fond indisponible" : "Aucune carte raster déposée pour cette pré-ZD"}</span></div>
            </CardContent></Card>

            <div className="space-y-4 lg:col-span-2">
              {cle && <Card><CardHeader className="flex-row items-start justify-between pb-2"><CardTitle className="text-sm">Concession {fiche.data?.numero ?? ""} {fiche.data?.ilotNumero ? `· îlot ${fiche.data.ilotNumero}` : ""}</CardTitle>
                <Button size="icon" variant="ghost" aria-label="Fermer la fiche" onClick={() => setCle(null)}><X className="size-4" /></Button></CardHeader>
                <CardContent className="text-sm">
                  {fiche.error ? <Erreur erreur={fiche.error} /> : !fiche.data ? <Chargement lignes={3} /> : (
                    <dl className="grid grid-cols-[8rem_1fr] gap-x-3 gap-y-1">
                      <dt className="text-muted-foreground">Type</dt><dd><span className="mr-1.5 inline-block size-2.5 rounded-full align-middle" style={{ background: COULEURS_TYPE[fiche.data.type] }} />{fiche.data.typeLibelle}</dd>
                      <dt className="text-muted-foreground">Position</dt><dd className="tabular-nums">{fiche.data.latitude.toFixed(6)}, {fiche.data.longitude.toFixed(6)}</dd>
                      <dt className="text-muted-foreground">Agent</dt><dd>{fiche.data.agentNom ?? fiche.data.agentLogin ?? "—"}{fiche.data.agentLogin && fiche.data.agentNom ? <span className="text-muted-foreground"> ({fiche.data.agentLogin})</span> : null}</dd>
                      <dt className="text-muted-foreground">Relevé le</dt><dd>{dateHeure(fiche.data.dateReleve)}</dd>
                      {Object.entries(fiche.data.details).map(([k, v]) => <div key={k} className="contents"><dt className="text-muted-foreground">{k}</dt><dd>{String(v)}</dd></div>)}
                    </dl>)}
                </CardContent></Card>}
              <Barres titre="Par type de bâtiment ou d'unité" lignes={t.parType} couleur={(c) => COULEURS_CLASSE[c] ?? TONS.info} />
              <Barres titre="Par agent" lignes={t.parAgent} />
              <Barres titre="Par îlot" lignes={t.parIlot} />
              <Barres titre="Structures relevées par jour" lignes={parJour} couleur={() => TONS.ok} />
            </div>
          </div>
        </>
      )}
    </>
  );
}
