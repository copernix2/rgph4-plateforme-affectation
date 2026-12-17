export type Role = "ADMIN" | "SUPERVISEUR_NATIONAL" | "SUPERVISEUR_REGIONAL" | "SUPERVISEUR_DEPARTEMENTAL" | "CONTROLEUR" | "CHEF_EQUIPE" | "AGENT" | "GEOMATICIEN";
/** Profils qui voient le pays entier. */
export const ROLES_NATIONAUX: Role[] = ["ADMIN", "SUPERVISEUR_NATIONAL"];
/** Profils de supervision (web). */
export const ROLES_SUPERVISION: Role[] = ["ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL"];
/** Profils de tablette (compte CSWeb). */
export const ROLES_TABLETTE: Role[] = ["CONTROLEUR", "CHEF_EQUIPE", "AGENT"];
/** Profils qui recomposent les équipes de leur territoire (vivier, ajout et retrait d'agents). */
export const ROLES_COORDINATION: Role[] = ["ADMIN", "SUPERVISEUR_NATIONAL", "SUPERVISEUR_REGIONAL", "SUPERVISEUR_DEPARTEMENTAL"];
/** Profils qui déposent les cartes, dossiers SIG et pré-ZD. */
export const ROLES_CARTES: Role[] = ["ADMIN", "GEOMATICIEN"];
export type StatutPreZd = "A_AFFECTER" | "AFFECTEE" | "EN_COURS" | "DECOUPAGE_SOUMIS" | "VALIDEE";
export type StatutIlot = "A_FAIRE" | "EN_COURS" | "TERMINE";
export type StatutPaquet = "BROUILLON" | "PUBLIE" | "RETIRE";
export type StatutDecoupage = "SOUMIS" | "VALIDE" | "REJETE";

export type EtatDepot = "SANS_OBJET" | "EN_ATTENTE" | "DEPOSE" | "ECHEC";
export interface SituationSource { etat: "NON_CONFIGUREE" | "DISPONIBLE" | "VUE_ABSENTE" | "PANNE"; message?: string | null }
export interface EtatSysteme { cswebActif: boolean; sourceBreakout: boolean; demo: boolean; depotsEnAttente: number; depotsEnEchec: number; derniereErreurDepot?: string;
  breakout?: SituationSource; synchroCsweb?: SituationSource; sauvegarde?: EtatSauvegarde; problemes: Probleme[]; replication?: EtatReplication | null;
  breakoutCsweb?: VueBreakout | null }
/** Breakout CSWeb suivi par la plateforme (webhooks de CSWeb Community). */
export interface EtatBreakout { dictionnaire: string; configure: boolean; baseCible?: string | null; planifie: boolean; planning?: string | null;
  dernierPassage?: string | null; prochainPassage?: string | null; dernierCode?: number | null; casTotal: number; casTraites?: number | null;
  casEnAttente?: number | null; dernierTraitement?: string | null }
export interface RelanceBreakout { dictionnaire: string; le: string; motif: string; ok: boolean; codeSortie?: number | null; dureeMs?: number | null; journal?: string | null; message?: string | null }
export interface LigneBreakout { dictionnaire: string; requis: boolean; etat?: EtatBreakout | null; derniereRelance?: RelanceBreakout | null; enCours: boolean; enFile: boolean; attenteDepuis?: string | null }
export interface VueBreakout { pilote: boolean; derniereLecture?: string | null; erreurLecture?: string | null; dictionnaires: LigneBreakout[] }
/** Réplication PostgreSQL vers le second site (sprint G15). */
export interface EtatReplication { primaire: boolean; secondaires: { adresse: string; etat: string; retardOctets?: number | null; retardSecondes?: number | null }[] }
/** Dernière sauvegarde (script deploy/scripts/sauvegarder.sh). */
export interface EtatSauvegarde { date?: string; ok: boolean; taille?: string; horsSite: boolean; chiffree: boolean; message?: string }
/** Problème technique constaté par la surveillance (sprint G16). */
export interface Probleme { code: string; gravite: "AVERTISSEMENT" | "CRITIQUE"; message: string; depuis: string }
export interface BilanDepots { cswebActif: boolean; paquetsDeposes: number; manifestesDeposes: number; casDeposes: number; echecs: number; enAttente: number; messages: string[] }

