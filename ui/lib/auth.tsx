"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import axios from "axios";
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
  // Sans jeton, rien à charger : l'état initial le dit, sans passer par un setState dans l'effet
  const [chargement, setChargement] = useState(() => !!(getAccessToken() || getRefreshToken()));
  const router = useRouter();
  const qc = useQueryClient();

  useEffect(() => {
    if (!getAccessToken() && !getRefreshToken()) return;
    let actif = true;
    api.moi()
      .then((u) => { if (actif) setUtilisateur(u); })
      .catch((e) => { if (axios.isAxiosError(e) && e.response?.status === 401) clearTokens(); }) // panne réseau ou 500 : on garde la session
      .finally(() => { if (actif) setChargement(false); });
    return () => { actif = false; };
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

  const valeur = useMemo(() => ({ utilisateur, chargement, connecter, deconnecter, a }), [utilisateur, chargement, connecter, deconnecter, a]);
  return <AuthContext.Provider value={valeur}>{children}</AuthContext.Provider>;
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
