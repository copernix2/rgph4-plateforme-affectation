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
  const [region, setRegion] = useState("");
  const [district, setDistrict] = useState("");
  const [commune, setCommune] = useState("");
  const [texte, setTexte] = useState("");
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const params = { commune: commune || undefined, district: district || undefined, region: region || undefined };
  const q = useQuery({ queryKey: ["zd-validees", params], queryFn: () => api.zdValidees(params) });
  const cv = useQuery({ queryKey: ["communes-validees", { district, region }], queryFn: () => api.communesValidees({ district: district || undefined, region: region || undefined }) });
  const t = q.data;
  const regions = Array.from(new Map((communes.data ?? []).filter((c) => c.regionCode).map((c) => [c.regionCode as string, c.regionNom ?? c.regionCode as string])).entries()).sort((a, b) => a[1].localeCompare(b[1]));
  const districts = Array.from(new Map((communes.data ?? []).filter((c) => !region || c.regionCode === region).map((c) => [c.districtCode, c.districtNom ?? c.districtCode])).entries()).sort((a, b) => a[1].localeCompare(b[1]));
  const choixCommunes = (communes.data ?? []).filter((c) => (!district || c.districtCode === district) && (!region || c.regionCode === region));
  const lignes = (t?.lignes ?? []).filter((l) => !texte || `${l.codeZd} ${l.preZds.join(" ")} ${l.communeNom} ${l.equipeCode ?? ""} ${l.ilots.join(" ")}`.toLowerCase().includes(texte.toLowerCase()));
  const suffixe = commune ? `_${commune}` : district ? `_${district}` : region ? `_${region}` : "";
  const exporter = (format: "geojson" | "zip" | "csv") => telechargerDepuisApi(api.urlExportZd(format, params), format === "csv" ? `correspondance_zd${suffixe}.csv` : format === "zip" ? `zd_validees${suffixe}_shp.zip` : `zd_validees${suffixe}.geojson`).catch((e) => toast.error(messageErreur(e)));
  const dossier = (code: string) => telechargerDepuisApi(api.urlDossierCommune(code), `decoupage_${code}.zip`).catch((e) => toast.error(messageErreur(e)));
  const communesValidees = (cv.data ?? []).filter((c) => !commune || c.code === commune);
  return (
    <>
      <EnTete titre="ZD validées" description="Les zones de dénombrement issues des découpages validés : chaque ZD réunit les îlots que le chef d'équipe lui a attribués. Exports par commune, district ou région pour le labo SIG (GeoJSON, shapefile) et table de correspondance pré-ZD → ZD → îlots ; chaque commune validée se télécharge en un dossier complet. La limite de chaque ZD est aussi redescendue vers les tablettes (lim/zd_…)."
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
      <Card><CardContent className="space-y-3">
        <div>
          <h2 className="text-base font-semibold">Communes au découpage validé</h2>
          <p className="text-sm text-muted-foreground">Un dossier par commune : GeoJSON et shapefile des ZD, table de correspondance, îlots avec leur ZD, pour le labo SIG.</p>
        </div>
        {cv.error ? <Erreur erreur={cv.error} /> : !cv.data ? <Chargement /> : communesValidees.length === 0 ? <Vide>Aucune commune validée pour ce périmètre.</Vide> : (
          <div className="overflow-x-auto"><Table>
            <TableHeader><TableRow><TableHead>Commune</TableHead><TableHead>District</TableHead><TableHead>Région</TableHead><TableHead>Équipe</TableHead><TableHead className="text-right">ZD</TableHead><TableHead className="text-right">Pré-ZD</TableHead><TableHead className="text-right">Îlots</TableHead><TableHead className="text-right">Ménages</TableHead><TableHead>Validé</TableHead><TableHead></TableHead></TableRow></TableHeader>
            <TableBody>{communesValidees.map((c) => (
              <TableRow key={c.code}>
                <TableCell className="font-medium">{c.nom} <span className="text-muted-foreground">({c.code})</span></TableCell>
                <TableCell>{c.districtNom ?? "—"}</TableCell>
                <TableCell>{c.regionNom ?? "—"}</TableCell>
                <TableCell>{c.equipeCode || "—"}</TableCell>
                <TableCell className="text-right tabular-nums">{c.zd}{c.sansGeometrie ? <Badge variant="outline" className="ml-2 border-orange-300 text-orange-800">{c.sansGeometrie} sans géométrie</Badge> : null}</TableCell>
                <TableCell className="text-right tabular-nums">{c.preZd}</TableCell>
                <TableCell className="text-right tabular-nums">{c.ilots}</TableCell>
                <TableCell className="text-right tabular-nums">{nombre(c.menages)}</TableCell>
                <TableCell className="whitespace-nowrap text-muted-foreground">v{c.version} · {c.validePar} · {dateHeure(c.valideLe)}</TableCell>
                <TableCell><Button variant="outline" size="sm" onClick={() => dossier(c.code)} aria-label={`Télécharger le dossier de la commune ${c.code}`}><Download className="size-4" />Dossier (zip)</Button></TableCell>
              </TableRow>))}
            </TableBody></Table></div>)}
      </CardContent></Card>
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap gap-2">
          {regions.length > 1 && <Choix value={region} onChange={(v) => { setRegion(v); setDistrict(""); setCommune(""); }} aria-label="Filtrer par région"><option value="">Toutes les régions</option>{regions.map(([c, n]) => <option key={c} value={c}>{n}</option>)}</Choix>}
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
