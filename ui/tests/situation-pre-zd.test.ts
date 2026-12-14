import { describe, expect, it } from "vitest";
import { COULEURS_SITUATION, situationPreZd } from "@/lib/situation-pre-zd";
import type { Carte } from "@/lib/types";

const carte: Carte = { id: 1, nomFichier: "map_11105001.mbtiles", version: 1, tailleOctets: 10, statut: "PUBLIE" };

/** Écran d'affectation : la couleur d'une pré-ZD suit les données disponibles (même règle que IntrantsPreZd côté API). */
describe("situation d'une pré-ZD", () => {
  it("est complète avec carte, limite, îlots et toutes leurs limites", () => {
    const s = situationPreZd({ carte, avecLimite: true, nbIlots: 12, nbIlotsAvecGeojson: 12 });
    expect(s.niveau).toBe("complete");
    expect(s.manques).toEqual([]);
    expect(COULEURS_SITUATION[s.niveau].libelle).toBe("Données complètes");
  });
  it("est vide sans aucune donnée", () => {
    const s = situationPreZd({ avecLimite: false, nbIlots: 0, nbIlotsAvecGeojson: 0 });
    expect(s.niveau).toBe("vide");
    expect(s.manques).toEqual(["carte", "limite", "îlots"]);
  });
  it("est partielle et nomme ce qui manque, dont les limites d'îlots incomplètes", () => {
    const s = situationPreZd({ carte, avecLimite: false, nbIlots: 10, nbIlotsAvecGeojson: 4 });
    expect(s.niveau).toBe("partielle");
    expect(s.presents).toEqual(["carte", "îlots"]);
    expect(s.manques).toEqual(["limite", "limites d'îlots (4/10)"]);
  });
});
