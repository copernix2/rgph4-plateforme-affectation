"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { SidebarInset, SidebarProvider, SidebarTrigger } from "@/components/ui/sidebar";
import { Separator } from "@/components/ui/separator";
import { AppSidebar } from "@/components/layout/app-sidebar";
import { useQuery } from "@tanstack/react-query";
import { AlertTriangle } from "lucide-react";
import { api } from "@/lib/api/endpoints";
import { useAuth } from "@/lib/auth";

/** Avertit quand l'API tourne sans CSWeb : les dépôts seraient marqués publiés sans atteindre les tablettes. */
function AvertissementCsweb() {
  const q = useQuery({ queryKey: ["systeme", "etat"], queryFn: api.etatSysteme, staleTime: 60_000, retry: false });
  if (!q.data || q.data.cswebActif) return null;
  return <span role="status" className="ms-auto inline-flex items-center gap-1.5 rounded-md border border-amber-300 bg-amber-50 px-2 py-1 text-xs text-amber-900" title="Relancer l'API avec docker-compose.csweb.yml (CSWEB_ACTIF=true) : voir docs/DEPLOIEMENT.md">
    <AlertTriangle className="size-3.5" />CSWeb non branché : les cartes et limites déposées n&apos;atteignent pas les tablettes
  </span>;
}

export default function LayoutApp({ children }: { children: React.ReactNode }) {
  const { utilisateur, chargement } = useAuth();
  const router = useRouter();
  useEffect(() => {
    if (!chargement && !utilisateur) router.replace("/login");
  }, [chargement, utilisateur, router]);
  if (chargement || !utilisateur) return null;
  return (
    <SidebarProvider>
      <AppSidebar />
      <SidebarInset className="min-w-0">
        <header className="sticky top-0 z-10 flex h-14 shrink-0 items-center gap-2 border-b bg-background px-4">
          <SidebarTrigger className="-ms-1" />
          <Separator orientation="vertical" className="me-2 h-5" />
          <span className="text-sm text-muted-foreground">RGPH-4 Madagascar · test de cartographie</span>
          <AvertissementCsweb />
        </header>
        <main className="flex flex-1 flex-col gap-6 p-4 md:p-6">{children}</main>
      </SidebarInset>
    </SidebarProvider>
  );
}