export interface Utilisateur {
  id: number; login: string; nom: string; prenom?: string; telephone?: string; email?: string;
  role: Role; equipeId?: number; equipeCode?: string; phase?: number; regionCode?: string; districtCode?: string; actif: boolean;
  cswebSynchroLe?: string; cswebErreur?: string; derniereConnexion?: string;
  /** Rôles supplémentaires (codes de la table roles) et permissions effectives (renseignées pour le compte connecté). */
  roles?: string[]; permissions?: string[] | null;
  /** Code à 4 chiffres de la tablette (visible des superviseurs) ; absent pour les comptes antérieurs au 03/12/2026. */
  motDePasseTablette?: string | null;
  /** Mot de passe initial (création ou réinitialisation par un superviseur) à changer par l'intéressé (comptes web). */
  motDePasseAChanger?: boolean;
  /** Connexion refusée jusqu'à cette heure après trop d'échecs ; levée par « Débloquer ». */
  verrouilleJusquA?: string | null;
}
/** Matrice des droits (modèle KATS) : catalogue des permissions, rôles et journal des changements. */
export interface PermissionVue { code: string; domaine: string; domaineLibelle: string; libelle: string; sensible: boolean; verrouillee: boolean }
export interface RoleVue { id: number; code: string; libelle: string; description?: string | null; systeme: boolean; comptes: number; permissions: string[] }
export interface ChangementDroits { date: string; par?: string; action: string; cible?: string; details?: Record<string, unknown> }
export interface MatriceDroits { permissions: PermissionVue[]; roles: RoleVue[]; journal: ChangementDroits[] }
export interface DemandeReinitialisation { courrielDisponible: boolean; message: string }
export interface JetonReinitialisation { valide: boolean; login?: string; expireLe?: string }
/** Compte de tablette recréé dans CSWeb : le code n'est montré qu'une fois. */
export interface CompteTablette { utilisateur: Utilisateur; motDePasse: string }
export interface Jetons { jetonAcces: string; expireDans: number; utilisateur: Utilisateur }
export interface Region { code: string; nom: string }
export interface District { code: string; nom: string; regionCode: string }
export type Phase = "FORMATION" | "TERRAIN";
export const LIBELLES_PHASE: Record<number, string> = { 0: "Formation", 1: "Terrain" };
export interface Equipe {
  id: number; code: string; phase: number; univers: string; nom: string; regionCode?: string; districtCode?: string; actif: boolean; chef?: string;
  nbAgents: number; communes: string[]; nbPreZd: number;
}
export type SituationCommune = "NON_AFFECTEE" | "PARTIELLE" | "COMPLETE";
export interface Commune {
  code: string; nom: string; districtCode: string; districtNom?: string; regionCode?: string; regionNom?: string;
  milieu?: string; populationProjetee?: number; equipes: string[]; nbPreZd: number; preZdAffectees: number; situation: SituationCommune;
  /** Pré-ZD dont la carte, la limite et les limites d'îlots sont publiées. */
  preZdIntrantsComplets: number; intrantsComplets: boolean;
  /** Carte de la commune map_ccccc.mbtiles présente dans CSWeb. */
  carteCommune: boolean;
}
export interface PreZd {
  code: string; codeCsweb: string; communeCode: string; communeNom?: string; districtCode?: string; districtNom?: string;
  regionCode?: string; regionNom?: string; numero: string; populationEstimee?: number;
  menagesEstimes?: number; equipeId?: number; equipeCode?: string; statut: StatutPreZd;
  nbIlots: number; nbIlotsAffectes: number; nbIlotsTermines: number; nbIlotsAvecGeojson: number; versionRaster?: number;
  carte?: Carte; limite?: Carte; /** limite en base, envoyée dans REF_PREZD (RP_LIM) à l'affectation */ avecLimite: boolean; suiviLimites?: SuiviLimites; nbLocalites: number; cloture?: CloturePreZd;
}
/** Limites envoyées dans les cas CSPro : mise à jour en base, cas REF_PREZD (version voulue / envoyée), cas ILOT envoyés, en attente, en erreur, repris par la tablette. */
export interface SuiviLimites {
  limiteMajLe?: string; ilotsMajLe?: string; refPrezdVersion?: number; refPrezdEnvoyee?: number; refPrezdEnvoyeLe?: string; refPrezdErreur?: string;
  ilotsCas: number; ilotsEnAttente: number; ilotsEnErreur: number; ilotsRepris: number; ilotsEnvoyesLe?: string;
}
export type TypePaquet = "RASTER_PREZD" | "VECTEUR_COMMUNE" | "LIMITE_PREZD" | "LIMITE_ILOT" | "LIMITE_ILOTS_PREZD" | "CARTE_COMMUNE" | "LIMITE_ZD";
/** Résultat du rapprochement avec le dossier de fichiers de CSWeb (cartes copiées à la main dans map/ ou lim/). */
export interface DeclarationDictionnaire { dictionnaire: string; ok: boolean; erreur: string | null }
export interface Rapprochement { le: string; cswebLisible: boolean; examines: number; nouveaux: number; inchanges: number; enregistres: string[]; ignores: string[]; erreurs: string[] }
export interface FichierDepose { id: number; nomOrigine: string; type: TypePaquet; ilotNumero?: string; cheminCsweb: string; version: number; tailleOctets: number; md5: string; remplace?: string; depotCsweb: EtatDepot; depotErreur?: string }
/** Personne du vivier des agents de terrain ; disponible tant qu'elle n'est membre d'aucune équipe. */
export interface AgentTerrain {
  id: number; nom: string; prenom?: string; telephone?: string; email?: string; regionCode?: string; districtCode?: string;
  disponible: boolean; utilisateurId?: number; login?: string; role?: Role; equipeId?: number; equipeCode?: string; matricule?: string;
  /** Dernière épreuve QCM terminée (rattachée par matricule ou à la main). */
  noteQcm?: number; nbQuestionsQcm?: number; pourcentageQcm?: number; nbEpreuvesQcm?: number;
}

