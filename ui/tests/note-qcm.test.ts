import { describe, expect, it } from "vitest";
import { parNoteQcm } from "@/components/commun/equipes";
import type { AgentTerrain } from "@/lib/types";

const a = (nom: string, pourcentageQcm?: number) => ({ id: nom.length, nom, disponible: true, pourcentageQcm }) as AgentTerrain;

describe("ordre du vivier par note QCM (17/12/2026)", () => {
  it("met la meilleure note d'abord, départage par nom, et les personnes sans note à la fin", () => {
    const l = [a("RABE"), a("RAKOTO", 60), a("RASOA", 90), a("ANDRY", 60), a("ZO", 0)].sort(parNoteQcm);
    expect(l.map((x) => x.nom)).toEqual(["RASOA", "ANDRY", "RAKOTO", "ZO", "RABE"]);
  });
});
