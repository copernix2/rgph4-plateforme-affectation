"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { accueil, useAuth } from "@/lib/auth";

export default function Accueil() {
  const { utilisateur, chargement } = useAuth();
  const router = useRouter();
  useEffect(() => {
    if (chargement) return;
    router.replace(utilisateur ? accueil(utilisateur.role) : "/login");
  }, [utilisateur, chargement, router]);
  return null;
}
