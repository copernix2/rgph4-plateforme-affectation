import {
  BarChart3, BellRing, Boxes, ClipboardCheck, FileDown, FileText, Globe, Layers, ListChecks, Map, MapPinned, MessageSquareWarning,
  GraduationCap, KeyRound, Package, ScrollText, Shapes, ShieldAlert, ShieldCheck, TabletSmartphone, Upload, UserCog, Users,
} from "lucide-react";
import type { Utilisateur } from "@/lib/types";

/**
 * Plan du menu de la plateforme : données pures, sans React, partagées par la barre latérale (affichage)
 * et par le layout (garde par route). Les rubriques suivent le déroulé du travail :
 * mon travail (tablette) → vue d'ensemble → préparation → affectation → contrôle → terrain → rapports → administration.
 * Chaque lien dépend d'une permission de la matrice des droits (modèle KATS, 12/12/2026) : le menu d'un compte est celui
 * de ses permissions effectives, renvoyées par /api/auth/me ; changer l'ordre ou la rubrique d'un lien ne change pas ses droits.
 */
export type Lien = { href: string; titre: string; icone: React.ComponentType<{ className?: string }>; permission: string; aide?: string };
export type Rubrique = { cle: string; titre: string; liens: Lien[] };


export const RUBRIQUES: Rubrique[] = [
  { cle: "mon-travail", titre: "Mon travail", liens: [
    { href: "/mon-equipe", titre: "Mon équipe", icone: Users, permission: "ilots.affecter" },
    { href: "/mes-ilots", titre: "Mes îlots", icone: ListChecks, permission: "mes_ilots.lire" },
  ] },
  { cle: "vue-ensemble", titre: "Vue d'ensemble", liens: [
    { href: "/tableau-de-bord", titre: "Tableau de bord", icone: BarChart3, permission: "tableau_bord.lire", aide: "Indicateurs et rythme d'avancement" },
    { href: "/carte", titre: "Carte de situation", icone: Globe, permission: "carte.lire" },
    { href: "/communes", titre: "Communes", icone: Map, permission: "communes.lire", aide: "Situation commune par commune" },
  ] },
  { cle: "preparation", titre: "Référentiels et cartes", liens: [
    { href: "/referentiel", titre: "Référentiel (imports)", icone: Upload, permission: "referentiel.importer" },
    { href: "/paquets", titre: "Paquets de cartes", icone: Boxes, permission: "paquets.lire" },
  ] },
  { cle: "affectation", titre: "Équipes et affectation", liens: [
    { href: "/equipes", titre: "Équipes", icone: Users, permission: "equipes.lire", aide: "Vivier d'agents et composition des équipes" },
    { href: "/affectation", titre: "Communes → équipes", icone: MapPinned, permission: "affectation.communes" },
    { href: "/pre-zd", titre: "Pré-ZD → équipes", icone: Layers, permission: "pre_zd.lire" },
    { href: "/evaluations", titre: "Évaluation QCM", icone: GraduationCap, permission: "evaluations.lire", aide: "Notes des agents à l'évaluation de la formation" },
  ] },
  { cle: "controle", titre: "Contrôle qualité", liens: [
    { href: "/decoupages", titre: "Découpages en ZD", icone: ClipboardCheck, permission: "decoupages.lire" },
    { href: "/controles", titre: "Contrôles (anomalies)", icone: ShieldAlert, permission: "controles.lire" },
    { href: "/zd-validees", titre: "ZD validées", icone: Shapes, permission: "zd.lire" },
  ] },
  { cle: "terrain", titre: "Terrain et logistique", liens: [
    { href: "/signalements", titre: "Signalements", icone: MessageSquareWarning, permission: "signalements.lire" },
    { href: "/appareils", titre: "Appareils", icone: TabletSmartphone, permission: "appareils.lire" },
    { href: "/materiel", titre: "Matériel", icone: Package, permission: "materiel.lire" },
    { href: "/code-tablette", titre: "Code tablette", icone: KeyRound, permission: "code_tablette.lire", aide: "Réponse au code de réinitialisation de la tablette" },
  ] },
  { cle: "rapports", titre: "Rapports et exports", liens: [
    { href: "/rapports", titre: "Rapports", icone: FileText, permission: "rapports.lire" },
    { href: "/exports", titre: "Export des structures", icone: FileDown, permission: "exports.structures" },
  ] },
  { cle: "administration", titre: "Administration", liens: [
    { href: "/utilisateurs", titre: "Comptes et profils", icone: UserCog, permission: "comptes.mot_de_passe" },
    { href: "/alertes", titre: "Alertes envoyées", icone: BellRing, permission: "alertes.lire" },
    { href: "/droits", titre: "Rôles et droits", icone: ShieldCheck, permission: "droits.gerer", aide: "Matrice des permissions par rôle" },
    { href: "/journal", titre: "Journal", icone: ScrollText, permission: "journal.lire" },
  ] },
];

const TOUS_LIENS = RUBRIQUES.flatMap((r) => r.liens);

const couvre = (l: Lien, chemin: string) => chemin === l.href || chemin.startsWith(l.href + "/");

/** Lien du menu qui couvre un chemin : le plus précis (préfixe le plus long), ou null pour une page hors menu. */
export function lienDuChemin(chemin: string): Lien | null {
  return TOUS_LIENS.filter((l) => couvre(l, chemin)).sort((a, b) => b.href.length - a.href.length)[0] ?? null;
}

/** Permission exigée sur un chemin de l'interface (garde par route) ; une page hors menu (profil, détails) est ouverte à tout compte connecté. */
export function permissionRequise(chemin: string): string | null {
  return lienDuChemin(chemin)?.permission ?? null;
}

/** Vrai si un compte (ses permissions effectives) peut ouvrir un chemin. */
export function peutOuvrir(permissions: readonly string[] | null | undefined, chemin: string): boolean {
  const p = permissionRequise(chemin);
  return p === null || (permissions ?? []).includes(p);
}

/** Menu d'un compte : rubriques réduites aux liens que ses permissions ouvrent, rubriques vides retirées. */
export function menuPour(permissions: readonly string[] | null | undefined): Rubrique[] {
  const ps = permissions ?? [];
  return RUBRIQUES.map((r) => ({ ...r, liens: r.liens.filter((l) => ps.includes(l.permission)) })).filter((r) => r.liens.length > 0);
}

export function menuDe(u: Pick<Utilisateur, "permissions">): Rubrique[] { return menuPour(u.permissions); }
