import { readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { accueil } from "@/lib/auth";
import { RUBRIQUES, lienDuChemin, menuPour, rolesAutorises } from "@/lib/navigation";
import type { Role } from "@/lib/types";

const ROLES: Role[] = ["ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL", "GEOMATICIEN", "CONTROLEUR", "CHEF_EQUIPE", "AGENT"];
const SUP: Role[] = ["ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL"];
const CEN: Role[] = ["ADMIN", "SUPERVISEUR_NATIONAL"];

/** Droits par page avant la réorganisation du menu : regrouper les liens ne doit en changer aucun. */
const DROITS_ATTENDUS: Record<string, Role[]> = {
  "/tableau-de-bord": SUP,
  "/carte": [...SUP, "CONTROLEUR", "GEOMATICIEN"],
  "/communes": [...SUP, "CONTROLEUR", "GEOMATICIEN"],
  "/equipes": [...SUP, "CONTROLEUR"],
  "/controles": [...SUP, "CONTROLEUR"],
  "/signalements": [...SUP, "CONTROLEUR", "GEOMATICIEN", "CHEF_EQUIPE", "AGENT"],
  "/appareils": [...SUP, "CONTROLEUR"],
  "/materiel": [...SUP, "CONTROLEUR"],
  "/alertes": CEN,
  "/exports": SUP,
  "/rapports": ["ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL"],
  "/affectation": CEN,
  "/pre-zd": [...SUP, "CONTROLEUR", "GEOMATICIEN"],
  "/mon-equipe": ["CHEF_EQUIPE"],
  "/mes-ilots": ["AGENT"],
  "/paquets": [...SUP, "CONTROLEUR", "GEOMATICIEN"],
  "/decoupages": [...SUP, "CONTROLEUR", "CHEF_EQUIPE"],
  "/zd-validees": [...SUP, "CONTROLEUR", "GEOMATICIEN"],
  "/utilisateurs": CEN,
  "/referentiel": ["ADMIN", "GEOMATICIEN"],
  "/journal": CEN,
  "/code-tablette": ROLES,
};

/** Pages de premier niveau de app/(app), hors pages ouvertes à tous (profil). */
function pagesDeLApplication(): string[] {
  const racine = join(__dirname, "..", "app", "(app)");
  return readdirSync(racine).filter((d) => statSync(join(racine, d)).isDirectory() && d !== "profil").map((d) => "/" + d);
}

describe("plan du menu", () => {
  it("garde exactement les droits de chaque page", () => {
    const actuels = Object.fromEntries(RUBRIQUES.flatMap((r) => r.liens).map((l) => [l.href, [...l.roles].sort()]));
    const attendus = Object.fromEntries(Object.entries(DROITS_ATTENDUS).map(([h, r]) => [h, [...r].sort()]));
    expect(actuels).toEqual(attendus);
  });

  it("couvre chaque page de l'application une seule fois", () => {
    const liens = RUBRIQUES.flatMap((r) => r.liens.map((l) => l.href));
    expect(new Set(liens).size).toBe(liens.length);
    expect([...liens].sort()).toEqual(pagesDeLApplication().sort());
  });

  it("applique les droits d'une page à ses sous-pages", () => {
    expect(rolesAutorises("/equipes/import")).toEqual(rolesAutorises("/equipes"));
    expect(rolesAutorises("/carte/pre-zd/1234567")).toEqual(rolesAutorises("/carte"));
    expect(lienDuChemin("/communes/10101")?.href).toBe("/communes");
    expect(rolesAutorises("/profil")).toBeNull();
  });

  it.each(ROLES)("donne au profil %s un menu sans rubrique vide qui mène à sa page d'accueil", (role) => {
    const menu = menuPour(role);
    expect(menu.every((r) => r.liens.length > 0)).toBe(true);
    expect(menu.flatMap((r) => r.liens).some((l) => l.href === lienDuChemin(accueil(role))?.href)).toBe(true);
  });

  it("met le travail du chef et de l'agent en tête de leur menu", () => {
    expect(menuPour("AGENT").map((r) => r.titre)).toEqual(["Mon travail", "Terrain et logistique"]);
    expect(menuPour("CHEF_EQUIPE").map((r) => r.titre)).toEqual(["Mon travail", "Contrôle qualité", "Terrain et logistique"]);
  });
});
