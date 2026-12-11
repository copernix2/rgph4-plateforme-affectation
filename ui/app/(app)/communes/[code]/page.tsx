"use client";

import { use, useMemo } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { Download, MapPinned } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, dateHeure, EnTete, Erreur, nombre, Statut, taille, TONS, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { apiClient } from "@/lib/api/client";
import { useAuth } from "@/lib/auth";
import type { DetailPreZd } from "@/lib/types";
import { FEU, ListeControles } from "@/components/commun/communes";

const COULEURS = { recues: TONS.ok, encours: TONS.alerte, sanscarte: TONS.critique, libre: TONS.neutre, affectee: TONS.info };

function couleur(p: DetailPreZd) {
  if (!p.equipeId) return COULEURS.libre;
  if (!p.raster) return COULEURS.sanscarte;
  if (p.retard) return COULEURS.encours;
  if (p.donneesRecues || p.statut === "VALIDEE") return COULEURS.recues;
  return COULEURS.affectee;
}

/** Tuile d'indicateur. */
function Tuile({ titre, valeur, detail, ton }: { titre: string; valeur: string; detail?: string; ton?: string }) {
  return <div className="flex flex-col gap-0.5 px-4 py-3"><span className="text-xs text-muted-foreground">{titre}</span>
    <span className="text-2xl font-semibold tabular-nums" style={ton ? { color: ton } : undefined}>{valeur}</span>{detail && <span className="text-xs text-muted-foreground">{detail}</span>}</div>;
}

type Feature = { geometry: { type: string; coordinates: number[][][] | number[][][][] }; properties: { code: string } };

/** Carte des pré-ZD de la commune, dessinée à partir du GeoJSON (sans fond de carte, comme la mosaïque vectorielle). */
function CartePreZd({ features, lignes }: { features: Feature[]; lignes: DetailPreZd[] }) {
  const parCode = useMemo(() => Object.fromEntries(lignes.map((l) => [l.code, l])), [lignes]);
  const anneaux = useMemo(() => features.flatMap((f) => {
    const g = f.geometry;
    const polys = g.type === "Polygon" ? [g.coordinates as number[][][]] : g.type === "MultiPolygon" ? (g.coordinates as number[][][][]) : [];
    return polys.map((poly) => ({ code: f.properties.code, anneau: poly[0] }));
  }), [features]);
  if (!anneaux.length) return <Vide>Aucune géométrie de pré-ZD importée pour cette commune (Référentiel → géométries pré-ZD).</Vide>;
  const xs = anneaux.flatMap((a) => a.anneau.map((c) => c[0])), ys = anneaux.flatMap((a) => a.anneau.map((c) => c[1]));
  const minX = Math.min(...xs), maxX = Math.max(...xs), minY = Math.min(...ys), maxY = Math.max(...ys);
  const L = 400, H = 300, m = 10;
  const kx = Math.cos(((minY + maxY) / 2) * Math.PI / 180);
  const ech = Math.min((L - 2 * m) / ((maxX - minX) * kx || 1), (H - 2 * m) / ((maxY - minY) || 1));
  const px = (c: number[]) => `${(m + (c[0] - minX) * kx * ech).toFixed(1)},${(H - m - (c[1] - minY) * ech).toFixed(1)}`;
  return (
    <svg viewBox={`0 0 ${L} ${H}`} role="img" aria-label="Carte des pré-ZD de la commune, colorées selon leur état" className="h-auto w-full rounded-md bg-muted/40">
      {anneaux.map((a, i) => {
        const l = parCode[a.code]; const col = l ? couleur(l) : COULEURS.libre;
        const cx = a.anneau.reduce((s, c) => s + c[0], 0) / a.anneau.length, cy = a.anneau.reduce((s, c) => s + c[1], 0) / a.anneau.length;
        return <g key={i}><polygon points={a.anneau.map(px).join(" ")} fill={col} fillOpacity={0.28} stroke={col} strokeWidth={1.2} strokeDasharray={l?.equipeId ? undefined : "4 3"}>
          <title>{a.code}{l?.alerte ? ` · ${l.alerte}` : ""}</title></polygon>
          <text x={px([cx, cy]).split(",")[0]} y={px([cx, cy]).split(",")[1]} fontSize="9" textAnchor="middle" fill="#1C2430">{l?.numero ?? a.code}</text></g>;
      })}
    </svg>
  );
}

