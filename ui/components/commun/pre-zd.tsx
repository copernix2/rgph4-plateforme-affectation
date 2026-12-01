"use client";

import { Badge } from "@/components/ui/badge";
import { TONS } from "@/components/commun/commun";
import type { PreZd } from "@/lib/types";

/** Problèmes d'une pré-ZD à faire ressortir (badges). */
export function problemes(p: PreZd) {
  const l: { texte: string; grave: boolean }[] = [];
  if (p.equipeId && !p.carte) l.push({ texte: "sans carte", grave: true });
  if (!p.limite) l.push({ texte: "sans limite GeoJSON", grave: !!p.equipeId });
  if (p.nbIlots === 0) l.push({ texte: "aucun îlot", grave: !!p.equipeId });
  else if (p.nbIlotsAvecGeojson < p.nbIlots) l.push({ texte: `${p.nbIlots - p.nbIlotsAvecGeojson} îlot(s) sans GeoJSON`, grave: false });
  if (p.statut === "EN_COURS" && p.nbIlotsAffectes === 0) l.push({ texte: "aucun îlot confié", grave: false });
  return l;
}

export function BadgesProblemes({ p }: { p: PreZd }) {
  const l = problemes(p);
  if (!l.length) return <Badge style={{ background: TONS.ok }}>complète</Badge>;
  return <div className="flex flex-wrap gap-1">{l.map((x) => <Badge key={x.texte} variant="outline" style={x.grave ? { color: TONS.critique, borderColor: TONS.critique } : { color: TONS.alerte, borderColor: TONS.alerte }}>{x.texte}</Badge>)}</div>;
}