/** Note de l'évaluation QCM (EVAL_DICT relu dans CSWeb) ; agentId absent = note à retrouver (matricule inconnu, compte démo). */
export interface EvaluationQcm {
  id: number; equipe: string; matricule?: string; login?: string; nom?: string; note?: number; nbQuestions?: number; pourcentage?: number;
  reussie: boolean; statut: number; debut?: string; dureeS?: number; formateur?: string; demo: boolean;
  agentId?: number; agentNom?: string; agentMatricule?: string; agentLogin?: string; agentEquipeId?: number; agentEquipeCode?: string;
  rattachement?: "MATRICULE" | "MANUEL"; rattachePar?: string; rattacheLe?: string; compteDifferent: boolean; recueLe: string;
  nbJustes: number; nbFausses: number; nbSansReponse: number;
}
export interface QuestionQcm { numero: number; theme?: string; libelle: string; reponseA?: string; reponseB?: string; reponseC?: string; reponseD?: string; bonne: number; active: boolean }
export interface ReponseQcm { rang: number; numero: number; theme?: string; libelle?: string; reponse?: number; reponseTexte?: string; attendu?: number; attenduTexte?: string; juste: boolean; connue: boolean }
export interface DetailEvaluationQcm { note: EvaluationQcm; reponses: ReponseQcm[]; banqueComplete: boolean }
export interface BilanQuestionQcm { numero: number; theme?: string; libelle?: string; posees: number; justes: number; sansReponse: number; pourcentage?: number; reponseFrequente?: string }
export interface ResultatImportQcm { questions: number; nouvelles: number; misesAJour: number; actives: number }
export interface EvaluationsQcm { seuilReussite: number; derniereLecture?: string; notes: EvaluationQcm[] }
export interface LectureEvaluations { le: string; cswebActif: boolean; casLus: number; nouvelles: number; misesAJour: number; rattachees: number; erreurs: string[] }
export interface AgentImporte { ligne: number; statut: "CREE" | "EXISTANT" | "ERREUR"; nom?: string; prenom?: string; telephone?: string; zone?: string; message?: string }
/** Équipe demandée par les colonnes equipe;fonction de l'import (14/12/2026). */
export interface EquipeImportee { repere: string; statut: "CREEE" | "EXISTANTE" | "ERREUR"; message?: string; composee?: EquipeComposee }
export interface ResultatImportAgents { crees: number; existants: number; erreurs: number; lignes: AgentImporte[]; equipes?: EquipeImportee[] }
/** Ligne du compte rendu d'import des comptes web ; motDePasse n'est présent que s'il a été tiré au hasard (montré une fois). */
export interface CompteImporte { ligne: number; statut: "CREE" | "EXISTANT" | "ERREUR"; login: string; nom?: string; prenom?: string; role?: string; zone?: string; motDePasse?: string; message?: string }
export interface ResultatImportComptes { crees: number; existants: number; erreurs: number; lignes: CompteImporte[] }
/** Compte de tablette créé à l'entrée dans l'équipe : le mot de passe n'est montré qu'une fois. */
export interface CompteGenere { utilisateurId: number; login: string; motDePasse: string; role: Role; nom: string; prenom?: string; telephone?: string; cswebErreur?: string }
export interface EquipeComposee { equipe: Equipe; comptes: CompteGenere[] }
export interface Membre {
  utilisateurId: number; agentTerrainId?: number; login: string; role: Role; nom: string; prenom?: string; telephone?: string; email?: string;
  actif: boolean; cswebSynchroLe?: string; cswebErreur?: string; derniereConnexion?: string; creeLe: string; nbIlots: number;
  /** Code à 4 chiffres de la tablette : renvoyé aux superviseurs seulement ; absent pour un compte créé avant sa conservation. */
  motDePasse?: string | null;
}
export interface Ilot {
  id: number; preZdCode: string; numero: string; agentId?: number; agentLogin?: string; agentNom?: string;
  statut: StatutIlot; structuresAttendues?: number; affecteLe?: string;
}
export interface Paquet {
  id: number; type: TypePaquet; communeCode: string; preZdCode?: string; ilotNumero?: string; version: number;
  nomFichier: string; tailleOctets: number; md5: string; sha256: string; zoneTamponM?: number; statut: StatutPaquet;
  cheminCsweb?: string; commentaire?: string; creePar: string; creeLe: string; publiePar?: string; publieLe?: string;
  depotCsweb: EtatDepot; depotErreur?: string; deposeLe?: string;
}
export interface Zd { numero: string; ilots: string[]; menages?: number; population?: number }
/** Découpage d'une commune en ZD par une équipe (îlots en code complet : code CSWeb de la pré-ZD + numéro d'îlot). */
export interface Decoupage {
  id: number; communeCode: string; communeNom?: string; equipeCode?: string; preZds: string[]; version: number; statut: StatutDecoupage;
  source: "WEB" | "TABLETTE"; soumisPar: string; soumisLe: string; decidePar?: string; decideLe?: string; commentaire?: string;
  motifRejet?: string; anomalies?: string; zds: Zd[];
}
/** Clôture d'une pré-ZD saisie par le chef sur la tablette. */
export interface CloturePreZd { cloturee: boolean; le?: string; par?: string; ilots?: number; unites?: number; menages?: number }
export interface AvancementEquipe {
  equipeId: number; equipeCode: string; phase: number; equipeNom: string; regionCode?: string; districtCode?: string; chef?: string; nbAgents: number;
  nbCommunes: number; nbPreZd: number; preZdEnCours: number; preZdSoumises: number; preZdValidees: number;
  nbIlots: number; ilotsAffectes: number; ilotsTermines: number; tauxAvancement: number;
  structuresCollectees?: number; menagesCollectes?: number; derniereSynchro?: string;
}
export interface AvancementAgent {
  agentId: number; login: string; nom: string; equipeId: number; equipeCode?: string; regionCode?: string; districtCode?: string;
  nbIlots: number; ilotsTermines: number; structures?: number; menages?: number; joursActifs?: number; menagesParJour?: number; derniereSynchro?: string;
}
export interface Calendrier {
  dateDebut?: string; dureeJours: number; jourN?: number; dateFinPrevue?: string;
  zdMenagesMin: number; zdMenagesMax: number; joursSansDonnees: number; sourceBreakout: boolean; sourceJour: boolean;
}
export type TypeAnomalie = "PREZD_SANS_CARTE" | "PREZD_SANS_DONNEES" | "ILOT_TERMINE_SANS_STRUCTURE" | "MENAGES_SUPERIEURS" | "MENAGES_INFERIEURS"
  | "STRUCTURES_SANS_GPS" | "STRUCTURES_HORS_PREZD" | "DOUBLONS" | "ZD_HORS_FOURCHETTE" | "TABLETTE_SANS_SYNCHRO"
  | "COMMUNE_SANS_CARTE" | "COMMUNE_NON_AFFECTEE" | "LIMITE_TROP_DETAILLEE";
