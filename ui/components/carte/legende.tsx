import { CLASSES_TAUX, COULEURS_CLASSE, COULEURS_SITUATION, COULEURS_TYPE, COULEUR_BATI_INITIAL, COULEUR_SANS_PRE_ZD, LIBELLES_SITUATION, LIBELLES_TYPE } from "./couleurs";
import type { Repartition } from "@/lib/types";
import type { SituationCarte } from "@/lib/types";

export function LegendeSituation() {
  return <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground" aria-label="Légende">
    {(Object.keys(COULEURS_SITUATION) as SituationCarte[]).map((s) => <span key={s} className="inline-flex items-center gap-1.5">
      <span className="inline-block size-3 rounded-sm" style={{ background: COULEURS_SITUATION[s] }} />{LIBELLES_SITUATION[s]}</span>)}
  </div>;
}

export function LegendeTypes() {
  return <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground" aria-label="Légende des concessions">
    {[1, 2, 3, 4].map((t) => <span key={t} className="inline-flex items-center gap-1.5">
      <span className="inline-block size-3 rounded-full" style={{ background: COULEURS_TYPE[t] }} />{LIBELLES_TYPE[t]}</span>)}
  </div>;
}

/** Légende de la carte de pré-ZD : classes présentes (forme du bâtiment ou type d'unité) et bâtiments initiaux du bureau. */
export function LegendeClasses({ lignes, batisInitiaux }: { lignes: Repartition[]; batisInitiaux?: number }) {
  return <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground" aria-label="Légende des points">
    {lignes.map((l) => <span key={l.cle} className="inline-flex items-center gap-1.5">
      <span className="inline-block size-3 rounded-full border border-white shadow-[0_0_0_1px_rgba(0,0,0,.25)]" style={{ background: COULEURS_CLASSE[l.cle] ?? COULEURS_CLASSE.T0 }} />{l.libelle} ({l.nombre})</span>)}
    {!!batisInitiaux && <span className="inline-flex items-center gap-1.5">
      <span className="inline-block size-2.5 rounded-full" style={{ background: COULEUR_BATI_INITIAL.fond, border: `1.5px solid ${COULEUR_BATI_INITIAL.bord}` }} />Bâtiment initial (détecté au bureau) ({batisInitiaux})</span>}
  </div>;
}

export function PastilleSituation({ situation }: { situation: SituationCarte }) {
  return <span className="inline-flex items-center gap-1.5 text-sm"><span className="inline-block size-2.5 rounded-sm" style={{ background: COULEURS_SITUATION[situation] }} />{LIBELLES_SITUATION[situation]}</span>;
}

/** Légende de la choroplèthe (sprint G8). */
export function LegendeTaux({ titre }: { titre: string }) {
  return <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground" aria-label={`Légende : ${titre}`}>
    <span className="font-medium text-foreground">{titre}</span>
    {CLASSES_TAUX.map((c) => <span key={c.min} className="inline-flex items-center gap-1.5"><span className="inline-block size-3 rounded-sm" style={{ background: c.couleur }} />{c.libelle}</span>)}
    <span className="inline-flex items-center gap-1.5"><span className="inline-block size-3 rounded-sm" style={{ background: COULEUR_SANS_PRE_ZD }} />Découpage non chargé</span>
  </div>;
}
