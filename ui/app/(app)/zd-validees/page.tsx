"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Chargement, Choix, EnTete, Erreur, TONS, Tuile, Vide, dateHeure, nombre, telechargerDepuisApi } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";

export default function PageZdValidees() {
  const [district, setDistrict] = useState("");
  const [commune, setCommune] = useState("");
  const [texte, setTexte] = useState("");
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const q = useQuery({ queryKey: ["zd-validees", { commune, district }], queryFn: () => api.zdValidees({ commune: commune || undefined, district: district || undefined }) });
  const t = q.data;
  const districts = Array.from(new Map((communes.data ?? []).map((c) => [c.districtCode, c.districtNom ?? c.districtCode])).entries()).sort((a, b) => a[1].localeCompare(b[1]));
  const choixCommunes = (communes.data ?? []).filter((c) => !district || c.districtCode === district);
  const lignes = (t?.lignes ?? []).filter((l) => !texte || `${l.codeZd} ${l.preZds.join(" ")} ${l.communeNom} ${l.equipeCode ?? ""} ${l.ilots.join(" ")}`.toLowerCase().includes(texte.toLowerCase()));
  const params = { commune: commune || undefined, district: district || undefined };
  const suffixe = commune ? `_${commune}` : district ? `_${district}` : "";
  const exporter = (format: "geojson" | "zip" | "csv") => telechargerDepuisApi(api.urlExportZd(format, params), format === "csv" ? `correspondance_zd${suffixe}.csv` : format === "zip" ? `zd_validees${suffixe}_shp.zip` : `zd_validees${suffixe}.geojson`).catch((e) => toast.error(messageErreur(e)));
  return (
    <>
      <EnTete titre="ZD validées" description="Les zones de dénombrement issues des découpages validés : chaque ZD réunit les îlots que le chef d'équipe lui a attribués. Exports pour le labo SIG (GeoJSON, shapefile) et table de correspondance pré-ZD → ZD → îlots ; la limite de chaque ZD est aussi redescendue vers les tablettes (lim/zd_…)."
        actions={<>
          <Button variant="outline" size="sm" disabled={!t?.zd} onClick={() => exporter("geojson")}><Download className="size-4" />GeoJSON</Button>
          <Button variant="outline" size="sm" disabled={!t?.zd} onClick={() => exporter("zip")}><Download className="size-4" />Shapefile (zip)</Button>
          <Button variant="outline" size="sm" disabled={!t?.zd} onClick={() => exporter("csv")}><Download className="size-4" />Correspondance (CSV)</Button>
        </>} />
      {t && <Card className="py-0"><CardContent className="grid grid-cols-2 divide-x p-0 md:grid-cols-6">
        <Tuile titre="ZD validées" valeur={t.zd} />
        <Tuile titre="Pré-ZD découpées" valeur={t.preZd} />
        <Tuile titre="Communes" valeur={t.communes} />
        <Tuile titre="Ménages (déclarés)" valeur={nombre(t.menages)} />
        <Tuile titre="Population (déclarée)" valeur={nombre(t.population)} />
        <Tuile titre="Sans géométrie" valeur={t.sansGeometrie} ton={t.sansGeometrie ? TONS.alerte : undefined} detail="limites d'îlots non importées" />
      </CardContent></Card>}
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap gap-2">
          {districts.length > 1 && <Choix value={district} onChange={(v) => { setDistrict(v); setCommune(""); }} aria-label="Filtrer par district"><option value="">Tous les districts</option>{districts.map(([c, n]) => <option key={c} value={c}>{n}</option>)}</Choix>}
          <Choix value={commune} onChange={setCommune} aria-label="Filtrer par commune"><option value="">Toutes les communes</option>{choixCommunes.map((c) => <option key={c.code} value={c.code}>{c.code} · {c.nom}</option>)}</Choix>
          <Input placeholder="Code ZD, pré-ZD, commune, équipe, îlot" value={texte} onChange={(e) => setTexte(e.target.value)} className="max-w-sm" aria-label="Filtrer les ZD" />
        </div>
        {q.error ? <Erreur erreur={q.error} /> : !t ? <Chargement /> : lignes.length === 0 ? <Vide>{t.zd === 0 ? "Aucune ZD validée pour ce périmètre : les découpages soumis par les chefs d'équipe apparaissent ici une fois validés (menu Découpages en ZD)." : "Aucune ZD pour ce filtre."}</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Code ZD</TableHead><TableHead>Pré-ZD</TableHead><TableHead>ZD</TableHead><TableHead>Commune</TableHead><TableHead>District</TableHead><TableHead>Équipe</TableHead><TableHead>Îlots</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead className="text-right">Population</TableHead><TableHead>Validé</TableHead><TableHead>Limite</TableHead></TableRow></TableHeader>
            <TableBody>{lignes.map((l) => (
              <TableRow key={l.codeZd}>
                <TableCell className="font-medium">{l.codeZd}</TableCell>
                <TableCell>{l.preZds.join(", ")}</TableCell>
                <TableCell>{l.numero}</TableCell>
                <TableCell>{l.communeNom} <span className="text-muted-foreground">({l.communeCode})</span></TableCell>
                <TableCell>{l.districtNom ?? "—"}</TableCell>
                <TableCell>{l.equipeCode ?? "—"}</TableCell>
                <TableCell className="max-w-xs truncate" title={l.ilots.join(", ")}>{l.ilots.length} : {l.ilots.join(", ")}</TableCell>
                <TableCell className="text-right tabular-nums">{nombre(l.menages)}</TableCell>
                <TableCell className="text-right tabular-nums">{nombre(l.population)}</TableCell>
                <TableCell className="whitespace-nowrap text-muted-foreground">v{l.version} · {l.validePar} · {dateHeure(l.valideLe)}</TableCell>
                <TableCell>{l.geometrie ? <Badge variant="secondary">zd_ publiée</Badge> : <Badge variant="outline" className="border-orange-300 text-orange-800">sans géométrie</Badge>}</TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
    </>
  );
}
