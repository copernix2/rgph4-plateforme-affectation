"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useState } from "react";
import { ChevronRight, KeyRound, LogOut } from "lucide-react";
import {
  Sidebar, SidebarContent, SidebarFooter, SidebarGroup, SidebarGroupContent, SidebarGroupLabel, SidebarHeader,
  SidebarMenu, SidebarMenuButton, SidebarMenuItem,
} from "@/components/ui/sidebar";
import { useAuth } from "@/lib/auth";
import { LIBELLES_ROLE } from "@/lib/types";
import { lienDuChemin, menuPour } from "@/lib/navigation";

const CLE_ETAT = "rgph4.menu.rubriques";
/** Rubriques ouvertes par défaut : la vue d'ensemble ; la rubrique de la page ouverte l'est toujours. */
const OUVERTES_PAR_DEFAUT = ["mon-travail", "vue-ensemble"];

/** Rubriques ouvertes ou fermées par l'utilisateur, gardées dans le navigateur (simple confort : le menu marche sans). */
function useEtatRubriques() {
  // Lecture à l'initialisation : la barre ne s'affiche qu'une fois la session reprise, donc côté navigateur
  const [etat, setEtat] = useState<Record<string, boolean>>(() => {
    try {
      const v: unknown = JSON.parse(localStorage.getItem(CLE_ETAT) ?? "{}");
      return v && typeof v === "object" && !Array.isArray(v) ? Object.fromEntries(Object.entries(v).filter(([, o]) => typeof o === "boolean")) : {};
    } catch { return {}; }
  });
  const estOuverte = (cle: string) => etat[cle] ?? OUVERTES_PAR_DEFAUT.includes(cle);
  const basculer = (cle: string) => setEtat((avant) => {
    const apres = { ...avant, [cle]: !(avant[cle] ?? OUVERTES_PAR_DEFAUT.includes(cle)) };
    try { localStorage.setItem(CLE_ETAT, JSON.stringify(apres)); } catch { /* stockage indisponible */ }
    return apres;
  });
  return { estOuverte, basculer };
}

export function AppSidebar() {
  const { utilisateur, deconnecter } = useAuth();
  const chemin = usePathname();
  const { estOuverte, basculer } = useEtatRubriques();
  if (!utilisateur) return null;
  const rubriques = menuPour(utilisateur.role);
  const actif = lienDuChemin(chemin)?.href;
  // Replier n'a d'intérêt que pour les profils qui voient beaucoup de rubriques (administration, supervision)
  const repliable = rubriques.length > 3;
  return (
    <Sidebar>
      <SidebarHeader>
        <div className="flex items-center gap-2 px-1 py-1.5">
          {/* eslint-disable-next-line @next/next/no-img-element -- logo statique de public/, pas d'optimiseur d'images en sortie autonome hors ligne */}
          <div className="flex shrink-0 items-center rounded-md bg-white px-1.5 py-1"><img src="/logo_instat.png" alt="INSTAT Madagascar" className="h-7 w-auto" /></div>
          <div className="leading-tight">
            <div className="flex items-center gap-1.5 text-sm font-semibold">RGPH-4<span className="pastille-2027 rounded-full bg-[var(--mg-mena)] px-1.5 py-px text-[0.6rem] font-extrabold tracking-wide text-white">2027</span></div>
            <div className="text-xs text-sidebar-foreground/70">Cartographie censitaire</div>
          </div>
        </div>
      </SidebarHeader>
      <SidebarContent>
        {rubriques.map((r) => {
          const contientActif = r.liens.some((l) => l.href === actif);
          // La rubrique de la page ouverte reste dépliée ; les autres s'ouvrent ou se ferment au clic sur leur titre
          const ouverte = !repliable || contientActif || estOuverte(r.cle);
          return (
            <SidebarGroup key={r.cle} className="py-1">
              {repliable ? (
                <SidebarGroupLabel asChild>
                  <button type="button" onClick={() => !contientActif && basculer(r.cle)} aria-expanded={ouverte} aria-controls={`rubrique-${r.cle}`}
                    className="w-full justify-between hover:bg-sidebar-accent hover:text-sidebar-accent-foreground">
                    {r.titre}
                    <ChevronRight className={`size-3.5 transition-transform motion-reduce:transition-none ${ouverte ? "rotate-90" : ""}`} aria-hidden />
                  </button>
                </SidebarGroupLabel>
              ) : <SidebarGroupLabel>{r.titre}</SidebarGroupLabel>}
              {ouverte && (
                <SidebarGroupContent id={`rubrique-${r.cle}`}>
                  <SidebarMenu>
                    {r.liens.map((l) => (
                      <SidebarMenuItem key={l.href}>
                        <SidebarMenuButton asChild isActive={l.href === actif} tooltip={l.aide ?? l.titre}>
                          <Link href={l.href}><l.icone className="size-4" />{l.titre}</Link>
                        </SidebarMenuButton>
                      </SidebarMenuItem>
                    ))}
                  </SidebarMenu>
                </SidebarGroupContent>
              )}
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


