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
      if (!refreshEnCours) {
        const jr = getRefreshToken();
        if (!jr) throw new Error("Pas de session");
        refreshEnCours = axios
          .post(`${API_BASE_URL}/api/auth/refresh`, { jetonRafraichissement: jr })
          .then((r) => {
            setTokens(r.data.jetonAcces, r.data.jetonRafraichissement);
            return r.data.jetonAcces as string;
          })
          .finally(() => { refreshEnCours = null; });
      }
      const nouveau = await refreshEnCours;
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

export const getAccessToken = () => (typeof window === "undefined" ? null : localStorage.getItem("jetonAcces"));
export const getRefreshToken = () => (typeof window === "undefined" ? null : localStorage.getItem("jetonRafraichissement"));
export const setTokens = (a: string, r: string) => {
  localStorage.setItem("jetonAcces", a);
  localStorage.setItem("jetonRafraichissement", r);
};
export const clearTokens = () => {
  localStorage.removeItem("jetonAcces");
  localStorage.removeItem("jetonRafraichissement");
};

/** Message d'erreur lisible, renvoyé par l'API (champ « message ») ou générique. */
export function messageErreur(e: unknown): string {
  if (axios.isAxiosError(e)) {
    const m = (e.response?.data as { message?: string } | undefined)?.message;
    if (m) return m;
    if (!e.response) return "Serveur injoignable. Vérifiez la connexion puis réessayez.";
    return `Erreur ${e.response.status}. Réessayez ; si le problème persiste, signalez-le à l'administrateur.`;
  }
  return "Erreur inattendue. Réessayez.";
}
