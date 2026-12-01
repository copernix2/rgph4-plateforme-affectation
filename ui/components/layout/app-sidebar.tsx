"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { BarChart3, Boxes, ClipboardCheck, Layers, LogOut, Map, MapPinned, ScrollText, UserCog, Users, Upload, KeyRound, ListChecks } from "lucide-react";
import {
  Sidebar, SidebarContent, SidebarFooter, SidebarGroup, SidebarGroupContent, SidebarGroupLabel, SidebarHeader,
  SidebarMenu, SidebarMenuButton, SidebarMenuItem,
} from "@/components/ui/sidebar";
import { useAuth } from "@/lib/auth";
import { LIBELLES_ROLE, type Role } from "@/lib/types";

type Lien = { href: string; titre: string; icone: React.ComponentType<{ className?: string }>; roles: Role[] };

const NATIONAL: Role[] = ["ADMIN", "CENTRAL", "LECTEUR", "SUPERVISEUR"];
const GROUPES: { titre: string; liens: Lien[] }[] = [
  { titre: "Suivi", liens: [
    { href: "/tableau-de-bord", titre: "Tableau de bord", icone: BarChart3, roles: NATIONAL },
    { href: "/equipes", titre: "Équipes", icone: Users, roles: [...NATIONAL] },
  ] },
  { titre: "Affectation", liens: [
    { href: "/communes", titre: "Communes → équipes", icone: MapPinned, roles: ["ADMIN", "CENTRAL"] },
    { href: "/pre-zd", titre: "Pré-ZD → équipes", icone: Layers, roles: ["ADMIN", "CENTRAL", "SUPERVISEUR", "LECTEUR"] },
    { href: "/mon-equipe", titre: "Mon équipe", icone: Users, roles: ["CHEF_EQUIPE"] },
    { href: "/mes-ilots", titre: "Mes îlots", icone: ListChecks, roles: ["AGENT"] },
  ] },
  { titre: "Cartes et ZD", liens: [
    { href: "/paquets", titre: "Paquets de cartes", icone: Boxes, roles: ["ADMIN", "CENTRAL", "SUPERVISEUR", "LECTEUR"] },
    { href: "/decoupages", titre: "Découpages en ZD", icone: ClipboardCheck, roles: ["ADMIN", "CENTRAL", "SUPERVISEUR", "CHEF_EQUIPE"] },
  ] },
  { titre: "Administration", liens: [
    { href: "/utilisateurs", titre: "Comptes", icone: UserCog, roles: ["ADMIN", "CENTRAL"] },
    { href: "/referentiel", titre: "Référentiel (imports)", icone: Upload, roles: ["ADMIN", "CENTRAL"] },
    { href: "/journal", titre: "Journal", icone: ScrollText, roles: ["ADMIN", "CENTRAL"] },
  ] },
];

export function AppSidebar() {
  const { utilisateur, deconnecter } = useAuth();
  const chemin = usePathname();
  if (!utilisateur) return null;
  return (
    <Sidebar>
      <SidebarHeader>
        <div className="flex items-center gap-2 px-2 py-1.5">
          <div className="flex size-8 items-center justify-center rounded-md bg-sidebar-primary text-sidebar-primary-foreground"><Map className="size-4" aria-hidden /></div>
          <div className="leading-tight">
            <div className="text-sm font-semibold">RGPH-4</div>
            <div className="text-xs text-muted-foreground">Cartographie censitaire</div>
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
                      <SidebarMenuButton asChild isActive={chemin === l.href || chemin.startsWith(l.href + "/")}>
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
          <div className="text-muted-foreground">{LIBELLES_ROLE[utilisateur.role]}{utilisateur.equipeCode ? ` · ${utilisateur.equipeCode}` : ""}</div>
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


