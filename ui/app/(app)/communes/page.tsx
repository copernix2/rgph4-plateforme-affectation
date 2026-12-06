"use client";

import { Suspense, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, Choix, EnTete, Erreur, Tuile, TONS, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { useAuth } from "@/lib/auth";
import { CarteAbsente, cibleCommune, FeuPreparation, SituationCommune } from "@/components/commun/communes";
import type { Commune } from "@/lib/types";

export default function PageCommunes() {
  return <Suspense fallback={<Chargement />}><Communes /></Suspense>;
}

function Communes() {
  const params = useSearchParams();
  const router = useRouter();
  const { a } = useAuth();
  const central = a("ADMIN", "SUPERVISEUR_NATIONAL");
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const preparation = useQuery({ queryKey: ["preparation"], queryFn: api.preparationCommunes, refetchInterval: 120_000 });
  const prep = Object.fromEntries((preparation.data ?? []).map((p) => [p.code, p]));
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const [filtre, setFiltre] = useState("");
  const [region, setRegion] = useState("");
  const [district, setDistrict] = useState(params.get("district") ?? "");
  const [situation, setSituation] = useState(params.get("situation") ?? "");
  const districts = useQuery({ queryKey: ["districts", region], queryFn: () => api.districts(region || undefined) });
  // Régions et districts limités à ceux qui ont des communes dans le périmètre
  const codesRegions = new Set((communes.data ?? []).map((c) => c.regionCode));
  const codesDistricts = new Set((communes.data ?? []).map((c) => c.districtCode));
  const choixRegions = (regions.data ?? []).filter((r) => codesRegions.has(r.code));
  const choixDistricts = (districts.data ?? []).filter((d) => codesDistricts.has(d.code));
  const toutes = communes.data ?? [];
  const liste = toutes.filter((c) => (!region || c.regionCode === region) && (!district || c.districtCode === district) && (!situation || (situation === "SANS_CARTE" ? sansCarte(c) : situation === "PRETE" ? prep[c.code]?.feu === "VERT" : situation === "PAS_PRETE" ? prep[c.code]?.feu === "ROUGE" : c.situation === situation))
    && (!filtre || `${c.code} ${c.nom} ${c.districtNom} ${c.regionNom} ${c.equipes.join(" ")}`.toLowerCase().includes(filtre.toLowerCase())));
  const nb = (s: string) => toutes.filter((c) => s === "SANS_CARTE" ? sansCarte(c) : s === "PRETE" ? prep[c.code]?.feu === "VERT" : s === "PAS_PRETE" ? prep[c.code]?.feu === "ROUGE" : c.situation === s).length;
  const bascule = (s: string) => setSituation(situation === s ? "" : s);
  return (
    <>
      <EnTete titre="Communes" description="Cliquez sur une commune : si elle est affectée (même en partie) vous voyez sa situation ; sinon l'écran d'affectation s'ouvre."
        actions={<BoutonExport nomFichier="communes" disabled={!communes.data} colonnes={["Code", "Commune", "Région", "District", "Milieu", "Population projetée", "Pré-ZD", "Pré-ZD affectées", "Situation", "Carte map", "Équipes", "Prêt pour le terrain", "Manques"]}
          lignes={() => liste.map((c) => [c.code, c.nom, c.regionNom ?? c.regionCode, c.districtNom, c.milieu, c.populationProjetee ?? "", c.nbPreZd, c.preZdAffectees, c.situation, c.carteCommune ? `map_${c.code}.mbtiles` : "absente", c.equipes.join(" "), prep[c.code]?.feu ?? "", prep[c.code]?.controles.filter((x) => x.etat !== "OK").map((x) => `${x.libelle} : ${x.detail ?? ""}`).join(" | ") ?? ""])} />} />
      {communes.data && <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-7">
        <Tuile titre="Communes du périmètre" valeur={toutes.length} onClick={() => setSituation("")} actif={!situation} />
        <Tuile titre="Affectées en entier" valeur={nb("COMPLETE")} ton={TONS.ok} onClick={() => bascule("COMPLETE")} actif={situation === "COMPLETE"} />
        <Tuile titre="Partiellement affectées" valeur={nb("PARTIELLE")} ton={nb("PARTIELLE") ? TONS.alerte : undefined} detail="une partie des pré-ZD reste à confier" onClick={() => bascule("PARTIELLE")} actif={situation === "PARTIELLE"} />
        <Tuile titre="Non affectées" valeur={nb("NON_AFFECTEE")} ton={nb("NON_AFFECTEE") ? TONS.critique : undefined} onClick={() => bascule("NON_AFFECTEE")} actif={situation === "NON_AFFECTEE"} />
        <Tuile titre="Carte map_xxxxx absente" valeur={nb("SANS_CARTE")} ton={nb("SANS_CARTE") ? TONS.critique : undefined} detail="communes découpées en pré-ZD" onClick={() => bascule("SANS_CARTE")} actif={situation === "SANS_CARTE"} />
        <Tuile titre="Prêtes pour le terrain" valeur={preparation.data ? nb("PRETE") : "…"} ton={TONS.ok} detail="équipe, comptes, cartes, synchro" onClick={() => bascule("PRETE")} actif={situation === "PRETE"} />
        <Tuile titre="Pas prêtes" valeur={preparation.data ? nb("PAS_PRETE") : "…"} ton={nb("PAS_PRETE") ? TONS.critique : undefined} detail="au moins un prérequis manque" onClick={() => bascule("PAS_PRETE")} actif={situation === "PAS_PRETE"} />
      </CardContent></Card>}
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap gap-2">
          {choixRegions.length > 1 && <Choix value={region} onChange={(v) => { setRegion(v); setDistrict(""); }} aria-label="Filtrer par région"><option value="">Toutes les régions</option>{choixRegions.map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix>}
          {choixDistricts.length > 1 && <Choix value={district} onChange={setDistrict} aria-label="Filtrer par district"><option value="">Tous les districts</option>{choixDistricts.map((d) => <option key={d.code} value={d.code}>{d.nom}</option>)}</Choix>}
          <Choix value={situation} onChange={setSituation} aria-label="Filtrer par situation"><option value="">Toutes les situations</option><option value="NON_AFFECTEE">Non affectées</option><option value="PARTIELLE">Partiellement affectées</option><option value="COMPLETE">Affectées en entier</option><option value="SANS_CARTE">Carte map_xxxxx absente</option><option value="PRETE">Prêtes pour le terrain</option><option value="PAS_PRETE">Pas prêtes pour le terrain</option></Choix>
          <Input placeholder="Code, commune, district, région, équipe" value={filtre} onChange={(e) => setFiltre(e.target.value)} className="max-w-sm" aria-label="Filtrer les communes" />
        </div>
        {communes.error ? <Erreur erreur={communes.error} /> : !communes.data ? <Chargement /> : liste.length === 0 ? <Vide>{toutes.length === 0 ? "Aucune commune dans votre périmètre." : "Aucune commune pour ces filtres."}</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Code</TableHead><TableHead>Commune</TableHead><TableHead>Région</TableHead><TableHead>District</TableHead><TableHead>Milieu</TableHead><TableHead className="text-right">Population projetée</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead>Situation</TableHead><TableHead>Équipes</TableHead><TableHead>Prêt pour le terrain</TableHead></TableRow></TableHeader>
            <TableBody>{liste.map((c) => (
              <TableRow key={c.code} className="cursor-pointer" tabIndex={0} role="link" aria-label={`Ouvrir ${c.nom}`}
                onClick={() => router.push(cibleCommune(c, central))} onKeyDown={(e) => { if (e.key === "Enter") router.push(cibleCommune(c, central)); }}>
                <TableCell className="font-medium text-primary">{c.code}</TableCell>
                <TableCell className="font-medium">{c.nom}</TableCell>
                <TableCell>{c.regionNom ?? c.regionCode ?? "—"}</TableCell><TableCell>{c.districtNom ?? c.districtCode}</TableCell><TableCell>{c.milieu ?? "—"}</TableCell>
                <TableCell className="text-right tabular-nums">{c.populationProjetee == null ? <span className="text-muted-foreground">—</span> : c.populationProjetee.toLocaleString("fr-FR")}</TableCell>
                <TableCell className="text-right tabular-nums">{c.nbPreZd}</TableCell>
                <TableCell><span className="inline-flex flex-wrap gap-1"><SituationCommune c={c} />{sansCarte(c) && <CarteAbsente c={c} />}</span></TableCell>
                <TableCell>{c.equipes.length === 0 ? <span className="text-muted-foreground">—</span> : c.equipes.map((e) => <Badge key={e} variant="secondary" className="me-1">{e}</Badge>)}</TableCell>
                <TableCell>{preparation.data ? <FeuPreparation p={prep[c.code]} /> : <span className="text-muted-foreground">…</span>}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
    </>
  );
}

/** Commune découpée en pré-ZD dont la carte map_ccccc.mbtiles manque dans CSWeb. */
const sansCarte = (c: Commune) => c.nbPreZd > 0 && !c.carteCommune;
