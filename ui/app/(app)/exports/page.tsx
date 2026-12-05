"use client";

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Chargement, Choix, EnTete, Erreur, Tuile, Vide, dateHeure, nombre, telechargerDepuisApi } from "@/components/commun/commun";
import { api } from "@/lib/api/endpoints";
import { messageErreur } from "@/lib/api/client";
import type { FiltreExportStructures } from "@/lib/types";

const SOURCES: Record<string, string> = { BREAKOUT: "breakout CSWeb (terrain)", SIG: "bâtis SIG numérisés", DEMO: "démonstration", AUCUNE: "aucune" };

export default function PageExports() {
  const [region, setRegion] = useState("");
  const [district, setDistrict] = useState("");
  const [commune, setCommune] = useState("");
  const [du, setDu] = useState("");
  const [au, setAu] = useState("");
  const regions = useQuery({ queryKey: ["regions"], queryFn: () => api.regions() });
  const districts = useQuery({ queryKey: ["districts", region], queryFn: () => api.districts(region || undefined) });
  const communes = useQuery({ queryKey: ["communes"], queryFn: () => api.communes() });
  const filtre: FiltreExportStructures = { region: region || undefined, district: district || undefined, commune: commune || undefined, du: du || undefined, au: au || undefined };
  const q = useQuery({ queryKey: ["export-structures", filtre], queryFn: () => api.syntheseExportStructures(filtre), enabled: !du || !au || du <= au });
  const t = q.data;
  const choixCommunes = (communes.data ?? []).filter((c) => (!district || c.districtCode === district) && (!region || c.regionCode === region));
  const suffixe = (commune ? `_${commune}` : district ? `_${district}` : region ? `_${region}` : "_national") + (du ? `_du_${du}` : "") + (au ? `_au_${au}` : "");
  const exporter = (format: "csv" | "geojson") => telechargerDepuisApi(api.urlExportStructures(format, filtre), `structures${suffixe}.${format}`).catch((e) => toast.error(messageErreur(e)));
  const datesInvalides = !!du && !!au && du > au;
  return (
    <>
      <EnTete titre="Export des structures" description="Structures et ménages relevés sur les tablettes, pour les analyses du BCR : export national, par région, district ou commune, avec filtre sur la date de relevé. CSV (séparateur ;) pour le tableur et GeoJSON (points) pour le SIG."
        actions={<>
          <Button variant="outline" size="sm" disabled={!t?.structures} onClick={() => exporter("csv")}><Download className="size-4" />CSV</Button>
          <Button variant="outline" size="sm" disabled={!t?.structures} onClick={() => exporter("geojson")}><Download className="size-4" />GeoJSON</Button>
        </>} />
      <Card><CardContent className="space-y-4">
        <div className="flex flex-wrap items-center gap-2">
          {(regions.data ?? []).length > 1 && <Choix value={region} onChange={(v) => { setRegion(v); setDistrict(""); setCommune(""); }} aria-label="Filtrer par région"><option value="">Toutes les régions</option>{(regions.data ?? []).map((r) => <option key={r.code} value={r.code}>{r.code} · {r.nom}</option>)}</Choix>}
          {(districts.data ?? []).length > 1 && <Choix value={district} onChange={(v) => { setDistrict(v); setCommune(""); }} aria-label="Filtrer par district"><option value="">Tous les districts</option>{(districts.data ?? []).map((d) => <option key={d.code} value={d.code}>{d.code} · {d.nom}</option>)}</Choix>}
          <Choix value={commune} onChange={setCommune} aria-label="Filtrer par commune"><option value="">Toutes les communes</option>{choixCommunes.map((c) => <option key={c.code} value={c.code}>{c.code} · {c.nom}</option>)}</Choix>
          <label className="flex items-center gap-1 text-sm">Du <Input type="date" value={du} onChange={(e) => setDu(e.target.value)} className="w-40" aria-label="Date de début du relevé" /></label>
          <label className="flex items-center gap-1 text-sm">au <Input type="date" value={au} onChange={(e) => setAu(e.target.value)} className="w-40" aria-label="Date de fin du relevé" /></label>
          {(du || au) && <Button variant="ghost" size="sm" onClick={() => { setDu(""); setAu(""); }}>Effacer les dates</Button>}
        </div>
        {datesInvalides ? <Erreur erreur={new Error("La date de fin précède la date de début.")} /> : q.error ? <Erreur erreur={q.error} /> : !t ? <Chargement /> : t.structures === 0 ? (
          <Vide>Aucune structure relevée pour ce périmètre{du || au ? " et cette période" : ""}. Les données arrivent avec la synchronisation des tablettes (base de breakout CSWeb).</Vide>
        ) : (
          <>
            <div className="grid grid-cols-2 divide-x rounded-md border md:grid-cols-5">
              <Tuile titre="Structures" valeur={nombre(t.structures)} />
              <Tuile titre="Ménages" valeur={nombre(t.menages)} />
              <Tuile titre="Personnes" valeur={nombre(t.personnes)} />
              <Tuile titre="Pré-ZD" valeur={t.preZd} detail={`${t.communes} commune${t.communes > 1 ? "s" : ""}`} />
              <Tuile titre="Relevés" valeur={t.premierReleve ? dateHeure(t.premierReleve) : "—"} detail={t.dernierReleve ? `au ${dateHeure(t.dernierReleve)}` : undefined} />
            </div>
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <span className="text-muted-foreground">Par type :</span>
              {Object.entries(t.parType).map(([k, v]) => <Badge key={k} variant="secondary">{k} : {nombre(v)}</Badge>)}
              <span className="ml-2 text-muted-foreground">Source :</span>
              {t.sources.map((s) => <Badge key={s} variant="outline">{SOURCES[s] ?? s}</Badge>)}
            </div>
            <p className="text-sm text-muted-foreground">Colonnes du CSV : région, district, commune, pré-ZD, îlot, numéro, type, coordonnées GPS et précision, forme, étages, occupation, usage, nombre de locaux, ménages, personnes, agent, chef, date de relevé, source. Le GeoJSON porte les mêmes attributs sur un point par structure.</p>
          </>
        )}
      </CardContent></Card>
    </>
  );
}
