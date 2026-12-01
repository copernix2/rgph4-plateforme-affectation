export type Role = "ADMIN" | "CENTRAL" | "SUPERVISEUR" | "CHEF_EQUIPE" | "AGENT" | "LECTEUR";
export type StatutPreZd = "A_AFFECTER" | "AFFECTEE" | "EN_COURS" | "DECOUPAGE_SOUMIS" | "VALIDEE";
export type StatutIlot = "A_FAIRE" | "EN_COURS" | "TERMINE";
export type StatutPaquet = "BROUILLON" | "PUBLIE" | "RETIRE";
export type StatutDecoupage = "SOUMIS" | "VALIDE" | "REJETE";

export interface Utilisateur {
  id: number; login: string; nom: string; prenom?: string; telephone?: string; email?: string;
  role: Role; equipeId?: number; equipeCode?: string; regionCode?: string; actif: boolean;
  cswebSynchroLe?: string; cswebErreur?: string; derniereConnexion?: string;
}
export interface Jetons { jetonAcces: string; jetonRafraichissement: string; expireDans: number; utilisateur: Utilisateur }
export interface Region { code: string; nom: string }
export interface District { code: string; nom: string; regionCode: string }
export interface Equipe {
  id: number; code: string; nom: string; regionCode?: string; actif: boolean; chef?: string;
  nbAgents: number; communes: string[]; nbPreZd: number;
}
export interface Commune {
  code: string; nom: string; districtCode: string; districtNom?: string; regionCode?: string;
  milieu?: string; equipes: string[]; nbPreZd: number;
}
export interface PreZd {
  code: string; communeCode: string; communeNom?: string; numero: string; populationEstimee?: number;
  menagesEstimes?: number; equipeId?: number; equipeCode?: string; statut: StatutPreZd;
  nbIlots: number; nbIlotsAffectes: number; nbIlotsTermines: number; versionRaster?: number;
}
export interface Ilot {
  id: number; preZdCode: string; numero: string; agentId?: number; agentLogin?: string; agentNom?: string;
  statut: StatutIlot; structuresAttendues?: number; affecteLe?: string;
}
export interface Paquet {
  id: number; type: "RASTER_PREZD" | "VECTEUR_COMMUNE"; communeCode: string; preZdCode?: string; version: number;
  nomFichier: string; tailleOctets: number; md5: string; sha256: string; zoneTamponM?: number; statut: StatutPaquet;
  cheminCsweb?: string; commentaire?: string; creePar: string; creeLe: string; publiePar?: string; publieLe?: string;
}
export interface Zd { numero: string; ilots: string[]; menages?: number; population?: number }
export interface Decoupage {
  id: number; preZdCode: string; equipeCode?: string; version: number; statut: StatutDecoupage;
  soumisPar: string; soumisLe: string; decidePar?: string; decideLe?: string; commentaire?: string;
  motifRejet?: string; zds: Zd[];
}
export interface AvancementEquipe {
  equipeId: number; equipeCode: string; equipeNom: string; regionCode?: string; chef?: string; nbAgents: number;
  nbCommunes: number; nbPreZd: number; preZdEnCours: number; preZdSoumises: number; preZdValidees: number;
  nbIlots: number; ilotsAffectes: number; ilotsTermines: number; tauxAvancement: number;
  structuresCollectees?: number; menagesCollectes?: number; derniereSynchro?: string;
}
export interface AvancementAgent {
  agentId: number; login: string; nom: string; nbIlots: number; ilotsTermines: number;
  structures?: number; menages?: number; derniereSynchro?: string;
}
export interface Synthese {
  nbEquipes: number; nbCommunes: number; nbCommunesAffectees: number; nbPreZd: number; preZdAffectees: number;
  preZdValidees: number; decoupagesEnAttente: number; nbIlots: number; ilotsTermines: number;
  paquetsPublies: number; tauxAvancement: number; sourceBreakout: boolean;
}
export interface EntreeJournal {
  id: number; horodatage: string; utilisateur?: string; role?: string; action: string;
  objetType?: string; objetId?: string; details?: Record<string, unknown>; ip?: string;
}
export interface Page<T> { content: T[]; totalElements: number; totalPages: number; number: number }

export const LIBELLES_ROLE: Record<Role, string> = {
  ADMIN: "Administrateur", CENTRAL: "Cellule centrale", SUPERVISEUR: "Superviseur régional",
  CHEF_EQUIPE: "Chef d'équipe", AGENT: "Agent cartographe", LECTEUR: "Lecteur",
};
export const LIBELLES_PREZD: Record<StatutPreZd, string> = {
  A_AFFECTER: "À affecter", AFFECTEE: "Affectée", EN_COURS: "En cours",
  DECOUPAGE_SOUMIS: "Découpage soumis", VALIDEE: "Validée",
};
export const LIBELLES_ILOT: Record<StatutIlot, string> = { A_FAIRE: "À faire", EN_COURS: "En cours", TERMINE: "Terminé" };