export interface Anomalie {
  type: TypeAnomalie; libelle: string; regionCode?: string; districtCode?: string; communeCode?: string; communeNom?: string;
  preZdCode?: string; equipeCode?: string; agent?: string; valeur?: number; detail?: string;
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
  ADMIN: "Administrateur", SUPERVISEUR_NATIONAL: "Superviseur national", SUPERVISEUR_REGIONAL: "Superviseur régional",
  SUPERVISEUR_DEPARTEMENTAL: "Superviseur départemental", CONTROLEUR: "Contrôleur", CHEF_EQUIPE: "Chef d'équipe", AGENT: "Agent cartographe",
  GEOMATICIEN: "Géomaticien",
};
export interface Carte { id: number; nomFichier: string; version: number; tailleOctets: number; statut: StatutPaquet; publieLe?: string; zoneTamponM?: number }
export interface EquipeAffectee { id: number; code: string; nom: string; chef?: string; nbAgents: number; preZd: string[] }
export interface DetailPreZd {
  code: string; numero: string; statut: StatutPreZd; equipeId?: number; equipeCode?: string; nbIlots: number; ilotsAffectes: number;
  ilotsTermines: number; nbAgents: number; menagesEstimes?: number; raster?: Carte; donneesRecues: boolean; structures?: number;
  menages?: number; derniereMaj?: string; derniereSynchro?: string; retard: boolean; alerte?: string;
}
export interface DetailCommune {
  code: string; nom: string; milieu?: string; populationProjetee?: number; districtCode: string; districtNom?: string; regionCode?: string; regionNom?: string;
  equipes: EquipeAffectee[]; vecteur?: Carte; nbPreZd: number; preZdAffectees: number; preZdAvecCarte: number; preZdAvecDonnees: number;
  preZdValidees: number; preZdEnRetard: number; menagesEstimes?: number; menagesListes?: number; structuresListees?: number;
  sourceBreakout: boolean; sourceSynchro: boolean; preZd: DetailPreZd[];
}
export type Feu = "VERT" | "ORANGE" | "ROUGE";
export type EtatControle = "OK" | "ATTENTION" | "MANQUE";
export interface ControlePreparation { cle: string; libelle: string; etat: EtatControle; detail?: string; elements: string[] }
/** Contrôle « prêt pour le terrain » d'une commune. */
export interface PreparationCommune {
  code: string; nom: string; districtCode: string; regionCode?: string; feu: Feu; nbManques: number; nbReserves: number; controles: ControlePreparation[];
}
export interface AvancementTerritoire {
  regionCode: string; regionNom: string; districtCode?: string; districtNom?: string; superviseur?: string; nbEquipes: number;
  nbCommunes: number; communesAffectees: number; nbPreZd: number; preZdAffectees: number; preZdAvecCarte: number; preZdAvecDonnees: number;
  preZdValidees: number; tablettesSansSynchro?: number; nbTablettes: number; tauxAvancement: number;
  nbIlots: number; ilotsTermines: number; menagesEstimes?: number; menagesListes?: number; structuresListees?: number;
  rythmeMenagesParJour?: number; dateFinProjetee?: string;
}
export const LIBELLES_PREZD: Record<StatutPreZd, string> = {
  A_AFFECTER: "À affecter", AFFECTEE: "Affectée", EN_COURS: "En cours",
  DECOUPAGE_SOUMIS: "Découpage soumis", VALIDEE: "Validée",
};
export const LIBELLES_ILOT: Record<StatutIlot, string> = { A_FAIRE: "À faire", EN_COURS: "En cours", TERMINE: "Terminé" };

