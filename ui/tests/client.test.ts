import { beforeEach, describe, expect, it } from "vitest";
import axios, { type AxiosAdapter, type AxiosResponse, type InternalAxiosRequestConfig } from "axios";
import { apiClient, clearTokens, getAccessToken, getRefreshToken, messageErreur, setTokens } from "@/lib/api/client";

/** Faux serveur : décide la réponse selon l'URL et le jeton porté par la requête. */
function faux(serveur: (c: InternalAxiosRequestConfig) => { status: number; data?: unknown }): AxiosAdapter {
  return async (c) => {
    const r = serveur(c);
    const rep: AxiosResponse = { status: r.status, statusText: String(r.status), data: r.data ?? {}, headers: {}, config: c };
    if (r.status >= 400) throw new axios.AxiosError(`HTTP ${r.status}`, String(r.status), c, undefined, rep);
    return rep;
  };
}

describe("intercepteur 401 du client API", () => {
  beforeEach(() => { clearTokens(); });

  it("rafraîchit une seule fois et rejoue les requêtes concurrentes", async () => {
    setTokens("vieux", "rafraichir");
    let refresh = 0;
    const serveur = (c: InternalAxiosRequestConfig) => {
      if (c.url?.includes("/api/auth/refresh")) { refresh++; return { status: 200, data: { jetonAcces: "neuf", jetonRafraichissement: "rafraichir2" } }; }
      const auth = String(c.headers?.Authorization ?? "");
      return auth === "Bearer neuf" ? { status: 200, data: { ok: c.url } } : { status: 401 };
    };
    apiClient.defaults.adapter = faux(serveur);
    axios.defaults.adapter = faux(serveur);
    const [a, b] = await Promise.all([apiClient.get("/api/equipes"), apiClient.get("/api/pre-zd")]);
    expect(a.data).toEqual({ ok: "/api/equipes" });
    expect(b.data).toEqual({ ok: "/api/pre-zd" });
    expect(refresh).toBe(1);
    expect(getAccessToken()).toBe("neuf");
    expect(getRefreshToken()).toBe("rafraichir2");
  });

  it("vide la session quand le rafraîchissement est refusé, mais la garde sur une panne serveur", async () => {
    setTokens("vieux", "rafraichir");
    const refus = (c: InternalAxiosRequestConfig) => (c.url?.includes("/api/auth/refresh") ? { status: 401 } : { status: 401 });
    apiClient.defaults.adapter = faux(refus);
    axios.defaults.adapter = faux(refus);
    await expect(apiClient.get("/api/equipes")).rejects.toBeTruthy();
    expect(getAccessToken()).toBeNull();

    setTokens("vieux", "rafraichir");
    const panne = (c: InternalAxiosRequestConfig) => (c.url?.includes("/api/auth/refresh") ? { status: 503 } : { status: 401 });
    apiClient.defaults.adapter = faux(panne);
    axios.defaults.adapter = faux(panne);
    await expect(apiClient.get("/api/equipes")).rejects.toBeTruthy();
    expect(getRefreshToken()).toBe("rafraichir");
  });

  it("ne rejoue pas les appels d'authentification", async () => {
    setTokens("vieux", "rafraichir");
    let refresh = 0;
    const serveur = (c: InternalAxiosRequestConfig) => { if (c.url?.includes("/refresh")) refresh++; return { status: 401 }; };
    apiClient.defaults.adapter = faux(serveur);
    axios.defaults.adapter = faux(serveur);
    await expect(apiClient.post("/api/auth/login", {})).rejects.toBeTruthy();
    expect(refresh).toBe(0);
  });
});

describe("messageErreur", () => {
  it("préfère le message de l'API, puis un texte lisible", () => {
    const c = { headers: {} } as InternalAxiosRequestConfig;
    const avec = new axios.AxiosError("x", "400", c, undefined, { status: 400, statusText: "", headers: {}, config: c, data: { message: "Commune inconnue" } });
    expect(messageErreur(avec)).toBe("Commune inconnue");
    const sans = new axios.AxiosError("x", "500", c, undefined, { status: 500, statusText: "", headers: {}, config: c, data: {} });
    expect(messageErreur(sans)).toContain("Erreur 500");
    expect(messageErreur(new axios.AxiosError("réseau", "ERR_NETWORK", c))).toContain("injoignable");
    expect(messageErreur(new Error("?"))).toContain("inattendue");
  });
});
