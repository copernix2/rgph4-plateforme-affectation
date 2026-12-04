import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import axios, { type InternalAxiosRequestConfig } from "axios";
import { AuthProvider, accueil, useAuth } from "@/lib/auth";
import { clearTokens, getAccessToken, setTokens } from "@/lib/api/client";
import type { Utilisateur } from "@/lib/types";

const remplacer = vi.fn();
vi.mock("next/navigation", () => ({ useRouter: () => ({ replace: remplacer, push: vi.fn() }) }));
const moi = vi.fn();
vi.mock("@/lib/api/endpoints", () => ({ api: { moi: () => moi(), login: vi.fn(), logout: vi.fn() } }));

function Temoin() {
  const { utilisateur, chargement, a } = useAuth();
  return <div>{chargement ? "chargement" : utilisateur ? `connecté ${utilisateur.login} national=${a("SUPERVISEUR_NATIONAL")}` : "anonyme"}</div>;
}
const monter = () => render(<QueryClientProvider client={new QueryClient()}><AuthProvider><Temoin /></AuthProvider></QueryClientProvider>);
const national: Utilisateur = { id: 1, login: "national.demo", nom: "N", role: "SUPERVISEUR_NATIONAL", actif: true };
const erreur = (status: number) => { const c = { headers: {} } as InternalAxiosRequestConfig; return new axios.AxiosError("x", String(status), c, undefined, { status, statusText: "", headers: {}, config: c, data: {} }); };

describe("AuthProvider", () => {
  beforeEach(() => { clearTokens(); moi.mockReset(); });

  it("sans jeton : anonyme tout de suite, sans appeler l'API", () => {
    monter();
    expect(screen.getByText("anonyme")).toBeInTheDocument();
    expect(moi).not.toHaveBeenCalled();
  });

  it("avec jeton : charge l'utilisateur et ses rôles", async () => {
    setTokens("a", "r");
    moi.mockResolvedValue(national);
    monter();
    expect(screen.getByText("chargement")).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText("connecté national.demo national=true")).toBeInTheDocument());
  });

  it("session refusée (401) : jetons effacés ; panne serveur (503) : jetons gardés", async () => {
    setTokens("a", "r");
    moi.mockRejectedValue(erreur(401));
    monter();
    await waitFor(() => expect(screen.getByText("anonyme")).toBeInTheDocument());
    expect(getAccessToken()).toBeNull();

    setTokens("a", "r");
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