// ---------------------------------------------------------------- carte en cascade
export type SituationCarte = "SANS_DECOUPAGE" | "NON_AFFECTEE" | "PARTIELLE" | "AFFECTEE" | "EN_COURS" | "TERMINEE";
export type NiveauCarte = "region" | "district" | "commune" | "prezd";
export interface UniteCarte {
  niveau: NiveauCarte; code: string; nom: string; parentCode?: string; situation: SituationCarte;
  nbPreZd: number; preZdAffectees: number; preZdEnCours: number; preZdTerminees: number; nbIlots: number; ilotsTermines: number;
  structures: number; menages: number; tauxAvancement: number; derniereDonnee?: string; avecGeometrie: boolean; equipes: string[]; zdPrevues: number;
  /** Part des pré-ZD avec données reçues, en % (choroplèthe, sprint G8). */
  tauxDonnees: number;
}
export interface NiveauCarteVue {
  niveau: NiveauCarte; parentNiveau?: NiveauCarte; parentCode?: string; parentNom: string; unites: UniteCarte[]; geojson: string;
  sourceBreakout: boolean; demo: boolean; fokontanyGeojson?: string | null;
}
export type SourceConcessions = "BREAKOUT" | "SIG" | "DEMO" | "AUCUNE";
export interface ResultatImportSig {
  commune: string; communeNom: string; fokontany: number; preZd: number; ilots: number; batiments: number; limitesPubliees: number; avertissements: string[];
  /** false : rien n'a été écrit, des îlots déjà entamés changeraient de limite ; relancer avec confirmer après accord. */
  applique: boolean; ilotsEntames: IlotEntame[];
}
export interface IlotEntame { preZd: string; ilot: string; statut: string; equipe?: string; reprisParTablette: boolean }
export interface Repartition { cle: string; libelle: string; nombre: number }
export interface VolumeJour { jour: string; structures: number; menages: number }
export interface TableauPreZd {
  unite: UniteCarte; communeNom: string; districtNom?: string; regionNom?: string; equipeCode?: string; equipeNom?: string; statut: StatutPreZd;
  menagesEstimes?: number; populationEstimee?: number; concessions: number; batiments: number; infrastructures: number; sitesSansAbri: number;
  pointsASupprimer: number; menages: number; personnes: number; parType: Repartition[]; parAgent: Repartition[]; parIlot: Repartition[];
  parJour: VolumeJour[]; ilotsGeojson: string; limiteGeojson?: string; carteDisponible: boolean; sourceBreakout: boolean; demo: boolean;
  source: SourceConcessions;
}
export interface Concession {
  cle: string; preZdCode: string; ilotNumero?: string; numero?: number; type: number; typeLibelle: string; latitude: number; longitude: number;
  precisionGps?: number; forme?: string; etages?: string; occupation?: string; usageLocal?: string; nbLocaux?: number; nbMenages?: number;
  nbPersonnes?: number; agentLogin?: string; agentNom?: string; chefLogin?: string; dateReleve?: string; details: Record<string, string | number>;
}
export interface FondRaster { format: string; emprise: number[]; zoomMin: number; zoomMax: number; tuiles: string }

