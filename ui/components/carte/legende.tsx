import { COULEURS_SITUATION, COULEURS_TYPE, LIBELLES_SITUATION, LIBELLES_TYPE } from "./couleurs";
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

export function PastilleSituation({ situation }: { situation: SituationCarte }) {
  return <span className="inline-flex items-center gap-1.5 text-sm"><span className="inline-block size-2.5 rounded-sm" style={{ background: COULEURS_SITUATION[situation] }} />{LIBELLES_SITUATION[situation]}</span>;
}
