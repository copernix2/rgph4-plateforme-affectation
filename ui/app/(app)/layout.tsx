"use client";

import { useEffect } from "react";
import { usePathname, useRouter } from "next/navigation";
import { SidebarInset, SidebarProvider, SidebarTrigger } from "@/components/ui/sidebar";
import { Separator } from "@/components/ui/separator";
import { AppSidebar } from "@/components/layout/app-sidebar";
import { rolesAutorises } from "@/lib/navigation";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { AlertTriangle, RefreshCw } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { messageErreur } from "@/lib/api/client";
import { api } from "@/lib/api/endpoints";
import { accueil, useAuth } from "@/lib/auth";
import { Skeleton } from "@/components/ui/skeleton";
import { usePhaseParDefaut } from "@/lib/parametres";

/** Avertit quand les fichiers publiés n'ont pas atteint CSWeb : API sans CSWeb, dépôts en attente ou en échec. */
function AvertissementCsweb() {
  const { a } = useAuth();
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["systeme", "etat"], queryFn: api.etatSysteme, staleTime: 30_000, refetchInterval: 60_000, retry: false });
  const relancer = useMutation({
    mutationFn: api.relancerDepots,
    onSuccess: (b) => { (b.echecs ? toast.warning : toast.success)(`${b.paquetsDeposes} fichier(s), ${b.manifestesDeposes} manifeste(s) et ${b.casDeposes} cas CSPro déposés, ${b.echecs} échec(s), ${b.enAttente} en attente${b.messages.length ? " : " + b.messages[0] : ""}`); qc.invalidateQueries({ queryKey: ["systeme"] }); },
    onError: (e) => toast.error(messageErreur(e)),
  });
  if (q.error) return <span role="status" className="ms-auto inline-flex items-center gap-1.5 rounded-md border border-red-300 bg-red-50 px-2 py-1 text-xs text-red-900"><AlertTriangle className="size-3.5" />État du système injoignable : {messageErreur(q.error)}</span>;
  if (!q.data) return null;
  const e = q.data;
  const bouton = a("ADMIN", "SUPERVISEUR_NATIONAL") && e.cswebActif && <Button size="sm" variant="ghost" className="h-6 px-1.5 text-xs" disabled={relancer.isPending} onClick={() => relancer.mutate()} aria-label="Relancer les dépôts CSWeb"><RefreshCw className={`size-3 ${relancer.isPending ? "animate-spin" : ""}`} />Relancer</Button>;
  if (!e.cswebActif) return <span role="status" className="ms-auto inline-flex items-center gap-1.5 rounded-md border border-amber-300 bg-amber-50 px-2 py-1 text-xs text-amber-900" title="Relancer l'API avec docker-compose.csweb.yml (CSWEB_ACTIF=true) : voir docs/DEPLOIEMENT.md">
    <AlertTriangle className="size-3.5" />CSWeb non branché : {e.depotsEnAttente} fichier(s) publié(s) en attente de dépôt, les tablettes ne les reçoivent pas
  </span>;
  if (e.depotsEnEchec > 0) return <span role="alert" className="ms-auto inline-flex items-center gap-1.5 rounded-md border border-red-300 bg-red-50 px-2 py-1 text-xs text-red-900" title={e.derniereErreurDepot}>
    <AlertTriangle className="size-3.5" />{e.depotsEnEchec} dépôt(s) CSWeb en échec{e.derniereErreurDepot ? ` : ${e.derniereErreurDepot}` : ""}{bouton}
  </span>;
  if (e.depotsEnAttente > 0) return <span role="status" className="ms-auto inline-flex items-center gap-1.5 rounded-md border border-amber-300 bg-amber-50 px-2 py-1 text-xs text-amber-900">
    <AlertTriangle className="size-3.5" />{e.depotsEnAttente} dépôt(s) CSWeb en attente{bouton}
  </span>;
  // Sources de reporting configurées mais en défaut : une panne ne doit pas passer pour « aucune donnée »
  const source = e.breakout?.etat === "PANNE" || e.breakout?.etat === "VUE_ABSENTE" ? { nom: "Base de breakout (données terrain)", s: e.breakout }
    : e.synchroCsweb?.etat === "PANNE" || e.synchroCsweb?.etat === "VUE_ABSENTE" ? { nom: "Historique de synchronisation CSWeb", s: e.synchroCsweb } : null;
  if (source) return <span role="alert" className="ms-auto inline-flex items-center gap-1.5 rounded-md border border-red-300 bg-red-50 px-2 py-1 text-xs text-red-900" title={source.s.message ?? undefined}>
    <AlertTriangle className="size-3.5" />{source.nom} : {source.s.etat === "VUE_ABSENTE" ? "vue SQL absente, données terrain non lues" : "en panne, les indicateurs terrain sont à zéro"}
  </span>;
  // Surveillance technique (sauvegarde, disque, certificat) : montrée aux administrateurs et au national, qui peuvent agir
  const critique = e.problemes?.find((p) => p.gravite === "CRITIQUE") ?? e.problemes?.[0];
  if (critique && a("ADMIN", "SUPERVISEUR_NATIONAL")) return <span role={critique.gravite === "CRITIQUE" ? "alert" : "status"} className={`ms-auto inline-flex items-center gap-1.5 rounded-md border px-2 py-1 text-xs ${critique.gravite === "CRITIQUE" ? "border-red-300 bg-red-50 text-red-900" : "border-amber-300 bg-amber-50 text-amber-900"}`}
    title={e.problemes.map((p) => `${p.code} : ${p.message} (depuis ${new Date(p.depuis).toLocaleString("fr-FR")})`).join("\n")}>
    <AlertTriangle className="size-3.5" />{critique.message}{e.problemes.length > 1 ? ` (+${e.problemes.length - 1})` : ""}
  </span>;
  return null;
}

