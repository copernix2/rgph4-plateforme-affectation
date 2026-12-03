"use client";

import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api/endpoints";
import { clearTokens, getAccessToken, getRefreshToken, setTokens } from "@/lib/api/client";
import type { Role, Utilisateur } from "@/lib/types";

interface Contexte {
  utilisateur: Utilisateur | null;
  chargement: boolean;
  connecter: (login: string, motDePasse: string) => Promise<Utilisateur>;
  deconnecter: () => Promise<void>;
  a: (...roles: Role[]) => boolean;
}

const AuthContext = createContext<Contexte | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [utilisateur, setUtilisateur] = useState<Utilisateur | null>(null);
  const [chargement, setChargement] = useState(true);
  const router = useRouter();
  const qc = useQueryClient();

  useEffect(() => {
    if (!getAccessToken() && !getRefreshToken()) { setChargement(false); return; }
    api.moi().then(setUtilisateur).catch(() => clearTokens()).finally(() => setChargement(false));
  }, []);

  const connecter = useCallback(async (login: string, motDePasse: string) => {
    const j = await api.login(login, motDePasse);
    setTokens(j.jetonAcces, j.jetonRafraichissement);
    setUtilisateur(j.utilisateur);
    return j.utilisateur;
  }, []);

  const deconnecter = useCallback(async () => {
    try { await api.logout(getRefreshToken()); } catch { /* session déjà close */ }
    clearTokens();
    qc.clear();
    setUtilisateur(null);
    router.replace("/login");
  }, [qc, router]);

  const a = useCallback((...roles: Role[]) => !!utilisateur && roles.includes(utilisateur.role), [utilisateur]);

  return <AuthContext.Provider value={{ utilisateur, chargement, connecter, deconnecter, a }}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const c = useContext(AuthContext);
  if (!c) throw new Error("useAuth hors de AuthProvider");
  return c;
}

/** Page d'accueil selon le rôle. */
export function accueil(role: Role): string {
  if (role === "CHEF_EQUIPE") return "/mon-equipe";
  if (role === "AGENT") return "/mes-ilots";
  if (role === "CONTROLEUR") return "/decoupages";
  if (role === "GEOMATICIEN") return "/paquets";
  return "/tableau-de-bord";
}