// ---------------------------------------------------------------- signalements (sprint G5)
export type CategorieSignalement = "CARTE_ABSENTE" | "CARTE_ILLISIBLE" | "LIMITE_ERRONEE" | "LOCALITE_MANQUANTE" | "TABLETTE" | "SYNCHRONISATION" | "AUTRE";
export type ResponsableSignalement = "NON_AFFECTE" | "LABO_SIG" | "CELLULE_CARTO" | "INFORMATIQUE";
export type StatutSignalement = "A_TRAITER" | "EN_COURS" | "RESOLU" | "REJETE";
export type PrioriteSignalement = "BASSE" | "NORMALE" | "HAUTE";
export const LIBELLES_CATEGORIE: Record<CategorieSignalement, string> = {
  CARTE_ABSENTE: "Carte absente sur la tablette", CARTE_ILLISIBLE: "Carte illisible ou décalée", LIMITE_ERRONEE: "Limite de pré-ZD erronée",
  LOCALITE_MANQUANTE: "Localité ou fokontany manquant", TABLETTE: "Tablette (matériel, appli)", SYNCHRONISATION: "Synchronisation", AUTRE: "Autre",
};
export const LIBELLES_RESPONSABLE: Record<ResponsableSignalement, string> = { NON_AFFECTE: "Non affecté", LABO_SIG: "Labo SIG", CELLULE_CARTO: "Cellule cartographie", INFORMATIQUE: "Informatique" };
export const LIBELLES_STATUT_SIGNALEMENT: Record<StatutSignalement, string> = { A_TRAITER: "À traiter", EN_COURS: "En cours", RESOLU: "Résolu", REJETE: "Rejeté" };
export const LIBELLES_PRIORITE: Record<PrioriteSignalement, string> = { BASSE: "Basse", NORMALE: "Normale", HAUTE: "Haute" };
export interface CommentaireSignalement { id: number; auteur: string; role?: string; texte: string; le: string }
export interface Signalement {
  id: number; categorie: CategorieSignalement; titre: string; description?: string; communeCode?: string; communeNom?: string; districtCode?: string;
  preZdCode?: string; equipeId?: number; equipeCode?: string; responsable: ResponsableSignalement; statut: StatutSignalement; priorite: PrioriteSignalement;
  photo: boolean; creePar: string; creeParRole?: string; creeLe: string; modifieLe: string; prisEnChargePar?: string; resoluLe?: string; reponse?: string;
  ancienneteJours: number; commentaires: CommentaireSignalement[];
}
export interface CompteurDistrictSignalements { districtCode: string; districtNom: string; regionCode?: string; ouverts: number; ancienneteMax: number }
export interface SyntheseSignalements {
  aTraiter: number; enCours: number; resolus: number; rejetes: number; plusDe7Jours: number;
  parResponsable: Record<string, number>; parDistrict: CompteurDistrictSignalements[];
}
export interface SignalementSaisi {
  categorie: CategorieSignalement; titre: string; description?: string; communeCode?: string; preZdCode?: string; equipeId?: number; priorite?: PrioriteSignalement;
}
export interface TraitementSignalement { responsable?: ResponsableSignalement; statut?: StatutSignalement; priorite?: PrioriteSignalement; reponse?: string }

