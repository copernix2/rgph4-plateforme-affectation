import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import axios, { type InternalAxiosRequestConfig } from "axios";
import { AuthProvider, accueil, useAuth } from "@/lib/auth";
import { clearTokens, getAccessToken } from "@/lib/api/client";
import type { Utilisateur } from "@/lib/types";

const remplacer = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace: remplacer, push: vi.fn() }) }));
const moi = vi.fn();
vi.mock("@/lib/api/endpoints", () => ({ api: { moi: () => moi(), login: vi.fn(), logout: vi.fn() } }));
// La reprise de session passe par le cookie HttpOnly (/api/auth/refresh) : simulée ici
const refresh = vi.fn();
vi.mock("@/lib/api/client", async (importOriginal) => {
  const reel = await importOriginal<typeof import("@/lib/api/client")>();
  return { ...reel, rafraichirSession: () => refresh().then((j: string) => { reel.setTokens(j); return j; }) };
});

function Temoin() {
  const { utilisateur, chargement, a } = useAuth();
  return <div>{chargement ? "chargement" : utilisateur ? `connecté ${utilisateur.login} national=${a("SUPERVISEUR_NATIONAL")}` : "anonyme"}</div>;
}
const monter = () => render(<QueryClientProvider client={new QueryClient()}><AuthProvider><Temoin /></AuthProvider></QueryClientProvider>);
const national: Utilisateur = { id: 1, login: "national.demo", nom: "N", role: "SUPERVISEUR_NATIONAL", actif: true };
const erreur = (status: number) => { const c = { headers: {} } as InternalAxiosRequestConfig; return new axios.AxiosError("x", String(status), c, undefined, { status, statusText: "", headers: {}, config: c, data: {} }); };

describe("AuthProvider", () => {
  beforeEach(() => { clearTokens(); moi.mockReset(); refresh.mockReset(); });

  it("sans cookie de session : anonyme, sans appeler /me", async () => {
    refresh.mockRejectedValue(erreur(401));
    monter();
    expect(screen.getByText("chargement")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText("anonyme")).toBeInTheDocument());
    expect(moi).not.toHaveBeenCalled();
    expect(getAccessToken()).toBeNull();
  });

  it("avec cookie de session : reprend un jeton d'accès puis charge l'utilisateur et ses rôles", async () => {
    refresh.mockResolvedValue("a");
    moi.mockResolvedValue(national);
    monter();
    expect(screen.getByText("chargement")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText("connecté national.demo national=true")).toBeInTheDocument());
    expect(getAccessToken()).toBe("a");
  });

  it("session refusée (401) : jeton effacé ; panne serveur (503) : jeton gardé", async () => {
    refresh.mockResolvedValue("a");
    moi.mockRejectedValue(erreur(401));
    monter();
    await waitFor(() => expect(screen.getByText("anonyme")).toBeInTheDocument());
    expect(getAccessToken()).toBeNull();

    moi.mockRejectedValue(erreur(503));
    monter();
    await waitFor(() => expect(screen.getAllByText("anonyme").length).toBeGreaterThan(0));
    expect(getAccessToken()).toBe("a");
  });

  it("page d'accueil selon le rôle", () => {
    expect(accueil("CHEF_EQUIPE")).toBe("/mon-equipe");
    expect(accueil("AGENT")).toBe("/mes-ilots");
    expect(accueil("CONTROLEUR")).toBe("/decoupages");
    expect(accueil("ADMIN")).toBe("/tableau-de-bord");
  });
});
