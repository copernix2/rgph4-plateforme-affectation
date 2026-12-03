"use client";

import { Badge } from "@/components/ui/badge";
import { Choix, TONS } from "@/components/commun/commun";
import type { Commune, District, Region } from "@/lib/types";

/** Badge de situation d'affectation d'une commune. */
export function SituationCommune({ c }: { c: Commune }) {
  if (c.situation === "NON_AFFECTEE") return <Badge variant="outline" style={{ color: TONS.critique, borderColor: TONS.critique }}>Non affectée</Badge>;
  if (c.situation === "PARTIELLE") return <Badge variant="outline" style={{ color: TONS.alerte, borderColor: TONS.alerte }}>Partielle · {c.preZdAffectees} / {c.nbPreZd} pré-ZD</Badge>;
  return <Badge style={{ background: TONS.ok }}>Affectée · {c.nbPreZd} pré-ZD</Badge>;
}

/** Écran ouvert au clic : le détail si la commune est (au moins en partie) affectée, sinon directement l'affectation. */
export function cibleCommune(c: Commune, central: boolean) {
  return central && c.situation === "NON_AFFECTEE" ? `/affectation?commune=${c.code}` : `/communes/${c.code}`;
}

/** Filtres de communes : intrants cartographiques, présence de pré-ZD, et territoire selon le niveau (national : région et district ; régional : district). */
export type FiltreCommunes = { region: string; district: string; intrants: "" | "complets" | "incomplets"; preZd: "" | "avec" | "sans" };
export const FILTRE_VIDE: FiltreCommunes = { region: "", district: "", intrants: "", preZd: "" };

export function filtrerCommune(c: Commune, f: FiltreCommunes) {
  return (!f.region || c.regionCode === f.region) && (!f.district || c.districtCode === f.district)
    && (!f.intrants || (f.intrants === "complets" ? c.intrantsComplets : !c.intrantsComplets))
    && (!f.preZd || (f.preZd === "avec" ? c.nbPreZd > 0 : c.nbPreZd === 0));
}

export function FiltresCommunes({ valeur, onChange, communes, regions, districts, niveau }: {
  valeur: FiltreCommunes; onChange: (f: FiltreCommunes) => void; communes: Commune[];
  regions?: Region[]; districts?: District[]; niveau: "national" | "regional" | "local";
}) {
  // seules les régions et districts présents dans la liste sont proposés
  const codesRegions = new Set(communes.map((c) => c.regionCode)), codesDistricts = new Set(communes.map((c) => c.districtCode));
  return (
    <div className="flex flex-wrap gap-2">
      {niveau === "national" && <Choix value={valeur.region} onChange={(v) => onChange({ ...valeur, region: v, district: "" })} aria-label="Région">
        <option value="">Toutes les régions</option>{regions?.filter((r) => codesRegions.has(r.code)).map((r) => <option key={r.code} value={r.code}>{r.nom}</option>)}</Choix>}
      {niveau !== "local" && <Choix value={valeur.district} onChange={(v) => onChange({ ...valeur, district: v })} aria-label="District">
        <option value="">Tous les districts</option>{districts?.filter((d) => codesDistricts.has(d.code) && (!valeur.region || d.regionCode === valeur.region)).map((d) => <option key={d.code} value={d.code}>{d.nom}</option>)}</Choix>}
      <Choix value={valeur.intrants} onChange={(v) => onChange({ ...valeur, intrants: v as FiltreCommunes["intrants"] })} aria-label="Intrants cartographiques">
        <option value="">Intrants : tous</option><option value="complets">Intrants complets</option><option value="incomplets">Intrants incomplets</option></Choix>
      <Choix value={valeur.preZd} onChange={(v) => onChange({ ...valeur, preZd: v as FiltreCommunes["preZd"] })} aria-label="Pré-ZD">
        <option value="">Pré-ZD : toutes</option><option value="avec">Avec pré-ZD</option><option value="sans">Sans pré-ZD</option></Choix>
    </div>
  );
}

/** Badge des intrants cartographiques d'une commune (carte, limite et îlots de chaque pré-ZD). */
export function IntrantsCommune({ c }: { c: Commune }) {
  if (c.nbPreZd === 0) return <Badge variant="outline" style={{ color: TONS.neutre, borderColor: TONS.neutre }}>Sans pré-ZD</Badge>;
  if (c.intrantsComplets) return <Badge variant="outline" style={{ color: TONS.ok, borderColor: TONS.ok }}>Intrants complets</Badge>;
  return <Badge variant="outline" style={{ color: TONS.alerte, borderColor: TONS.alerte }}>Intrants {c.preZdIntrantsComplets} / {c.nbPreZd}</Badge>;
}