// ---------------------------------------------------------------- alertes métier (sprint G6)
export interface AlerteEnvoyee {
  id: number; type: "RETARD_DISTRICT" | "RESUME_QUOTIDIEN" | "TEST"; regionCode?: string; districtCode?: string; districtNom?: string; sujet: string; texte: string;
  destinataires?: string; canaux?: string; statut: "ENVOYEE" | "SANS_CANAL" | "ECHEC"; erreur?: string; nbAnomalies: number; envoyeLe: string;
}
export interface ReglesAlertes {
  actif: boolean; types: string[]; rappelHeures: number; resumeHeure: number; fuseau: string; canauxActifs: string[]; destinatairesNationaux: string[];
  superviseursAvecCourriel: number; superviseursSansCourriel: number;
}
export interface BilanAlertes { envoyees: number; sansCanal: number; echecs: number; alertes: AlerteEnvoyee[] }

// ---------------------------------------------------------------- appareils des tablettes (sprint G7)
export interface AppareilTablette {
  login: string; nom: string; role: Role; equipeCode?: string; districtCode?: string; regionCode?: string; appareils: string[]; appareilCourant?: string;
  nbAppareils: number; partageAvec: string[]; premiereSynchro?: string; derniereSynchro?: string; nbSynchros: number; version?: string; aJour?: boolean | null;
}
export interface TableauAppareils {
  source: "NON_CONFIGUREE" | "DISPONIBLE" | "VUE_ABSENTE" | "PANNE"; versionAttendue?: string; tablettes: number; jamaisSynchronisees: number;
  changementsAppareil: number; appareilsPartages: number; versionsInconnues: number; enRetardDeMiseAJour: number; lignes: AppareilTablette[];
}

