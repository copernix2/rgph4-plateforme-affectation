import {
  BarChart3, BellRing, Boxes, ClipboardCheck, FileDown, FileText, Globe, Layers, ListChecks, Map, MapPinned, MessageSquareWarning,
  KeyRound, Package, ScrollText, Shapes, ShieldAlert, TabletSmartphone, Upload, UserCog, Users,
} from "lucide-react";
import { ROLES_CARTES, ROLES_NATIONAUX, ROLES_SUPERVISION, ROLES_TABLETTE, type Role } from "@/lib/types";

/**
 * Plan du menu de la plateforme : données pures, sans React, partagées par la barre latérale (affichage)
 * et par le layout (garde par route). Les rubriques suivent le déroulé du travail :
 * mon travail (tablette) → vue d'ensemble → préparation → affectation → contrôle → terrain → rapports → administration.
 * Les rôles de chaque lien sont ceux des profils décidés (voir docs/ARCHITECTURE.md) ; changer l'ordre ou la rubrique
 * d'un lien ne change pas ses droits.
 */
export type Lien = { href: string; titre: string; icone: React.ComponentType<{ className?: string }>; roles: Role[]; aide?: string };
export type Rubrique = { cle: string; titre: string; liens: Lien[] };

const SUPERVISION: Role[] = ROLES_SUPERVISION;
const CENTRAL: Role[] = ROLES_NATIONAUX;
const TOUS: Role[] = [...ROLES_SUPERVISION, "GEOMATICIEN", ...ROLES_TABLETTE];

export const RUBRIQUES: Rubrique[] = [
  { cle: "mon-travail", titre: "Mon travail", liens: [
    { href: "/mon-equipe", titre: "Mon équipe", icone: Users, roles: ["CHEF_EQUIPE"] },
    { href: "/mes-ilots", titre: "Mes îlots", icone: ListChecks, roles: ["AGENT"] },
  ] },
  { cle: "vue-ensemble", titre: "Vue d'ensemble", liens: [
    { href: "/tableau-de-bord", titre: "Tableau de bord", icone: BarChart3, roles: SUPERVISION, aide: "Indicateurs et rythme d'avancement" },
    { href: "/carte", titre: "Carte de situation", icone: Globe, roles: [...SUPERVISION, "CONTROLEUR", "GEOMATICIEN"] },
    { href: "/communes", titre: "Communes", icone: Map, roles: [...SUPERVISION, "CONTROLEUR", "GEOMATICIEN"], aide: "Situation commune par commune" },
  ] },
  { cle: "preparation", titre: "Référentiels et cartes", liens: [
    { href: "/referentiel", titre: "Référentiel (imports)", icone: Upload, roles: ROLES_CARTES },
    { href: "/paquets", titre: "Paquets de cartes", icone: Boxes, roles: [...SUPERVISION, "CONTROLEUR", "GEOMATICIEN"] },
  ] },
  { cle: "affectation", titre: "Équipes et affectation", liens: [
    { href: "/equipes", titre: "Équipes", icone: Users, roles: [...SUPERVISION, "CONTROLEUR"], aide: "Vivier d'agents et composition des équipes" },
    { href: "/affectation", titre: "Communes → équipes", icone: MapPinned, roles: CENTRAL },
    { href: "/pre-zd", titre: "Pré-ZD → équipes", icone: Layers, roles: [...SUPERVISION, "CONTROLEUR", "GEOMATICIEN"] },
  ] },
  { cle: "controle", titre: "Contrôle qualité", liens: [
    { href: "/decoupages", titre: "Découpages en ZD", icone: ClipboardCheck, roles: [...SUPERVISION, "CONTROLEUR", "CHEF_EQUIPE"] },
    { href: "/controles", titre: "Contrôles (anomalies)", icone: ShieldAlert, roles: [...SUPERVISION, "CONTROLEUR"] },
    { href: "/zd-validees", titre: "ZD validées", icone: Shapes, roles: [...SUPERVISION, "CONTROLEUR", "GEOMATICIEN"] },
  ] },
  { cle: "terrain", titre: "Terrain et logistique", liens: [
    { href: "/signalements", titre: "Signalements", icone: MessageSquareWarning, roles: [...SUPERVISION, "CONTROLEUR", "GEOMATICIEN", "CHEF_EQUIPE", "AGENT"] },
    { href: "/appareils", titre: "Appareils", icone: TabletSmartphone, roles: [...SUPERVISION, "CONTROLEUR"] },
    { href: "/materiel", titre: "Matériel", icone: Package, roles: [...SUPERVISION, "CONTROLEUR"] },
    { href: "/code-tablette", titre: "Code tablette", icone: KeyRound, roles: TOUS, aide: "Réponse au code de réinitialisation de la tablette" },
  ] },
  { cle: "rapports", titre: "Rapports et exports", liens: [
    { href: "/rapports", titre: "Rapports", icone: FileText, roles: ["ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL"] },
    { href: "/exports", titre: "Export des structures", icone: FileDown, roles: SUPERVISION },
  ] },
  { cle: "administration", titre: "Administration", liens: [
    { href: "/utilisateurs", titre: "Comptes et profils", icone: UserCog, roles: CENTRAL },
    { href: "/alertes", titre: "Alertes envoyées", icone: BellRing, roles: CENTRAL },
    { href: "/journal", titre: "Journal", icone: ScrollText, roles: CENTRAL },
  ] },
];

const TOUS_LIENS = RUBRIQUES.flatMap((r) => r.liens);

const couvre = (l: Lien, chemin: string) => chemin === l.href || chemin.startsWith(l.href + "/");

/** Lien du menu qui couvre un chemin : le plus précis (préfixe le plus long), ou null pour une page hors menu. */
export function lienDuChemin(chemin: string): Lien | null {
  return TOUS_LIENS.filter((l) => couvre(l, chemin)).sort((a, b) => b.href.length - a.href.length)[0] ?? null;
}

/** Rôles admis sur un chemin de l'interface (garde par route) ; une page hors menu (profil, détails) est ouverte à tous les rôles connectés. */
export function rolesAutorises(chemin: string): Role[] | null {
  return lienDuChemin(chemin)?.roles ?? null;
}

/** Menu d'un profil : rubriques réduites aux liens qu'il peut ouvrir, rubriques vides retirées. */
export function menuPour(role: Role): Rubrique[] {
  return RUBRIQUES.map((r) => ({ ...r, liens: r.liens.filter((l) => l.roles.includes(role)) })).filter((r) => r.liens.length > 0);
}