/** Squelette de l'interface pendant la reprise de session : pas d'écran blanc, et le lecteur d'écran est prévenu. */
function SqueletteApp() {
  return (
    <div role="status" aria-live="polite" aria-label="Chargement de la session" className="flex min-h-svh">
      <div className="hidden w-64 shrink-0 space-y-3 border-e p-4 md:block">
        <Skeleton className="h-8 w-32" />{[1, 2, 3, 4, 5, 6].map((i) => <Skeleton key={i} className="h-7 w-full" />)}
      </div>
      <div className="flex-1 space-y-4 p-6"><Skeleton className="h-6 w-64" /><Skeleton className="h-28 w-full" /><Skeleton className="h-64 w-full" /></div>
      <span className="sr-only">Chargement de la session…</span>
    </div>
  );
}

export default function LayoutApp({ children }: { children: React.ReactNode }) {
  const { utilisateur, chargement } = useAuth();
  const router = useRouter();
  const chemin = usePathname();
  const roles = rolesAutorises(chemin);
  const admis = !utilisateur || !roles || roles.includes(utilisateur.role);
  useEffect(() => {
    if (!chargement && !utilisateur) router.replace("/login");
    else if (utilisateur?.motDePasseAChanger && chemin !== "/profil") { toast.info("Choisissez d'abord un nouveau mot de passe"); router.replace("/profil?initial=1"); }
    else if (utilisateur && !admis) { toast.warning("Cette page n'est pas ouverte à votre profil"); router.replace(accueil(utilisateur.role)); }
  }, [chargement, utilisateur, admis, router, chemin]);
  // Couleur du menu selon la phase par défaut (demande d'Oumar, 08/12/2026) : rouge en formation, vert sur le terrain ;
  // posée sur <html> pour couvrir aussi le menu ouvert en tiroir sur téléphone
  const phase = usePhaseParDefaut();
  useEffect(() => { document.documentElement.dataset.phase = phase; }, [phase]);
  if (chargement || !utilisateur || !admis) return <SqueletteApp />;
  return (
    <SidebarProvider>
      <AppSidebar />
      <SidebarInset className="min-w-0">
        <header className="sticky top-0 z-10 shrink-0 border-b bg-card/95 backdrop-blur supports-[backdrop-filter]:bg-card/85">
          <div className="bande-saina" aria-hidden />
          <div className="flex h-14 items-center gap-2 px-4">
            <SidebarTrigger className="-ms-1" />
            <Separator orientation="vertical" className="me-2 h-5" />
            <span className="text-sm font-medium text-[var(--mg-maintso-nuit)]">RGPH-4 Madagascar</span>
            <span className="hidden text-sm text-muted-foreground sm:inline">· cartographie censitaire</span>
            <span className={`rounded-full px-2 py-0.5 text-xs font-semibold text-white ${phase === "0" ? "bg-[var(--mg-mena-fonce)]" : "bg-primary"}`}>{phase === "0" ? "Formation" : "Terrain"}</span>
            <AvertissementCsweb />
          </div>
        </header>
        <main className="flex flex-1 flex-col gap-6 p-4 md:p-6">{children}</main>
        <footer className="border-t px-4 py-3 text-center text-xs tracking-wide text-muted-foreground">INSTAT Madagascar · Système National de Cartographie · RGPH-4</footer>
      </SidebarInset>
    </SidebarProvider>
  );
}
