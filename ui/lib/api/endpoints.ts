import { apiClient } from "./client";
import type * as T from "@/lib/types";

const g = async <R,>(url: string, params?: object) => (await apiClient.get<R>(url, { params })).data;
const p = async <R,>(url: string, body?: unknown) => (await apiClient.post<R>(url, body)).data;

export type AgentTerrainSaisi = { nom: string; prenom?: string; telephone?: string; email?: string; regionCode?: string; districtCode?: string; matricule?: string };

export const api = {
  login: (login: string, motDePasse: string) => p<T.Jetons>("/api/auth/login", { login, motDePasse }),
  logout: () => p<void>("/api/auth/logout", {}),
  moi: () => g<T.Utilisateur>("/api/auth/me"),
  etatSysteme: () => g<T.EtatSysteme>("/api/systeme/etat"),
  remonteeTablettes: () => p<T.Remontee>("/api/systeme/csweb/remontee"),
  relancerDepots: () => p<T.BilanDepots>("/api/systeme/depots/relancer"),
  changerMotDePasse: (ancien: string, nouveau: string) => p<void>("/api/auth/mot-de-passe", { ancien, nouveau }),
  motDePasseOublie: (identifiant: string) => p<T.DemandeReinitialisation>("/api/auth/mot-de-passe-oublie", { identifiant }),
  verifierJetonReinitialisation: (jeton: string) => g<T.JetonReinitialisation>(`/api/auth/reinitialiser/${encodeURIComponent(jeton)}`),
  reinitialiserParJeton: (jeton: string, motDePasse: string) => p<void>("/api/auth/reinitialiser", { jeton, motDePasse }),

  synthese: () => g<T.Synthese>("/api/reporting/synthese"),
  avancementEquipes: () => g<T.AvancementEquipe[]>("/api/reporting/equipes"),
  avancementTerritoires: () => g<T.AvancementTerritoire[]>("/api/reporting/territoires"),
  detailCommune: (code: string) => g<T.DetailCommune>(`/api/communes/${code}/detail`),
  preparationCommune: (code: string) => g<T.PreparationCommune>(`/api/communes/${code}/preparation`),
  preparationCommunes: () => g<T.PreparationCommune[]>("/api/communes/preparation"),
  urlDonneesCommune: (code: string) => `/api/communes/${code}/donnees.csv`,
  districts: (region?: string) => g<T.District[]>("/api/referentiel/districts", { region }),
  avancementAgents: (id: number) => g<T.AvancementAgent[]>(`/api/reporting/equipes/${id}/agents`),
  avancementTousAgents: () => g<T.AvancementAgent[]>("/api/reporting/agents"),
  calendrier: () => g<T.Calendrier>("/api/reporting/calendrier"),
  anomalies: () => g<T.Anomalie[]>("/api/reporting/anomalies"),

  regions: () => g<T.Region[]>("/api/referentiel/regions"),

  carteRegions: () => g<T.NiveauCarteVue>("/api/carte/regions"),
  carteDistricts: (region: string) => g<T.NiveauCarteVue>("/api/carte/districts", { region }),
  carteCommunes: (district: string) => g<T.NiveauCarteVue>("/api/carte/communes", { district }),
  cartePreZd: (commune: string) => g<T.NiveauCarteVue>("/api/carte/pre-zd", { commune }),
  tableauPreZd: (code: string) => g<T.TableauPreZd>(`/api/carte/pre-zd/${code}`),
  concessionsPreZd: (code: string) => g<GeoJSON.FeatureCollection>(`/api/carte/pre-zd/${code}/concessions`),
  batisPreZd: (code: string) => g<GeoJSON.FeatureCollection>(`/api/carte/pre-zd/${code}/batis`),
  concession: (code: string, cle: string) => g<T.Concession>(`/api/carte/pre-zd/${code}/concessions/${encodeURIComponent(cle)}`),
  fondPreZd: (code: string) => apiClient.get<T.FondRaster>(`/api/carte/pre-zd/${code}/fond`, { validateStatus: (s) => s === 200 || s === 404 }).then((r) => (r.status === 200 ? r.data : null)),
  communes: (params?: { region?: string; district?: string }) => g<T.Commune[]>("/api/referentiel/communes", params),
  urlModele: (type: string) => `/api/referentiel/modeles/${type}`,
  agentsTerrain: (disponibles?: boolean) => g<T.AgentTerrain[]>("/api/agents-terrain", { disponibles }),
  creerAgentTerrain: (b: AgentTerrainSaisi) => p<T.AgentTerrain>("/api/agents-terrain", b),
  modifierAgentTerrain: (id: number, b: AgentTerrainSaisi) => apiClient.put<T.AgentTerrain>(`/api/agents-terrain/${id}`, b).then((r) => r.data),
  supprimerAgentTerrain: (id: number) => apiClient.delete(`/api/agents-terrain/${id}`),
  evaluations: () => g<T.EvaluationsQcm>("/api/evaluations"),
  lireEvaluations: () => p<T.LectureEvaluations>("/api/evaluations/lire", {}),
  rattacherEvaluation: (id: number, agentId: number, reporterMatricule: boolean) =>
    apiClient.put<T.EvaluationQcm>(`/api/evaluations/${id}/agent`, { agentId, reporterMatricule }).then((r) => r.data),
  detacherEvaluation: (id: number) => apiClient.delete(`/api/evaluations/${id}/agent`),
  detailEvaluation: (id: number) => g<T.DetailEvaluationQcm>(`/api/evaluations/${id}`),
  bilanQuestionsQcm: () => g<T.BilanQuestionQcm[]>("/api/evaluations/questions"),
  banqueQcm: () => g<T.QuestionQcm[]>("/api/evaluations/banque"),
  importerBanqueQcm: (fichier: File) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<T.ResultatImportQcm>("/api/evaluations/banque", f, { headers: { "Content-Type": "multipart/form-data" } }).then((r) => r.data);
  },
  importerAgents: (fichier: File) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<T.ResultatImportAgents>("/api/agents-terrain/import", f, { headers: { "Content-Type": "multipart/form-data" } }).then((r) => r.data);
  },
  importerComptes: (fichier: File) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<T.ResultatImportComptes>("/api/utilisateurs/import", f, { headers: { "Content-Type": "multipart/form-data" } }).then((r) => r.data);
  },
  phases: () => g<{ code: T.Phase; chiffre: number; libelle: string }[]>("/api/utilisateurs/import/phases"),
  importer: (type: string, fichier: File) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<Record<string, number>>(`/api/referentiel/import/${type}`, f,
      { headers: { "Content-Type": "multipart/form-data" } }).then((r) => r.data);
  },
  /** Import du dossier SIG d'une commune ; `progression` reçoit le pourcentage envoyé (100 = reçu, le serveur traite ensuite). */
  importerSig: (fichier: File, progression?: (pct: number) => void, confirmer = false) => {
    const f = new FormData();
    f.append("fichier", fichier);
    if (confirmer) f.append("confirmer", "true");
    return apiClient.post<T.ResultatImportSig>("/api/referentiel/import/sig-commune", f, {
      headers: { "Content-Type": "multipart/form-data" },
      onUploadProgress: (e) => progression?.(e.total ? Math.round((100 * e.loaded) / e.total) : 0),
    }).then((r) => r.data);
  },

  equipes: () => g<T.Equipe[]>("/api/equipes"),
  equipe: (id: number) => g<T.Equipe>(`/api/equipes/${id}`),
  creerEquipe: (b: { phase: number; chefId: number; agentIds: number[]; regionCode?: string; districtCode?: string }) => p<T.EquipeComposee>("/api/equipes", b),
  modifierEquipe: (id: number, b: { regionCode?: string; districtCode?: string; actif?: boolean; phase?: number }) =>
    apiClient.put<T.Equipe>(`/api/equipes/${id}`, b).then((r) => r.data),
  supprimerEquipe: (id: number) => apiClient.delete(`/api/equipes/${id}`),
  visites: (equipe?: number) => g<T.Visite[]>("/api/visites", { equipe }),
  creerVisite: (v: T.VisiteSaisie) => apiClient.post<T.Visite>("/api/visites", v).then((r) => r.data),
  modifierVisite: (id: number, v: T.VisiteSaisie) => apiClient.put<T.Visite>(`/api/visites/${id}`, v).then((r) => r.data),
  supprimerVisite: (id: number) => apiClient.delete(`/api/visites/${id}`),
  materiel: (params?: { type?: string; etat?: string; equipe?: number; appareil?: string }) => g<T.SyntheseMateriel>("/api/materiel", params),
  mouvementsEquipement: (id: number) => g<T.MouvementEquipement[]>(`/api/materiel/${id}/mouvements`),
  creerEquipement: (e: T.EquipementSaisi) => apiClient.post<T.Equipement>("/api/materiel", e).then((r) => r.data),
  modifierEquipement: (id: number, e: T.EquipementSaisi) => apiClient.put<T.Equipement>(`/api/materiel/${id}`, e).then((r) => r.data),
  mouvementEquipement: (id: number, m: T.MouvementSaisi) => apiClient.post<T.Equipement>(`/api/materiel/${id}/mouvements`, m).then((r) => r.data),
  importerMateriel: (fichier: File) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<T.ResultatImportMateriel>("/api/materiel/import", f, { headers: { "Content-Type": "multipart/form-data" } }).then((r) => r.data);
  },
  localites: (preZd: string) => g<T.Localite[]>(`/api/pre-zd/${preZd}/localites`),
  propositionLocalites: (preZd: string) => g<T.Localite[]>(`/api/pre-zd/${preZd}/localites/proposition`),
  enregistrerLocalites: (preZd: string, l: T.Localite[]) => apiClient.put<T.Localite[]>(`/api/pre-zd/${preZd}/localites`, l).then((r) => r.data),
  importerLocalites: (fichier: File) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<T.ResultatImportLocalites>("/api/localites/import", f, { headers: { "Content-Type": "multipart/form-data" } }).then((r) => r.data);
  },
  apercuPhaseFormation: () => g<T.ApercuPhaseFormation>("/api/phases/formation"),
  parametres: () => g<T.Parametres>("/api/parametres"),
  changerPhaseParDefaut: (phase: number) => apiClient.put<T.Parametres>("/api/parametres/phase-par-defaut", { phase }).then((r) => r.data),
  clorePhaseFormation: () => apiClient.post<T.BilanPhaseFormation>("/api/phases/formation/clore", {}).then((r) => r.data),
  membres: (id: number) => g<T.Membre[]>(`/api/equipes/${id}/membres`),
  ajouterMembres: (id: number, agentIds: number[]) => p<T.EquipeComposee>(`/api/equipes/${id}/membres`, { agentIds }),
  retirerMembre: (id: number, utilisateurId: number) => apiClient.delete(`/api/equipes/${id}/membres/${utilisateurId}`),
  manifeste: (id: number) => g<Record<string, unknown>>(`/api/equipes/${id}/manifeste`),

  affecterCommune: (communeCode: string, equipeId: number, toutesLesPreZd?: boolean, preZdCodes?: string[]) =>
    p<void>("/api/affectations/communes", { communeCode, equipeId, toutesLesPreZd, preZdCodes }),
  retirerCommune: (communeCode: string, equipeId: number) =>
    apiClient.delete(`/api/affectations/communes/${communeCode}/equipes/${equipeId}`),

  preZd: (params?: { commune?: string; equipeId?: number; statut?: string }) => g<T.PreZd[]>("/api/pre-zd", params),
  affecterPreZd: (preZdCodes: string[], equipeId: number | null) => p<T.PreZd[]>("/api/affectations/pre-zd", { preZdCodes, equipeId }),
  ilots: (code: string) => g<T.Ilot[]>(`/api/pre-zd/${code}/ilots`),
  creerIlots: (code: string, numeros: string[]) => p<T.Ilot[]>(`/api/pre-zd/${code}/ilots`, { numeros }),
  affecterIlots: (ilotIds: number[], agentId: number | null) => p<T.Ilot[]>("/api/affectations/ilots", { ilotIds, agentId }),
  statutIlot: (id: number, statut: T.StatutIlot) => apiClient.patch<T.Ilot>(`/api/ilots/${id}/statut`, { statut }).then((r) => r.data),
  mesIlots: () => g<T.Ilot[]>("/api/mes-ilots"),

  paquets: () => g<T.Paquet[]>("/api/paquets"),
  envoyerPaquet: (fichier: File, zoneTamponM?: number, commentaire?: string, progression?: (pct: number) => void) => {
    const f = new FormData();
    f.append("fichier", fichier);
    if (zoneTamponM !== undefined) f.append("zoneTamponM", String(zoneTamponM));
    if (commentaire) f.append("commentaire", commentaire);
    return apiClient.post<T.Paquet>("/api/paquets", f, {
      headers: { "Content-Type": "multipart/form-data" }, timeout: 0,
      onUploadProgress: (e) => progression?.(e.total ? Math.round((100 * e.loaded) / e.total) : 0),
    }).then((r) => r.data);
  },
  historiquePreZd: (code: string) => g<T.Paquet[]>(`/api/paquets/pre-zd/${code}`),
  deposerFichiersPreZd: (code: string, fichiers: File[], zoneTamponM?: number, progression?: (pct: number) => void) => {
    const f = new FormData();
    fichiers.forEach((x) => f.append("fichiers", x));
    if (zoneTamponM !== undefined) f.append("zoneTamponM", String(zoneTamponM));
    return apiClient.post<T.FichierDepose[]>(`/api/paquets/pre-zd/${code}`, f, {
      headers: { "Content-Type": "multipart/form-data" }, timeout: 0,
      onUploadProgress: (e) => progression?.(e.total ? Math.round((100 * e.loaded) / e.total) : 0),
    }).then((r) => r.data);
  },
  deposerCarteCommune: (code: string, fichier: File, progression?: (pct: number) => void) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<T.FichierDepose>(`/api/paquets/commune/${code}`, f, {
      headers: { "Content-Type": "multipart/form-data" }, timeout: 0,
      onUploadProgress: (e) => progression?.(e.total ? Math.round((100 * e.loaded) / e.total) : 0),
    }).then((r) => r.data);
  },
  rapprocherCsweb: () => p<T.Rapprochement>("/api/paquets/rapprochement"),
  relancerBreakout: (dictionnaire?: string) => (dictionnaire ? p<T.VueBreakout>(`/api/systeme/csweb/breakout/relancer?dictionnaire=${encodeURIComponent(dictionnaire)}`) : p<T.VueBreakout>("/api/systeme/csweb/breakout/relancer")),
  declarerDictionnairesCsweb: () => p<T.DeclarationDictionnaire[]>("/api/systeme/csweb/dictionnaires"),
  dernierRapprochementCsweb: () => apiClient.get<T.Rapprochement>("/api/paquets/rapprochement").then((r) => r.data).catch(() => null),
  publierPaquet: (id: number) => p<T.Paquet>(`/api/paquets/${id}/publier`),
  retirerPaquet: (id: number) => p<T.Paquet>(`/api/paquets/${id}/retirer`),

  decoupages: (params?: { statut?: string; commune?: string }) => g<T.Decoupage[]>("/api/decoupages", params),
  soumettreDecoupage: (b: { communeCode: string; zds: T.Zd[]; commentaire?: string }) => p<T.Decoupage>("/api/decoupages", b),
  validerDecoupage: (id: number) => p<T.Decoupage>(`/api/decoupages/${id}/valider`),
  rejeterDecoupage: (id: number, motif: string) => p<T.Decoupage>(`/api/decoupages/${id}/rejeter`, { motif }),

  droits: () => g<T.MatriceDroits>("/api/droits"),
  creerRole: (b: { code: string; libelle: string; description?: string | null; permissions: string[] }) => p<T.RoleVue>("/api/droits/roles", b),
  modifierRole: (id: number, b: { libelle: string; description?: string | null; permissions: string[] }) => apiClient.put<T.RoleVue>(`/api/droits/roles/${id}`, b).then((r) => r.data),
  supprimerRole: (id: number) => apiClient.delete(`/api/droits/roles/${id}`),
  utilisateurs: (equipeId?: number) => g<T.Utilisateur[]>("/api/utilisateurs", { equipeId }),
  creerUtilisateur: (b: Record<string, unknown>) => p<T.Utilisateur>("/api/utilisateurs", b),
  modifierUtilisateur: (id: number, b: Record<string, unknown>) => apiClient.put<T.Utilisateur>(`/api/utilisateurs/${id}`, b).then((r) => r.data),
  reinitialiserMotDePasse: (id: number, motDePasse: string) => p<T.Utilisateur>(`/api/utilisateurs/${id}/mot-de-passe`, { motDePasse }),
  recreerCompteTablette: (id: number) => p<T.CompteTablette>(`/api/utilisateurs/${id}/compte-tablette`, {}),
  rapports: () => g<T.Rapport[]>("/api/rapports"),
  genererRapportHebdo: (du?: string, au?: string) => (apiClient.post<T.Rapport>("/api/rapports/hebdomadaire", {}, { params: { du: du || undefined, au: au || undefined } })).then((r) => r.data),
  urlRapport: (id: number) => `/api/rapports/${id}/fichier`,
  deverrouillerUtilisateur: (id: number) => p<T.Utilisateur>(`/api/utilisateurs/${id}/deverrouiller`, {}),

  signalements: (params?: { statut?: string; responsable?: string; commune?: string }) => g<T.Signalement[]>("/api/signalements", params),
  signalement: (id: number) => g<T.Signalement>(`/api/signalements/${id}`),
  syntheseSignalements: () => g<T.SyntheseSignalements>("/api/signalements/synthese"),
  creerSignalement: (b: T.SignalementSaisi) => p<T.Signalement>("/api/signalements", b),
  traiterSignalement: (id: number, b: T.TraitementSignalement) => apiClient.patch<T.Signalement>(`/api/signalements/${id}`, b).then((r) => r.data),
  commenterSignalement: (id: number, texte: string) => p<T.Signalement>(`/api/signalements/${id}/commentaires`, { texte }),
  deposerPhotoSignalement: (id: number, fichier: File) => {
    const f = new FormData();
    f.append("fichier", fichier);
    return apiClient.post<T.Signalement>(`/api/signalements/${id}/photo`, f, { headers: { "Content-Type": "multipart/form-data" } }).then((r) => r.data);
  },
  urlPhotoSignalement: (id: number) => `/api/signalements/${id}/photo`,

  appareils: () => g<T.TableauAppareils>("/api/appareils"),
  codeTablette: (code: string) => g<{ code: string; reponse: string }>("/api/outils/code-tablette", { code }),
  zdValidees: (params?: T.FiltreZd) => g<T.SyntheseZd>("/api/zd", params),
  communesValidees: (params?: { district?: string; region?: string }) => g<T.CommuneValidee[]>("/api/zd/communes", params),
  urlDossierCommune: (commune: string) => `/api/zd/communes/${commune}/dossier.zip`,
  urlExportZd: (format: "geojson" | "zip" | "csv", params?: T.FiltreZd) => {
    const q = new URLSearchParams(Object.entries(params ?? {}).filter(([, v]) => !!v) as [string, string][]).toString();
    return `/api/zd/${format === "csv" ? "correspondance.csv" : `export.${format}`}${q ? `?${q}` : ""}`;
  },
  syntheseExportStructures: (params?: T.FiltreExportStructures) => g<T.SyntheseExportStructures>("/api/exports/structures", params),
  urlExportStructures: (format: "csv" | "geojson", params?: T.FiltreExportStructures) => {
    const q = new URLSearchParams(Object.entries(params ?? {}).filter(([, v]) => !!v) as [string, string][]).toString();
    return `/api/exports/structures/export.${format}${q ? `?${q}` : ""}`;
  },
  alertes: () => g<T.AlerteEnvoyee[]>("/api/alertes"),
  reglesAlertes: () => g<T.ReglesAlertes>("/api/alertes/regles"),
  verifierAlertes: () => p<T.BilanAlertes>("/api/alertes/verifier", {}),
  testerAlertes: () => p<T.BilanAlertes>("/api/alertes/tester", {}),

  journal: (page: number, utilisateur?: string) => g<T.Page<T.EntreeJournal>>("/api/journal", { page, taille: 50, utilisateur }),
};