export default function PageCommune({ params }: { params: Promise<{ code: string }> }) {
  const { code } = use(params);
  const { a } = useAuth();
  const d = useQuery({ queryKey: ["commune", code], queryFn: () => api.detailCommune(code), refetchInterval: 120_000 });
  const prep = useQuery({ queryKey: ["preparation", code], queryFn: () => api.preparationCommune(code), refetchInterval: 120_000 });
  const geo = useQuery({ queryKey: ["geojson", code], queryFn: async () => (await apiClient.get<{ features: Feature[] }>("/api/pre-zd/geojson", { params: { commune: code } })).data });
  const peutRecuperer = a("SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL");
  const central = a("ADMIN", "SUPERVISEUR_NATIONAL");

  async function recuperer() {
    const r = await apiClient.get(api.urlDonneesCommune(code), { responseType: "blob" });
    const url = URL.createObjectURL(r.data as Blob);
    const l = document.createElement("a"); l.href = url; l.download = `donnees_${code}.csv`; l.click(); URL.revokeObjectURL(url);
  }

  if (d.error) return <Erreur erreur={d.error} />;
  if (!d.data) return <Chargement lignes={6} />;
  const c = d.data;
  return (
    <>
      <nav className="text-xs text-muted-foreground" aria-label="Fil d'Ariane"><Link href="/communes" className="hover:underline">Communes</Link> › {c.regionNom} › {c.districtNom} › {c.nom}</nav>
      <EnTete titre={`${c.nom}`} description={`Code ${c.code} · ${c.milieu?.toLowerCase() ?? "milieu non renseigné"} · ${c.nbPreZd} pré-ZD · ${nombre(c.menagesEstimes)} ménages estimés · population projetée ${c.populationProjetee == null ? "non renseignée" : nombre(c.populationProjetee)}`}
        actions={<>
          {central && c.preZdAffectees < c.nbPreZd && <Button asChild variant={c.preZdAffectees === 0 ? "default" : "outline"}><Link href={`/affectation?commune=${c.code}`}><MapPinned className="size-4" />{c.preZdAffectees === 0 ? "Affecter la commune" : `Poursuivre l'affectation (${c.nbPreZd - c.preZdAffectees} pré-ZD restantes)`}</Link></Button>}
          {peutRecuperer && <Button onClick={recuperer} disabled={!c.sourceBreakout} title={c.sourceBreakout ? "Exporter les données de listing reçues dans CSWeb (CSV)" : "Base de breakout CSWeb non branchée"}><Download className="size-4" />Récupérer les données CSWeb</Button>}</>} />
      <div className="flex flex-wrap gap-1">
        {c.equipes.map((e) => <Badge key={e.id} variant="secondary"><Link href={`/equipes/${e.id}`}>{e.code}</Link>&nbsp;· {e.chef ?? "sans chef"} · {e.nbAgents} agents · pré-ZD {e.preZd.length ? e.preZd.join(", ") : "—"}</Badge>)}
        {c.nbPreZd - c.preZdAffectees > 0 ? <Badge variant="outline" className="border-orange-300 text-orange-800">{c.preZdAffectees === 0 ? "Commune non affectée" : `Affectation partielle : ${c.nbPreZd - c.preZdAffectees} pré-ZD non affectées`}</Badge>
          : <Badge className="bg-[#1E5E42]">Commune entièrement affectée</Badge>}
      </div>
      <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-5">
        <Tuile titre="Pré-ZD affectées" valeur={`${c.preZdAffectees} / ${c.nbPreZd}`} />
        <Tuile titre="Pré-ZD avec carte publiée" valeur={`${c.preZdAvecCarte} / ${c.nbPreZd}`} detail={c.vecteur ? `mosaïque ${c.vecteur.nomFichier}` : "pas de mosaïque vectorielle"} />
        <Tuile titre="Pré-ZD avec données dans CSWeb" valeur={c.sourceBreakout ? `${c.preZdAvecDonnees} / ${c.nbPreZd}` : "—"} detail={c.sourceBreakout ? `${c.preZdValidees} découpages validés` : "breakout non branché"} ton={COULEURS.recues} />
        <Tuile titre="Ménages listés" valeur={nombre(c.menagesListes)} detail={c.menagesListes != null && c.menagesEstimes ? `${Math.round((100 * c.menagesListes) / c.menagesEstimes)} % de l'estimation` : undefined} />
        <Tuile titre="Pré-ZD en retard (> 48 h)" valeur={String(c.preZdEnRetard)} ton={c.preZdEnRetard ? COULEURS.encours : undefined} />
      </CardContent></Card>
      <Card className="min-w-0" style={prep.data ? { borderColor: FEU[prep.data.feu].ton } : undefined}>
        <CardHeader className="flex flex-row items-start justify-between gap-2"><div>
          <CardTitle className="text-base flex items-center gap-2">{prep.data && <i className="inline-block size-3 rounded-full" style={{ background: FEU[prep.data.feu].ton }} aria-hidden />}Prêt pour le terrain{prep.data && <span className="text-sm font-normal" style={{ color: FEU[prep.data.feu].ton }}>· {FEU[prep.data.feu].libelle}</span>}</CardTitle>
          <CardDescription>Avant le départ des équipes : tout ce que la tablette attend doit être en place. Rouge dès qu&apos;un prérequis manque, orange sur réserve seulement.</CardDescription></div></CardHeader>
        <CardContent>{prep.error ? <Erreur erreur={prep.error} /> : !prep.data ? <Chargement lignes={3} /> : <ListeControles p={prep.data} />}</CardContent>
      </Card>
      <div className="grid gap-4 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
        <Card className="min-w-0">
          <CardHeader><CardTitle className="text-base">Pré-ZD sur la carte</CardTitle>
            <CardDescription className="flex flex-wrap gap-x-3 gap-y-1">
              {[["données reçues / validée", COULEURS.recues], ["affectée, en attente de données", COULEURS.affectee], ["en retard de synchro", COULEURS.encours], ["sans carte", COULEURS.sanscarte], ["non affectée", COULEURS.libre]].map(([t, col]) => (
                <span key={t} className="inline-flex items-center gap-1"><i className="inline-block size-2 rounded-full" style={{ background: col }} />{t}</span>))}
            </CardDescription></CardHeader>
          <CardContent>{geo.error ? <Erreur erreur={geo.error} /> : !geo.data ? <Chargement /> : <CartePreZd features={geo.data.features} lignes={c.preZd} />}</CardContent>
        </Card>
        <Card className="min-w-0">
          <CardHeader className="flex flex-row items-start justify-between gap-2"><div><CardTitle className="text-base">Pré-ZD : carte et données reçues</CardTitle>
            {!c.sourceBreakout && <CardDescription>Les volumes (structures, ménages) et les dates viennent de la base de breakout CSWeb, qui n&apos;est pas branchée. Les états viennent de la plateforme.</CardDescription>}</div>
            <BoutonExport nomFichier={`commune_${c.code}_pre_zd`} colonnes={["Pré-ZD", "Équipe", "Agents", "Carte (version)", "Données CSWeb", "Structures", "Ménages listés", "Ménages estimés", "Dernière synchro", "État", "Alerte"]}
              lignes={() => c.preZd.map((p) => [p.code, p.equipeCode, p.nbAgents, p.raster ? p.raster.version : "", c.sourceBreakout ? (p.donneesRecues ? "oui" : "non") : "", p.structures, p.menages, p.menagesEstimes, p.derniereMaj ?? p.derniereSynchro ? dateHeure(p.derniereMaj ?? p.derniereSynchro) : "", p.statut, p.alerte])} /></CardHeader>
          <CardContent>
            {c.preZd.length === 0 ? <Vide>Aucune pré-ZD importée pour cette commune.</Vide> : <div className="overflow-x-auto"><Table>
              <TableHeader><TableRow><TableHead>Pré-ZD</TableHead><TableHead>Équipe · agents</TableHead><TableHead>Carte raster</TableHead><TableHead>Données CSWeb</TableHead>
                <TableHead className="text-right">Structures</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead>Dernière synchro</TableHead><TableHead>État</TableHead></TableRow></TableHeader>
              <TableBody>{c.preZd.map((p) => (
                <TableRow key={p.code} className={p.retard ? "bg-orange-50" : !p.raster && p.equipeId ? "bg-red-50" : undefined}>
                  <TableCell className="font-medium">{p.code}</TableCell>
                  <TableCell>{p.equipeCode ? `${p.equipeCode} · ${p.nbAgents} agent${p.nbAgents > 1 ? "s" : ""}` : <span className="text-muted-foreground">non affectée</span>}</TableCell>
                  <TableCell>{p.raster ? <Badge variant="secondary">v{String(p.raster.version).padStart(2, "0")} · {taille(p.raster.tailleOctets)}</Badge> : <Badge variant="destructive">aucune carte</Badge>}</TableCell>
                  <TableCell>{!c.sourceBreakout ? "—" : p.donneesRecues ? <Badge style={{ background: COULEURS.recues }}>reçues</Badge> : <Badge variant="outline">aucune</Badge>}</TableCell>
                  <TableCell className="text-right tabular-nums">{nombre(p.structures)}</TableCell>
                  <TableCell className="text-right tabular-nums">{nombre(p.menages)} / {nombre(p.menagesEstimes)}</TableCell>
                  <TableCell className={p.retard ? "font-medium text-orange-800" : undefined}>{dateHeure(p.derniereMaj ?? p.derniereSynchro)}</TableCell>
                  <TableCell><div className="flex flex-wrap gap-1"><Statut valeur={p.statut} />{p.alerte && <Badge variant="outline" className="border-orange-300 text-orange-800">{p.alerte}</Badge>}</div></TableCell>
                </TableRow>))}
              </TableBody></Table></div>}
            <p className="mt-3 text-xs text-muted-foreground">Ménages : listés / estimés. « Données CSWeb » : des enregistrements de la pré-ZD sont arrivés sur le serveur CSWeb par synchronisation des tablettes. « Récupérer » exporte ces données pour le labo SIG.</p>
          </CardContent>
        </Card>
      </div>
    </>
  );
}
