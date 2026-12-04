"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { BarChart3, Boxes, ClipboardCheck, Layers, LogOut, Map, MapPinned, ScrollText, ShieldAlert, UserCog, Users, Upload, KeyRound, ListChecks, Globe, MessageSquareWarning, BellRing, TabletSmartphone, Shapes, FileDown, FileText, Package } from "lucide-react";
import {
  Sidebar, SidebarContent, SidebarFooter, SidebarGroup, SidebarGroupContent, SidebarGroupLabel, SidebarHeader,
  SidebarMenu, SidebarMenuButton, SidebarMenuItem,
} from "@/components/ui/sidebar";
import { useAuth } from "@/lib/auth";
import { LIBELLES_ROLE, ROLES_CARTES, ROLES_NATIONAUX, ROLES_SUPERVISION, type Role } from "@/lib/types";

type Lien = { href: string; titre: string; icone: React.ComponentType<{ className?: string }>; roles: Role[] };

const NATIONAL: Role[] = ROLES_SUPERVISION;
const CENTRAL: Role[] = ROLES_NATIONAUX;
const GROUPES: { titre: string; liens: Lien[] }[] = [
  { titre: "Suivi", liens: [
    { href: "/tableau-de-bord", titre: "Tableau de bord", icone: BarChart3, roles: NATIONAL },
    { href: "/carte", titre: "Carte de situation", icone: Globe, roles: [...NATIONAL, "CONTROLEUR", "GEOMATICIEN"] },
    { href: "/communes", titre: "Communes", icone: Map, roles: [...NATIONAL, "CONTROLEUR", "GEOMATICIEN"] },
    { href: "/equipes", titre: "Équipes", icone: Users, roles: [...NATIONAL, "CONTROLEUR"] },
    { href: "/controles", titre: "Contrôles", icone: ShieldAlert, roles: [...NATIONAL, "CONTROLEUR"] },
    { href: "/signalements", titre: "Signalements", icone: MessageSquareWarning, roles: [...NATIONAL, "CONTROLEUR", "GEOMATICIEN", "CHEF_EQUIPE", "AGENT"] },
    { href: "/appareils", titre: "Appareils", icone: TabletSmartphone, roles: [...NATIONAL, "CONTROLEUR"] },
    { href: "/materiel", titre: "Matériel", icone: Package, roles: [...NATIONAL, "CONTROLEUR"] },
    { href: "/alertes", titre: "Alertes envoyées", icone: BellRing, roles: CENTRAL },
    { href: "/exports", titre: "Export des structures", icone: FileDown, roles: NATIONAL },
    { href: "/rapports", titre: "Rapports", icone: FileText, roles: ["ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL"] },
  ] },
  { titre: "Affectation", liens: [
    { href: "/affectation", titre: "Communes → équipes", icone: MapPinned, roles: CENTRAL },
    { href: "/pre-zd", titre: "Pré-ZD → équipes", icone: Layers, roles: [...NATIONAL, "CONTROLEUR", "GEOMATICIEN"] },
    { href: "/mon-equipe", titre: "Mon équipe", icone: Users, roles: ["CHEF_EQUIPE"] },
    { href: "/mes-ilots", titre: "Mes îlots", icone: ListChecks, roles: ["AGENT"] },
  ] },
  { titre: "Cartes et ZD", liens: [
    { href: "/paquets", titre: "Paquets de cartes", icone: Boxes, roles: [...NATIONAL, "CONTROLEUR", "GEOMATICIEN"] },
    { href: "/decoupages", titre: "Découpages en ZD", icone: ClipboardCheck, roles: [...NATIONAL, "CONTROLEUR", "CHEF_EQUIPE"] },
    { href: "/zd-validees", titre: "ZD validées (exports)", icone: Shapes, roles: [...NATIONAL, "CONTROLEUR", "GEOMATICIEN"] },
  ] },
  { titre: "Administration", liens: [
    { href: "/utilisateurs", titre: "Comptes et profils", icone: UserCog, roles: CENTRAL },
    { href: "/referentiel", titre: "Référentiel (imports)", icone: Upload, roles: ROLES_CARTES },
    { href: "/journal", titre: "Journal", icone: ScrollText, roles: CENTRAL },
  ] },
];

/** Rôles admis sur un chemin de l'interface (garde par route) ; une page hors menu (profil, détails) est ouverte à tous les rôles connectés. */
export function rolesAutorises(chemin: string): Role[] | null {
  const lien = GROUPES.flatMap((g) => g.liens).filter((l) => chemin === l.href || chemin.startsWith(l.href + "/")).sort((a, b) => b.href.length - a.href.length)[0];
  return lien ? lien.roles : null;
}

export function AppSidebar() {
  const { utilisateur, deconnecter } = useAuth();
  const chemin = usePathname();
  if (!utilisateur) return null;
  return (
    <Sidebar>
      <SidebarHeader>
        <div className="flex items-center gap-2 px-1 py-1.5">
          {/* eslint-disable-next-line @next/next/no-img-element -- logo statique de public/, pas d'optimiseur d'images en sortie autonome hors ligne */}
          <div className="flex shrink-0 items-center rounded-md bg-white px-1.5 py-1"><img src="/logo_instat.png" alt="INSTAT Madagascar" className="h-7 w-auto" /></div>
          <div className="leading-tight">
            <div className="text-sm font-semibold">RGPH-4</div>
            <div className="text-xs text-sidebar-foreground/70">Cartographie censitaire</div>
          </div>
        </div>
      </SidebarHeader>
      <SidebarContent>
        {GROUPES.map((g) => {
          const liens = g.liens.filter((l) => l.roles.includes(utilisateur.role));
          if (!liens.length) return null;
          return (
            <SidebarGroup key={g.titre}>
              <SidebarGroupLabel>{g.titre}</SidebarGroupLabel>
              <SidebarGroupContent>
                <SidebarMenu>
                  {liens.map((l) => (
                    <SidebarMenuItem key={l.href}>
                      <SidebarMenuButton asChild isActive={chemin === l.href || (chemin.startsWith(l.href + "/") && !GROUPES.some((g2) => g2.liens.some((l2) => l2.href !== l.href && chemin.startsWith(l2.href))))}>
                        <Link href={l.href}><l.icone className="size-4" />{l.titre}</Link>
                      </SidebarMenuButton>
                    </SidebarMenuItem>
                  ))}
                </SidebarMenu>
              </SidebarGroupContent>
            </SidebarGroup>
          );
        })}
      </SidebarContent>
      <SidebarFooter>
        <div className="px-2 text-xs">
          <div className="font-medium">{utilisateur.prenom} {utilisateur.nom}</div>
          <div className="text-sidebar-foreground/70">{LIBELLES_ROLE[utilisateur.role]}{utilisateur.equipeCode ? ` · ${utilisateur.equipeCode}` : utilisateur.districtCode ? ` · district ${utilisateur.districtCode}` : utilisateur.regionCode ? ` · région ${utilisateur.regionCode}` : ""}</div>
        </div>
        <SidebarMenu>
          <SidebarMenuItem>
            <SidebarMenuButton asChild isActive={chemin === "/profil"}><Link href="/profil"><KeyRound className="size-4" />Mot de passe</Link></SidebarMenuButton>
          </SidebarMenuItem>
          <SidebarMenuItem>
            <SidebarMenuButton onClick={deconnecter}><LogOut className="size-4" />Se déconnecter</SidebarMenuButton>
          </SidebarMenuItem>
        </SidebarMenu>
      </SidebarFooter>
    </Sidebar>
  );
}


