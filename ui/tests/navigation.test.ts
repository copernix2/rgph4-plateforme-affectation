import { readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { accueil } from "@/lib/auth";
import { RUBRIQUES, lienDuChemin, menuPour, permissionRequise, peutOuvrir } from "@/lib/navigation";
import type { Role } from "@/lib/types";

/** Permission exigée par chaque page : regrouper ou renommer les liens ne doit en changer aucune (la matrice des droits, en base, fait le reste). */
const PERMISSIONS_ATTENDUES: Record<string, string> = {
  "/tableau-de-bord": "tableau_bord.lire", "/carte": "carte.lire", "/communes": "communes.lire",
  "/referentiel": "referentiel.importer", "/paquets": "paquets.lire",
  "/equipes": "equipes.lire", "/affectation": "affectation.communes", "/pre-zd": "pre_zd.lire", "/evaluations": "evaluations.lire",
  "/decoupages": "decoupages.lire", "/controles": "controles.lire", "/zd-validees": "zd.lire",
  "/signalements": "signalements.lire", "/appareils": "appareils.lire", "/materiel": "materiel.lire", "/code-tablette": "code_tablette.lire",
  "/rapports": "rapports.lire", "/exports": "exports.structures",
  "/mon-equipe": "ilots.affecter", "/mes-ilots": "mes_ilots.lire",
  "/utilisateurs": "comptes.mot_de_passe", "/alertes": "alertes.lire", "/droits": "droits.gerer", "/journal": "journal.lire",
};

/** Permissions par défaut des rôles système (semence de Permission.java, droits du 03/12/2026), pour vérifier la forme des menus. */
const PERMISSIONS_DEMO: Record<Role, string[]> = {
  ADMIN: Object.values(PERMISSIONS_ATTENDUES).filter((p) => !["ilots.affecter", "mes_ilots.lire"].includes(p)),
  SUPERVISEUR_NATIONAL: ["tableau_bord.lire", "carte.lire", "communes.lire", "paquets.lire", "equipes.lire", "equipes.composer", "affectation.communes", "pre_zd.lire", "evaluations.lire", "decoupages.lire", "controles.lire", "zd.lire", "signalements.lire", "appareils.lire", "materiel.lire", "code_tablette.lire", "rapports.lire", "exports.structures", "comptes.mot_de_passe", "alertes.lire", "journal.lire"],
  SUPERVISEUR_REGIONAL: ["tableau_bord.lire", "carte.lire", "communes.lire", "paquets.lire", "equipes.lire", "equipes.composer", "affectation.communes", "pre_zd.lire", "evaluations.lire", "decoupages.lire", "controles.lire", "zd.lire", "signalements.lire", "appareils.lire", "materiel.lire", "code_tablette.lire", "rapports.lire", "exports.structures", "comptes.mot_de_passe"],
  SUPERVISEUR_DEPARTEMENTAL: ["tableau_bord.lire", "carte.lire", "communes.lire", "paquets.lire", "equipes.lire", "equipes.composer", "affectation.communes", "pre_zd.lire", "evaluations.lire", "decoupages.lire", "controles.lire", "zd.lire", "signalements.lire", "appareils.lire", "materiel.lire", "code_tablette.lire", "exports.structures", "comptes.mot_de_passe"],
  GEOMATICIEN: ["carte.lire", "communes.lire", "referentiel.importer", "paquets.lire", "pre_zd.lire", "zd.lire", "signalements.lire", "code_tablette.lire"],
  CONTROLEUR: ["carte.lire", "communes.lire", "paquets.lire", "equipes.lire", "pre_zd.lire", "evaluations.lire", "decoupages.lire", "controles.lire", "zd.lire", "signalements.lire", "appareils.lire", "materiel.lire", "code_tablette.lire"],
  CHEF_EQUIPE: ["ilots.affecter", "paquets.lire", "decoupages.lire", "signalements.lire", "code_tablette.lire"],
  AGENT: ["mes_ilots.lire", "signalements.lire", "code_tablette.lire"],
};
const ROLES = Object.keys(PERMISSIONS_DEMO) as Role[];

/** Pages de premier niveau de app/(app), hors pages ouvertes à tous (profil). */
function pagesDeLApplication(): string[] {
  const racine = join(__dirname, "..", "app", "(app)");
  return readdirSync(racine).filter((d) => statSync(join(racine, d)).isDirectory() && d !== "profil").map((d) => "/" + d);
}

describe("plan du menu", () => {
  it("garde exactement la permission de chaque page", () => {
    const actuelles = Object.fromEntries(RUBRIQUES.flatMap((r) => r.liens).map((l) => [l.href, l.permission]));
    expect(actuelles).toEqual(PERMISSIONS_ATTENDUES);
  });

  it("couvre chaque page de l'application une seule fois", () => {
    const liens = RUBRIQUES.flatMap((r) => r.liens.map((l) => l.href));
    expect(new Set(liens).size).toBe(liens.length);
    expect([...liens].sort()).toEqual(pagesDeLApplication().sort());
  });

  it("applique la permission d'une page à ses sous-pages", () => {
    expect(permissionRequise("/equipes/import")).toEqual(permissionRequise("/equipes"));
    expect(permissionRequise("/utilisateurs/import")).toEqual("comptes.mot_de_passe");
    expect(permissionRequise("/carte/pre-zd/1234567")).toEqual(permissionRequise("/carte"));
    expect(lienDuChemin("/communes/10101")?.href).toBe("/communes");
    expect(permissionRequise("/profil")).toBeNull();
    expect(peutOuvrir([], "/profil")).toBe(true);
    expect(peutOuvrir(["carte.lire"], "/carte")).toBe(true);
    expect(peutOuvrir(["carte.lire"], "/droits")).toBe(false);
    expect(peutOuvrir(null, "/droits")).toBe(false);
  });

  it.each(ROLES)("donne au profil %s (droits par défaut) un menu sans rubrique vide qui mène à sa page d'accueil", (role) => {
    const menu = menuPour(PERMISSIONS_DEMO[role]);
    expect(menu.every((r) => r.liens.length > 0)).toBe(true);
    expect(menu.flatMap((r) => r.liens).some((l) => l.href === lienDuChemin(accueil(role))?.href)).toBe(true);
  });

  it("met le travail du chef et de l'agent en tête de leur menu", () => {
    expect(menuPour(PERMISSIONS_DEMO.AGENT).map((r) => r.titre)).toEqual(["Mon travail", "Terrain et logistique"]);
    expect(menuPour(PERMISSIONS_DEMO.CHEF_EQUIPE).map((r) => r.titre)).toEqual(["Mon travail", "Référentiels et cartes", "Contrôle qualité", "Terrain et logistique"]);
  });

  it("n'affiche rien à un compte sans permission", () => {
    expect(menuPour([])).toEqual([]);
    expect(menuPour(undefined)).toEqual([]);
  });
});
