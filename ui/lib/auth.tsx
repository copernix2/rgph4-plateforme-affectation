"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import axios from "axios";
import { useRouter } from "next/navigation";
import { useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api/endpoints";
import { clearTokens, rafraichirSession, setTokens } from "@/lib/api/client";
import type { Role, Utilisateur } from "@/lib/types";

interface Contexte {
  utilisateur: Utilisateur | null;
  chargement: boolean;
  connecter: (login: string, motDePasse: string) => Promise<Utilisateur>;
  deconnecter: () => Promise<void>;
  /** Relit le compte courant (drapeaux de mot de passe, rattachement). */
  rafraichirUtilisateur: () => Promise<void>;
  a: (...roles: Role[]) => boolean;
  /** Vrai si le compte connecté détient au moins une des permissions (matrice des droits, serveur de référence). */
  peut: (...permissions: string[]) => boolean;
}

const AuthContext = createContext<Contexte | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [utilisateur, setUtilisateur] = useState<Utilisateur | null>(null);
  // Au chargement, la session est reprise par le cookie de rafraichissement (HttpOnly) : rien n'est lu dans le navigateur
  const [chargement, setChargement] = useState(true);
  const router = useRouter();
  const qc = useQueryClient();

  useEffect(() => {
    let actif = true;
    rafraichirSession()
      .then(() => api.moi())
      .then((u) => { if (actif) setUtilisateur(u); })
      .catch((e) => { if (axios.isAxiosError(e) && e.response?.status === 401) clearTokens(); }) // panne réseau ou 500 : on garde la session
      .finally(() => { if (actif) setChargement(false); });
    return () => { actif = false; };
  }, []);

  const connecter = useCallback(async (login: string, motDePasse: string) => {
    const j = await api.login(login, motDePasse);
    setTokens(j.jetonAcces);
    setUtilisateur(j.utilisateur);
    return j.utilisateur;
  }, []);

  const deconnecter = useCallback(async () => {
    try { await api.logout(); } catch { /* session déjà close */ }
    clearTokens();
    qc.clear();
    setUtilisateur(null);
    router.replace("/login");
  }, [qc, router]);

  const rafraichirUtilisateur = useCallback(async () => { setUtilisateur(await api.moi()); }, []);

  const a = useCallback((...roles: Role[]) => !!utilisateur && roles.includes(utilisateur.role), [utilisateur]);
  const peut = useCallback((...permissions: string[]) => !!utilisateur?.permissions && permissions.some((p) => utilisateur.permissions!.includes(p)), [utilisateur]);

  const valeur = useMemo(() => ({ utilisateur, chargement, connecter, deconnecter, rafraichirUtilisateur, a, peut }), [utilisateur, chargement, connecter, deconnecter, rafraichirUtilisateur, a, peut]);
  return <AuthContext.Provider value={valeur}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const c = useContext(AuthContext);
  if (!c) throw new Error("useAuth hors de AuthProvider");
  return c;
}

/** Page d'accueil selon le rôle ; un mot de passe initial à changer envoie d'abord sur la page Mot de passe (G17). */
export function accueil(role: Role, u?: Pick<Utilisateur, "motDePasseAChanger"> | null): string {
  if (u?.motDePasseAChanger) return "/profil?initial=1";
  return accueilRole(role);
}

function accueilRole(role: Role): string {
  if (role === "CHEF_EQUIPE") return "/mon-equipe";
  if (role === "AGENT") return "/mes-ilots";
  if (role === "CONTROLEUR") return "/decoupages";
  if (role === "GEOMATICIEN") return "/paquets";
  return "/tableau-de-bord";
}
