import type { SituationCarte } from "@/lib/types";

/**
 * Couleurs de situation, communes à la carte, à la liste et à la légende. Six teintes franchement différentes
 * (gris clair, violet, turquoise, bleu, orange, vert) pour rester lisibles côte à côte et en petit (remarque d'Oumar, 05/12/2026 ;
 * teinte « partiellement affectée » demandée le 06/12/2026).
 */
export const COULEURS_SITUATION: Record<SituationCarte, string> = {
  SANS_DECOUPAGE: "#E5E7EB", NON_AFFECTEE: "#A78BDA", PARTIELLE: "#22B8CF", AFFECTEE: "#2F6FD6", EN_COURS: "#F28C28", TERMINEE: "#2E9E5B",
};
export const LIBELLES_SITUATION: Record<SituationCarte, string> = {
  SANS_DECOUPAGE: "Découpage non chargé", NON_AFFECTEE: "Non affectée", PARTIELLE: "Partiellement affectée", AFFECTEE: "Affectée en entier, sans données", EN_COURS: "En cours", TERMINEE: "Terminée",
};
/** Couleurs par type d'unité de dénombrement (P_00 du dictionnaire CARTO2027). */
export const COULEURS_TYPE: Record<number, string> = { 1: "#1F4E79", 2: "#6D28D9", 3: "#B4541A", 4: "#9B2C2C" };
export const LIBELLES_TYPE: Record<number, string> = { 1: "Bâtiment", 2: "Infrastructure hors structure", 3: "Site sans-abri", 4: "Point à supprimer" };
/**
 * Couleurs des unités relevées par classe (clé servie par l'API, ClasseUnite) : bâtiments suivant leur forme extérieure (Q01A),
 * autres unités suivant leur type (P00). Teintes franchement distinctes et lisibles sur l'imagerie (demande d'Oumar, 10/12/2026).
 */
export const COULEURS_CLASSE: Record<string, string> = {
  B1: "#E69F00", B2: "#0072B2", B3: "#009E73", B4: "#56B4E9", B5: "#F0E442", B0: "#9CA3AF",
  T2: "#7C3AED", T3: "#8B4513", T4: "#D7263D", T5: "#4B5563", T0: "#374151",
};
/** Bâtiments initiaux (bâtis détectés au bureau) : point blanc cerclé de gris foncé, comme le marqueur « à dénombrer » de la tablette. */
export const COULEUR_BATI_INITIAL = { fond: "#FFFFFF", bord: "#1F2937" };
export const COULEURS_ILOT: Record<string, string> = { A_FAIRE: "#E5E7EB", EN_COURS: "#F9C74F", TERMINE: "#57C785" };

/** Coloration des unités : situation (catégories) ou choroplèthe sur un taux (sprint G8). */
export type ColorationCarte = "situation" | "donnees" | "ilots";
export const LIBELLES_COLORATION: Record<ColorationCarte, string> = { situation: "Situation", donnees: "Pré-ZD avec données reçues (%)", ilots: "Îlots terminés (%)" };
/** Classes de la choroplèthe (bornes basses, en %) ; la première vaut pour « aucune donnée ». */
export const CLASSES_TAUX: { min: number; libelle: string; couleur: string }[] = [
  { min: 0, libelle: "0 %", couleur: "#E5E7EB" },
  { min: 0.001, libelle: "1 à 24 %", couleur: "#C7DDF2" },
  { min: 25, libelle: "25 à 49 %", couleur: "#86B5E0" },
  { min: 50, libelle: "50 à 74 %", couleur: "#3F7FBF" },
  { min: 75, libelle: "75 à 99 %", couleur: "#1F4E79" },
  { min: 100, libelle: "100 %", couleur: "#0B2A4A" },
];
export const COULEUR_SANS_PRE_ZD = "#D1D5DB";
/** Classe (indice dans CLASSES_TAUX) d'un taux ; -1 sans pré-ZD chargée. */
export function classeTaux(taux: number, nbPreZd: number): number {
  if (!nbPreZd) return -1;
  let i = 0;
  for (let k = 0; k < CLASSES_TAUX.length; k++) if (taux >= CLASSES_TAUX[k].min) i = k;
  return i;
}
export function couleurTaux(taux: number, nbPreZd: number): string {
  const i = classeTaux(taux, nbPreZd);
  return i < 0 ? COULEUR_SANS_PRE_ZD : CLASSES_TAUX[i].couleur;
}
/** Expression MapLibre équivalente à couleurTaux pour la propriété choisie. */
export function expressionColoration(mode: ColorationCarte): unknown[] {
  if (mode === "situation") return ["match", ["get", "situation"],
    ...(Object.keys(COULEURS_SITUATION) as SituationCarte[]).flatMap((s) => [s, COULEURS_SITUATION[s]]), COULEURS_SITUATION.SANS_DECOUPAGE];
  const prop = mode === "donnees" ? "tauxDonnees" : "tauxAvancement";
  const marches = CLASSES_TAUX.slice(1).flatMap((c) => [c.min, c.couleur]);
  return ["case", ["==", ["coalesce", ["get", "nbPreZd"], 0], 0], COULEUR_SANS_PRE_ZD, ["step", ["coalesce", ["get", prop], 0], CLASSES_TAUX[0].couleur, ...marches]];
}
