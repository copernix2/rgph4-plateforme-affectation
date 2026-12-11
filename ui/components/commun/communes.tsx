"use client";

import { Badge } from "@/components/ui/badge";
import { Choix, TONS } from "@/components/commun/commun";
import type { Commune, District, EtatControle, Feu, PreparationCommune, Region } from "@/lib/types";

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
export type FiltreCommunes = { region: string; district: string; intrants: "" | "complets" | "incomplets"; preZd: "" | "avec" | "sans"; carte: "" | "avec" | "sans" };
export const FILTRE_VIDE: FiltreCommunes = { region: "", district: "", intrants: "", preZd: "", carte: "" };

export function filtrerCommune(c: Commune, f: FiltreCommunes) {
  return (!f.region || c.regionCode === f.region) && (!f.district || c.districtCode === f.district)
    && (!f.intrants || (f.intrants === "complets" ? c.intrantsComplets : !c.intrantsComplets))
    && (!f.preZd || (f.preZd === "avec" ? c.nbPreZd > 0 : c.nbPreZd === 0))
    && (!f.carte || (f.carte === "avec" ? c.carteCommune : !c.carteCommune));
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
      <Choix value={valeur.carte} onChange={(v) => onChange({ ...valeur, carte: v as FiltreCommunes["carte"] })} aria-label="Carte de la commune">
        <option value="">Carte : toutes</option><option value="sans">Carte map_xxxxx absente</option><option value="avec">Carte présente</option></Choix>
    </div>
  );
}

/** Badge des intrants cartographiques d'une commune : sa carte map_ccccc.mbtiles, puis carte, limite et îlots de chaque pré-ZD. */
export function IntrantsCommune({ c }: { c: Commune }) {
  return <span className="inline-flex flex-wrap gap-1"><IntrantsPreZd c={c} />{!c.carteCommune && <CarteAbsente c={c} />}</span>;
}

/** La carte de la commune manque dans CSWeb : l'affectation reste possible, mais la tablette n'aura pas le fond communal. */
export function CarteAbsente({ c }: { c: Commune }) {
  return <Badge variant="outline" style={{ color: TONS.critique, borderColor: TONS.critique }} title={`Fichier map/map_${c.code}.mbtiles absent de CSWeb (à déposer dans Paquets de cartes)`}>Carte map_{c.code} absente</Badge>;
}

function IntrantsPreZd({ c }: { c: Commune }) {
  if (c.nbPreZd === 0) return <Badge variant="outline" style={{ color: TONS.neutre, borderColor: TONS.neutre }}>Sans pré-ZD</Badge>;
  if (c.intrantsComplets) return <Badge variant="outline" style={{ color: TONS.ok, borderColor: TONS.ok }}>Intrants complets</Badge>;
  if (c.preZdIntrantsComplets >= c.nbPreZd) return <Badge variant="outline" style={{ color: TONS.alerte, borderColor: TONS.alerte }}>Pré-ZD complètes</Badge>;
  return <Badge variant="outline" style={{ color: TONS.alerte, borderColor: TONS.alerte }}>Intrants {c.preZdIntrantsComplets} / {c.nbPreZd}</Badge>;
}

export const FEU: Record<Feu, { ton: string; libelle: string }> = {
  VERT: { ton: TONS.ok, libelle: "Prête pour le terrain" }, ORANGE: { ton: TONS.alerte, libelle: "Prête avec réserves" }, ROUGE: { ton: TONS.critique, libelle: "Pas prête" },
};

/** Feu « prêt pour le terrain » d'une commune, avec le nombre de manques et de réserves. */
export function FeuPreparation({ p, court }: { p?: PreparationCommune; court?: boolean }) {
  if (!p) return <span className="text-muted-foreground">—</span>;
  const f = FEU[p.feu];
  const detail = [p.nbManques ? `${p.nbManques} manque${p.nbManques > 1 ? "s" : ""}` : "", p.nbReserves ? `${p.nbReserves} réserve${p.nbReserves > 1 ? "s" : ""}` : ""].filter(Boolean).join(", ");
  const titre = p.controles.filter((c) => c.etat !== "OK").map((c) => `${c.etat === "MANQUE" ? "✗" : "!"} ${c.libelle} : ${c.detail ?? ""}`).join("\n") || "Tous les prérequis sont en place";
  return <span className="inline-flex items-center gap-1.5 whitespace-nowrap" title={titre} aria-label={`${f.libelle}${detail ? ", " + detail : ""}`}>
    <i className="inline-block size-2.5 rounded-full" style={{ background: f.ton }} aria-hidden />{court ? null : <span className="text-xs" style={{ color: f.ton }}>{f.libelle}{detail ? ` · ${detail}` : ""}</span>}</span>;
}

const ETAT: Record<EtatControle, { signe: string; ton: string }> = { OK: { signe: "✓", ton: TONS.ok }, ATTENTION: { signe: "!", ton: TONS.alerte }, MANQUE: { signe: "✗", ton: TONS.critique } };

/** Liste des prérequis d'une commune, à l'image d'une liste de contrôle avant le départ des équipes. */
export function ListeControles({ p }: { p: PreparationCommune }) {
  return <ul className="divide-y text-sm" aria-label="Prérequis avant le terrain">
    {p.controles.map((c) => <li key={c.cle} className="flex gap-3 py-2">
      <span className="mt-0.5 inline-flex size-5 shrink-0 items-center justify-center rounded-full text-xs font-bold text-white" style={{ background: ETAT[c.etat].ton }} aria-label={c.etat}>{ETAT[c.etat].signe}</span>
      <div className="min-w-0"><div className="font-medium">{c.libelle}</div>
        {c.detail && <div className="text-xs text-muted-foreground">{c.detail}</div>}
        {c.elements.length > 0 && <div className="mt-1 flex flex-wrap gap-1">{c.elements.slice(0, 12).map((e) => <Badge key={e} variant="outline" className="font-mono text-[11px]">{e}</Badge>)}{c.elements.length > 12 && <span className="text-xs text-muted-foreground">+{c.elements.length - 12}</span>}</div>}
      </div></li>)}
  </ul>;
}
