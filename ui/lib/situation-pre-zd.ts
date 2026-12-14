import type { PreZd } from "@/lib/types";

/** Situation d'une pré-ZD au regard des données disponibles pour la tablette (même règle que IntrantsPreZd côté API). */
export type NiveauSituation = "complete" | "partielle" | "vide";

export interface SituationPreZd {
  niveau: NiveauSituation;
  /** Ce qui est présent, dans l'ordre carte, limite, îlots, limites d'îlots. */
  presents: string[];
  /** Ce qui manque encore, dans le même ordre. */
  manques: string[];
}

export const COULEURS_SITUATION: Record<NiveauSituation, { couleur: string; fond: string; libelle: string }> = {
  complete: { couleur: "#1E5E42", fond: "#E6F3EC", libelle: "Données complètes" },
  partielle: { couleur: "#D97706", fond: "#FDF3E3", libelle: "Données partielles" },
  vide: { couleur: "#C81E1E", fond: "#FBE9E9", libelle: "Aucune donnée" },
};

export function situationPreZd(p: Pick<PreZd, "carte" | "avecLimite" | "nbIlots" | "nbIlotsAvecGeojson">): SituationPreZd {
  const presents: string[] = [];
  const manques: string[] = [];
  (p.carte ? presents : manques).push("carte");
  (p.avecLimite ? presents : manques).push("limite");
  (p.nbIlots > 0 ? presents : manques).push("îlots");
  if (p.nbIlots > 0) (p.nbIlotsAvecGeojson >= p.nbIlots ? presents : manques).push(p.nbIlotsAvecGeojson < p.nbIlots && p.nbIlotsAvecGeojson > 0 ? `limites d'îlots (${p.nbIlotsAvecGeojson}/${p.nbIlots})` : "limites d'îlots");
  const niveau: NiveauSituation = manques.length === 0 ? "complete" : presents.length === 0 ? "vide" : "partielle";
  return { niveau, presents, manques };
}
