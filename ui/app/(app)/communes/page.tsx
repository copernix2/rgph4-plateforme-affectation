"use client";

import { Suspense, useState } from "react";
import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { BoutonExport, Chargement, Choix, EnTete, Erreur, Vide } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";

export default function PageCommunes() {
  return <Suspense fallback={<Chargement />}><Communes /></Suspense>;
}

function Communes() {
  const params = useSearchParams();
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const regions = useQuery({ queryKey: ["regions"], queryFn: api.regions });
  const [filtre, setFiltre] = useState("");
  const [region, setRegion] = useState("");
  const [district, setDistrict] = useState(params.get("district") ?? "");
  const districts = useQuery({ queryKey: ["districts", region], queryFn: () => api.districts(region || undefined) });
  // Régions et districts limités à ceux qui ont des communes dans le périmètre
  const codesRegions = new Set((communes.data ?? []).map((c) => c.regionCode));
  const codesDistricts = new Set((communes.data ?? []).map((c) => c.districtCode));
  const choixRegions = (regions.data ?? []).filter((r) => codesRegions.has(r.code));
  const choixDistricts = (districts.data ?? []).filter((d) => codesDistricts.has(d.code));
  const liste = (communes.data ?? []).filter((c) => (!region || c.regionCode === region) && (!district || c.districtCode === district)
    && (!filtre || `${c.code} ${c.nom} ${c.districtNom}`.toLowerCase().includes(filtre.toLowerCase())));
  return (
    <>
      <EnTete titre="Communes" description="Ouvrez une commune pour voir, pré-ZD par pré-ZD, l'équipe, la carte publiée et les données arrivées dans CSWeb."
        actions={<BoutonExport nomFichier="communes" disabled={!communes.data} colonnes={["Code", "Commune", "District", "Région", "Milieu", "Pré-ZD", "Équipes"]}
          lignes={() => liste.map((c) => [c.code, c.nom, c.districtNom, c.regionCode, c.milieu, c.nbPreZd, c.equipes.join(" ")])} />} />
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap gap-2">
          {choixRegions.length > 1 && <Choix value={region} onChange={(v) => { setRegion(v); setDistrict(""); }} aria-label="Filtrer par région"><option value="">Toutes les régions</option>{choixRegions.map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix>}
          {choixDistricts.length > 1 && <Choix value={district} onChange={setDistrict} aria-label="Filtrer par district"><option value="">Tous les districts</option>{choixDistricts.map((d) => <option key={d.code} value={d.code}>{d.nom}</option>)}</Choix>}
          <Input placeholder="Code, commune ou district" value={filtre} onChange={(e) => setFiltre(e.target.value)} className="max-w-sm" aria-label="Filtrer les communes" />
        </div>
        {communes.error ? <Erreur erreur={communes.error} /> : !communes.data ? <Chargement /> : liste.length === 0 ? <Vide>Aucune commune dans votre périmètre.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Code</TableHead><TableHead>Commune</TableHead><TableHead>District</TableHead><TableHead>Milieu</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead>Équipes</TableHead></TableRow></TableHeader>
            <TableBody>{liste.map((c) => (
              <TableRow key={c.code}>
                <TableCell className="font-medium"><Link className="text-primary underline-offset-4 hover:underline" href={`/communes/${c.code}`}>{c.code}</Link></TableCell>
                <TableCell><Link className="underline-offset-4 hover:underline" href={`/communes/${c.code}`}>{c.nom}</Link></TableCell>
                <TableCell>{c.districtNom}</TableCell><TableCell>{c.milieu ?? "—"}</TableCell>
                <TableCell className="text-right tabular-nums">{c.nbPreZd}</TableCell>
                <TableCell>{c.equipes.length === 0 ? <Badge variant="outline">non affectée</Badge> : c.equipes.map((e) => <Badge key={e} variant="secondary" className="me-1">{e}</Badge>)}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
    </>
  );
}
