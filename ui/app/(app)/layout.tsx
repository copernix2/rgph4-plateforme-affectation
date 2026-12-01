"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { SidebarInset, SidebarProvider, SidebarTrigger } from "@/components/ui/sidebar";
import { Separator } from "@/components/ui/separator";
import { AppSidebar } from "@/components/layout/app-sidebar";
import { useAuth } from "@/lib/auth";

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
        </header>
        <main className="flex flex-1 flex-col gap-6 p-4 md:p-6">{children}</main>
      </SidebarInset>
    </SidebarProvider>
  );
}
