"use client";

import { Badge } from "@/components/ui/badge";
import { TONS } from "@/components/commun/commun";
import type { Commune } from "@/lib/types";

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