// ---------------------------------------------------------------- ZD validées (sprint G11)
/** Périmètre d'un export de ZD : commune, district ou région (le premier renseigné l'emporte). */
export interface FiltreZd { commune?: string; district?: string; region?: string }
/** Commune dont le découpage en ZD est validé, téléchargeable en un dossier (GeoJSON, shapefile, correspondance, îlots). */
export interface CommuneValidee {
  code: string; nom: string; districtCode?: string; districtNom?: string; regionCode?: string; regionNom?: string; equipeCode?: string;
  zd: number; preZd: number; ilots: number; sansGeometrie: number; menages: number; population: number; version: number; validePar?: string; valideLe?: string;
}
export interface ZdValidee {
  preZds: string[]; numero: string; codeZd: string; communeCode: string; communeNom: string; districtNom?: string; regionNom?: string; equipeCode?: string;
  ilots: string[]; menages?: number; population?: number; version: number; validePar?: string; valideLe?: string; geometrie: boolean;
}
export interface SyntheseExportStructures {
  structures: number; menages: number; personnes: number; communes: number; preZd: number; premierReleve?: string; dernierReleve?: string;
  parType: Record<string, number>; sources: string[];
}
export interface Visite {
  id: number; equipeId: number; equipeCode?: string; preZdCode?: string | null; dateVisite: string; controleurLogin: string; controleurNom?: string;
  ilotsVerifies: string[]; structuresVerifiees?: number | null; conforme?: boolean | null; constats: string; recommandations?: string | null; creeLe: string; modifieLe?: string;
}
export interface VisiteSaisie { equipeId: number; preZdCode?: string | null; dateVisite: string; ilotsVerifies: string[]; structuresVerifiees?: number | null; conforme?: boolean | null; constats: string; recommandations?: string | null }
export type TypeEquipement = "TABLETTE" | "POWER_BANK" | "GPS" | "CARTE_SIM" | "CHARGEUR" | "AUTRE";
export type EtatEquipement = "EN_STOCK" | "REMIS" | "EN_PANNE" | "PERDU" | "RETIRE";
export type TypeMouvement = "ENTREE" | "REMISE" | "RETOUR" | "PANNE" | "REPARATION" | "PERTE" | "RETRAIT";
export const LIBELLES_TYPE_EQUIPEMENT: Record<TypeEquipement, string> = { TABLETTE: "Tablette", POWER_BANK: "Power bank", GPS: "GPS", CARTE_SIM: "Carte SIM", CHARGEUR: "Chargeur", AUTRE: "Autre" };
export const LIBELLES_ETAT_EQUIPEMENT: Record<EtatEquipement, string> = { EN_STOCK: "En stock", REMIS: "Remis", EN_PANNE: "En panne", PERDU: "Perdu", RETIRE: "Retiré" };
export const LIBELLES_MOUVEMENT: Record<TypeMouvement, string> = { ENTREE: "Entrée au registre", REMISE: "Remise", RETOUR: "Retour", PANNE: "Panne", REPARATION: "Réparation", PERTE: "Perte", RETRAIT: "Retrait" };
export interface Equipement {
  id: number; type: TypeEquipement; numeroSerie: string; modele?: string; identifiantAppareil?: string; etat: EtatEquipement;
  agentTerrainId?: number; detenteur?: string; detenteurLogin?: string; equipeId?: number; equipeCode?: string; regionCode?: string; districtCode?: string;
  remisLe?: string; commentaire?: string; creeLe: string; creePar?: string;
}
export interface EquipementSaisi { type: TypeEquipement; numeroSerie: string; modele?: string; identifiantAppareil?: string; regionCode?: string; districtCode?: string; commentaire?: string }
export interface MouvementSaisi { type: TypeMouvement; agentTerrainId?: number | null; equipeId?: number | null; commentaire?: string }
export interface MouvementEquipement { id: number; type: TypeMouvement; agentTerrainId?: number; agent?: string; equipeId?: number; equipeCode?: string; faitLe: string; faitPar: string; commentaire?: string }
export interface SyntheseMateriel { total: number; parType: Record<string, number>; parEtat: Record<string, number>; tablettesSansIdentifiant: number; lignes: Equipement[] }
export interface EquipementImporte { ligne: number; etat: "CREE" | "EXISTANT" | "ERREUR"; numeroSerie: string; message?: string }
export interface ResultatImportMateriel { crees: number; existants: number; erreurs: number; lignes: EquipementImporte[] }
export type TypeLocalite = "VILLAGE" | "HAMEAU" | "QUARTIER" | "AUTRE";
export const LIBELLES_TYPE_LOCALITE: Record<TypeLocalite, string> = { VILLAGE: "Village", HAMEAU: "Hameau", QUARTIER: "Quartier", AUTRE: "Autre" };
export interface Localite { id?: number; preZdCode?: string; nom: string; type: TypeLocalite; menagesEstimes?: number | null; longitude?: number | null; latitude?: number | null; source?: "SAISIE" | "IMPORT" | "SIG"; ordre?: number }
export interface LocaliteImportee { ligne: number; etat: "OK" | "ERREUR"; preZd: string; nom: string; message?: string }
export interface ResultatImportLocalites { preZd: number; localites: number; erreurs: number; lignes: LocaliteImportee[] }
export interface ApercuPhaseFormation { equipes: number; comptes: number; communesAffectees: number; preZdAffectees: number; ilotsAffectes: number; decoupages: number; codesEquipes: string[] }
export interface BilanPhaseFormation { touche: ApercuPhaseFormation; archive: string; closLe: string; closPar: string }
export interface FiltreExportStructures { region?: string; district?: string; commune?: string; du?: string; au?: string }
export interface SyntheseZd { zd: number; preZd: number; communes: number; sansGeometrie: number; menages: number; population: number; lignes: ZdValidee[] }
/** Rapport de coordination archivé (sprint G9). */
export interface Rapport { id: number; type: "HEBDOMADAIRE"; titre: string; regionCode?: string | null; periodeDu: string; periodeAu: string; genereLe: string; generePar?: string; tailleOctets: number }

/** Réglages de la plateforme modifiables sur le web (administrateur). */
export interface Parametres { phaseParDefaut: number; phaseParDefautLibelle: string; modifieLe: string | null; modifiePar: string | null }

/** Relecture des tablettes dans CSWeb : ZD soumises (découpages reçus) et clôtures de pré-ZD. */
export interface Remontee { le: string; cswebActif: boolean; equipes: number; decoupagesRecus: number; clotures: number; erreurs: string[] }
