import axios, { AxiosError, AxiosInstance, InternalAxiosRequestConfig } from "axios";

// Même origine par défaut : Nginx sert l'interface sur / et l'API sur /api (pas de CORS en production)
const API_BASE_URL = process.env.NEXT_PUBLIC_API_URL || "";

export const apiClient: AxiosInstance = axios.create({
  baseURL: API_BASE_URL,
  headers: { "Content-Type": "application/json" },
});

let refreshEnCours: Promise<string> | null = null;

apiClient.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const jeton = getAccessToken();
  if (jeton && config.headers) config.headers.Authorization = `Bearer ${jeton}`;
  return config;
});

// Jeton expiré : un seul rafraichissement à la fois, puis la requête est rejouée (même logique que Nujum)
apiClient.interceptors.response.use(
  (r) => r,
  async (error: AxiosError) => {
    const original = error.config as InternalAxiosRequestConfig & { _retry?: boolean };
    const url = original?.url ?? "";
    if (error.response?.status !== 401 || original._retry || url.includes("/api/auth/")) {
      return Promise.reject(error);
    }
    original._retry = true;
    try {
      const nouveau = await rafraichirSession();
      if (original.headers) original.headers.Authorization = `Bearer ${nouveau}`;
      return apiClient(original);
    } catch (e) {
      const statut = axios.isAxiosError(e) ? e.response?.status : 401;
      if (statut === undefined || statut >= 500) return Promise.reject(error); // serveur en redémarrage : on garde la session
      clearTokens();
      if (typeof window !== "undefined") window.location.href = "/login?expire=1";
      return Promise.reject(e);
    }
  }
);

/**
 * Le jeton d'accès (30 min) ne vit qu'en mémoire ; le jeton de rafraichissement est un cookie HttpOnly posé par l'API
 * (/api/auth), hors de portée des scripts. Au rechargement de la page, la session est reprise par /api/auth/refresh.
 */
let jetonAcces: string | null = null;

/** Rafraichit la session avec le cookie ; un seul appel en vol à la fois. Rejette si la session est close. */
export function rafraichirSession(): Promise<string> {
  if (!refreshEnCours) {
    refreshEnCours = axios
      .post(`${API_BASE_URL}/api/auth/refresh`, {}, { withCredentials: true })
      .then((r) => { setTokens(r.data.jetonAcces); return r.data.jetonAcces as string; })
      .finally(() => { refreshEnCours = null; });
  }
  return refreshEnCours;
}

export const getAccessToken = () => jetonAcces;
export const setTokens = (a: string) => { jetonAcces = a; };
export const clearTokens = () => { jetonAcces = null; };

/** Message d'erreur lisible, renvoyé par l'API (champ « message ») ou générique. */
export function messageErreur(e: unknown): string {
  if (axios.isAxiosError(e)) {
    const m = (e.response?.data as { message?: string } | undefined)?.message;
    if (m) return m;
    if (!e.response) return "Serveur injoignable. Vérifiez la connexion puis réessayez.";
    // 502/503/504 sans message : l'API redémarre (déploiement, ~1 min) ou ne répond pas derrière Nginx
    if ([502, 503, 504].includes(e.response.status)) return "La plateforme redémarre (mise à jour en cours) ou ne répond pas. Rien n'a été enregistré : réessayez dans une minute.";
    return `Erreur ${e.response.status}. Réessayez ; si le problème persiste, signalez-le à l'administrateur.`;
  }
  return "Erreur inattendue. Réessayez.";
}
