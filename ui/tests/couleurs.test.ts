import { describe, expect, it } from "vitest";
import { CLASSES_TAUX, COULEUR_SANS_PRE_ZD, classeTaux, couleurTaux, expressionColoration } from "@/components/carte/couleurs";

/** Choroplèthe (sprint G8) : classes et expression MapLibre cohérentes avec la légende. */
describe("choroplèthe", () => {
  it("classe les taux selon les bornes de la légende", () => {
    expect(classeTaux(0, 5)).toBe(0);
    expect(classeTaux(12.5, 5)).toBe(1);
    expect(classeTaux(25, 5)).toBe(2);
    expect(classeTaux(74.9, 5)).toBe(3);
    expect(classeTaux(99.9, 5)).toBe(4);
    expect(classeTaux(100, 5)).toBe(5);
    expect(classeTaux(50, 0)).toBe(-1);
    expect(couleurTaux(50, 0)).toBe(COULEUR_SANS_PRE_ZD);
    expect(couleurTaux(100, 3)).toBe(CLASSES_TAUX[5].couleur);
  });

  it("construit une expression step avec les mêmes bornes", () => {
    const e = expressionColoration("donnees") as unknown[];
    expect(e[0]).toBe("case");
    const step = e[3] as unknown[];
    expect(step[0]).toBe("step");
    expect(step[1]).toEqual(["coalesce", ["get", "tauxDonnees"], 0]);
    expect(step.slice(3).filter((_, i) => i % 2 === 0)).toEqual([0.001, 25, 50, 75, 100]);
    expect((expressionColoration("ilots") as unknown[][])[3][1]).toEqual(["coalesce", ["get", "tauxAvancement"], 0]);
    expect((expressionColoration("situation") as unknown[])[0]).toBe("match");
  });
});
