import type { SituationCarte } from "@/lib/types";

/** Couleurs de situation, communes à la carte, à la liste et à la légende. */
export const COULEURS_SITUATION: Record<SituationCarte, string> = {
  SANS_DECOUPAGE: "#D1D5DB", NON_AFFECTEE: "#9AA5B1", AFFECTEE: "#1F4E79", EN_COURS: "#B4541A", TERMINEE: "#1E5E42",
};
export const LIBELLES_SITUATION: Record<SituationCarte, string> = {
  SANS_DECOUPAGE: "Découpage non chargé", NON_AFFECTEE: "Non affectée", AFFECTEE: "Affectée, sans données", EN_COURS: "En cours", TERMINEE: "Terminée",
};
/** Couleurs par type d'unité de dénombrement (P_00 du dictionnaire CARTO2027). */
export const COULEURS_TYPE: Record<number, string> = { 1: "#1F4E79", 2: "#6D28D9", 3: "#B4541A", 4: "#9B2C2C" };
export const LIBELLES_TYPE: Record<number, string> = { 1: "Bâtiment", 2: "Infrastructure hors structure", 3: "Site sans-abri", 4: "Point à supprimer" };
export const COULEURS_ILOT: Record<string, string> = { A_FAIRE: "#E5E7EB", EN_COURS: "#FDE68A", TERMINE: "#A7F3D0" };
