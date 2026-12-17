package mg.instat.rgph4.application.dto;

import mg.instat.rgph4.domain.entity.*;


import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Réponses de l'API. */
public final class Vues {
    private Vues() {}

    /** roles = codes des rôles supplémentaires (table roles) ; permissions = union des permissions effectives (renseignée pour /me). */
    public record UtilisateurVue(Long id, String login, String nom, String prenom, String telephone, String email,
                                 Role role, Long equipeId, String equipeCode, Integer phase, String regionCode, String districtCode, boolean actif,
                                 Instant cswebSynchroLe, String cswebErreur, Instant derniereConnexion, String motDePasseTablette,
                                 boolean motDePasseAChanger, Instant verrouilleJusquA, List<String> roles, List<String> permissions) {}

    /** Matrice des droits (modèle KATS) : catalogue des permissions par domaine, rôles avec leurs permissions et nombre de comptes. */
    public record PermissionVue(String code, String domaine, String domaineLibelle, String libelle, boolean sensible, boolean verrouillee) {}
    public record RoleVue(Long id, String code, String libelle, String description, boolean systeme, int comptes, List<String> permissions) {}
    public record ChangementDroitsVue(Instant date, String par, String action, String cible, Map<String, Object> details) {}
    public record MatriceDroitsVue(List<PermissionVue> permissions, List<RoleVue> roles, List<ChangementDroitsVue> journal) {}
    /** Sprint G17 : réponse à « mot de passe oublié » (jamais d'indication sur l'existence du compte). */
    public record DemandeReinitialisation(boolean courrielDisponible, String message) {}
    public record JetonReinitialisationVue(boolean valide, String login, Instant expireLe) {}
    /** Compte de tablette recréé dans CSWeb : le code à 4 chiffres n'est montré qu'une fois. */
    public record CompteTablette(UtilisateurVue utilisateur, String motDePasse) {}

    public record Jetons(String jetonAcces, String jetonRafraichissement, String type, long expireDans, UtilisateurVue utilisateur) {}

    /** Un cas CSPro écrit (ou à écrire) par la plateforme dans un dictionnaire de CSWeb. */
    public record CasCswebVue(String dictionnaire, String cle, String libelle, String preZdCode, boolean actif, boolean supprime,
                              int version, int envoyeVersion, java.time.Instant envoyeLe, String erreur) {
        public static CasCswebVue de(mg.instat.rgph4.domain.entity.CasCsweb c) {
            return new CasCswebVue(c.getDictionnaire(), c.getCle(), c.getLibelle(), c.getPreZdCode(), c.isActif(), c.isSupprime(),
                    c.getVersion(), c.getEnvoyeVersion(), c.getEnvoyeLe(), c.getErreur());
        }
    }

    public record EquipeVue(Long id, String code, int phase, String univers, String nom, String regionCode, String districtCode, boolean actif,
                            String chef, int nbAgents, List<String> communes, int nbPreZd) {}

    public record CommuneVue(String code, String nom, String districtCode, String districtNom, String regionCode, String regionNom,
                             String milieu, Integer populationProjetee, List<String> equipes, long nbPreZd, long preZdAffectees, long preZdIntrantsComplets, boolean carteCommune) {
        /** La commune a sa carte (map_ccccc.mbtiles) et toutes ses pré-ZD ont leur carte, leur limite et les limites de leurs îlots. */
        @com.fasterxml.jackson.annotation.JsonProperty("intrantsComplets")
        public boolean intrantsComplets() { return mg.instat.rgph4.domain.service.IntrantsPreZd.communeComplete(carteCommune, nbPreZd, preZdIntrantsComplets); }
        /** NON_AFFECTEE, PARTIELLE ou COMPLETE : décide de l'écran ouvert au clic sur la commune. */
        @com.fasterxml.jackson.annotation.JsonProperty("situation")
        public String situation() { return preZdAffectees == 0 && equipes.isEmpty() ? "NON_AFFECTEE" : preZdAffectees < nbPreZd ? "PARTIELLE" : "COMPLETE"; }
    }

    /** Pré-ZD avec son territoire et l'état de ses fichiers dans CSWeb (carte, limite, limites d'îlots). */
    public record PreZdVue(String code, String codeCsweb, String communeCode, String communeNom, String districtCode, String districtNom,
                           String regionCode, String regionNom, String numero, Integer populationEstimee,
                           Integer menagesEstimes, Long equipeId, String equipeCode, StatutPreZd statut,
                           int nbIlots, int nbIlotsAffectes, int nbIlotsTermines, int nbIlotsAvecGeojson, Integer versionRaster,
                           CarteVue carte, CarteVue limite, boolean avecLimite, SuiviLimites suiviLimites, int nbLocalites, ClotureVue cloture) {}
    /**
     * Limites envoyées dans les cas CSPro (14/12/2026) : date de la dernière mise à jour en base (pré-ZD, îlots), version du cas REF_PREZD
     * (voulue / envoyée), cas ILOT envoyés, en attente, en erreur, et îlots repris par la tablette (validés ou redessinés : plus réécrits).
     */
    public record SuiviLimites(Instant limiteMajLe, Instant ilotsMajLe, Integer refPrezdVersion, Integer refPrezdEnvoyee, Instant refPrezdEnvoyeLe,
                               String refPrezdErreur, int ilotsCas, int ilotsEnAttente, int ilotsEnErreur, int ilotsRepris, Instant ilotsEnvoyesLe) {}
    /** Clôture de la pré-ZD saisie par le chef sur la tablette (REF_PREZD, RP_CLOT*). */
    public record ClotureVue(boolean cloturee, Instant le, String par, Integer ilots, Integer unites, Integer menages) {}

    /** Résultat d'un dépôt de fichiers pour une pré-ZD. */
    /** depotCsweb : DEPOSE si le fichier a atteint CSWeb pendant la requête, sinon EN_ATTENTE/ECHEC (relance automatique). */
    /** Résultat d'un rapprochement avec le dossier de fichiers de CSWeb (fichiers copiés à la main dans map/ ou lim/). */
    /** Relecture des tablettes dans CSWeb : ZD soumises (découpages reçus) et clôtures de pré-ZD. */
    public record Remontee(Instant le, boolean cswebActif, int equipes, int decoupagesRecus, int clotures, List<String> erreurs) {}
    public record Rapprochement(Instant le, boolean cswebLisible, int examines, int nouveaux, int inchanges, List<String> enregistres, List<String> ignores, List<String> erreurs) {}

    public record FichierDepose(Long id, String nomOrigine, TypePaquet type, String ilotNumero, String cheminCsweb, int version, long tailleOctets, String md5,
                                String remplace, EtatDepot depotCsweb, String depotErreur) {
        public FichierDepose avec(PaquetCarte p) {
            return new FichierDepose(id, nomOrigine, type, ilotNumero, cheminCsweb, version, tailleOctets, md5, remplace, p.getDepotCsweb(), p.getDepotErreur());
        }
    }

    /** Personne du vivier des agents de terrain ; equipe* renseignés quand elle est membre d'une équipe. */
    public record AgentTerrainVue(Long id, String nom, String prenom, String telephone, String email, String regionCode, String districtCode,
                                  boolean disponible, Long utilisateurId, String login, Role role, Long equipeId, String equipeCode, String matricule,
                                  Integer noteQcm, Integer nbQuestionsQcm, Integer pourcentageQcm, Integer nbEpreuvesQcm) {}

    /** Une ligne du compte rendu d'import du vivier : CREE, EXISTANT (coordonnées mises à jour) ou ERREUR. */
    public record AgentImporte(int ligne, String statut, String nom, String prenom, String telephone, String zone, String message) {}

    /** Équipe demandée par les colonnes equipe;fonction de l'import : statut CREEE, EXISTANTE (import rejoué) ou ERREUR. */
    public record EquipeImportee(String repere, String statut, String message, EquipeComposee composee) {}

    public record ResultatImportAgents(int crees, int existants, int erreurs, List<AgentImporte> lignes, List<EquipeImportee> equipes) {
        public ResultatImportAgents(int crees, int existants, int erreurs, List<AgentImporte> lignes) { this(crees, existants, erreurs, lignes, List.of()); }
    }

    /** Une ligne du compte rendu d'import des comptes (fichier à la manière de Kairos) : CREE, EXISTANT (mis à jour) ou ERREUR.
     *  motDePasse n'est renseigné que s'il a été tiré au hasard par l'import (colonne vide) : il n'est montré qu'une fois. */
    public record CompteImporte(int ligne, String statut, String login, String nom, String prenom, String role, String zone, String motDePasse, String message) {}

    public record ResultatImportComptes(int crees, int existants, int erreurs, List<CompteImporte> lignes) {}

    /** Compte de tablette créé à l'entrée dans une équipe. Le code est aussi gardé pour les superviseurs (MembreVue.motDePasse). */
    public record CompteGenere(Long utilisateurId, String login, String motDePasse, Role role, String nom, String prenom, String telephone, String cswebErreur) {}

    public record EquipeComposee(EquipeVue equipe, List<CompteGenere> comptes) {}

    /** Membre d'une équipe : identité, compte de tablette et activité. */
    public record MembreVue(Long utilisateurId, Long agentTerrainId, String login, Role role, String nom, String prenom, String telephone, String email,
                            boolean actif, Instant cswebSynchroLe, String cswebErreur, Instant derniereConnexion, Instant creeLe, int nbIlots,
                            String motDePasse) {}

    public record IlotVue(Long id, String preZdCode, String numero, Long agentId, String agentLogin, String agentNom,
                          StatutIlot statut, Integer structuresAttendues, Instant affecteLe) {}

    public record PaquetVue(Long id, TypePaquet type, String communeCode, String preZdCode, String ilotNumero, int version, String nomFichier,
                            long tailleOctets, String md5, String sha256, Integer zoneTamponM, StatutPaquet statut,
                            String cheminCsweb, String commentaire, String creePar, Instant creeLe,
                            String publiePar, Instant publieLe, EtatDepot depotCsweb, String depotErreur, Instant deposeLe) {
        public static PaquetVue de(PaquetCarte p) {
            return new PaquetVue(p.getId(), p.getType(), p.getCommuneCode(), p.getPreZdCode(), p.getIlotNumero(), p.getVersion(),
                    p.getNomFichier(), p.getTailleOctets(), p.getMd5(), p.getSha256(), p.getZoneTamponM(), p.getStatut(),
                    p.getCheminCsweb(), p.getCommentaire(), p.getCreePar(), p.getCreeLe(), p.getPubliePar(), p.getPublieLe(),
                    p.getDepotCsweb(), p.getDepotErreur(), p.getDeposeLe());
        }
    }

    public record ZdVue(String numero, List<String> ilots, Integer menages, Integer population) {}

    /** Découpage d'une commune en ZD par une équipe ; preZds = pré-ZD de la commune tenues par l'équipe. */
    public record DecoupageVue(Long id, String communeCode, String communeNom, String equipeCode, List<String> preZds, int version, StatutDecoupage statut,
                               String source, String soumisPar, Instant soumisLe, String decidePar, Instant decideLe,
                               String commentaire, String motifRejet, String anomalies, List<ZdVue> zds) {}

    public record AvancementEquipe(Long equipeId, String equipeCode, int phase, String equipeNom, String regionCode, String districtCode, String chef,
                                   int nbAgents, int nbCommunes, int nbPreZd, int preZdEnCours, int preZdSoumises,
                                   int preZdValidees, int nbIlots, int ilotsAffectes, int ilotsTermines,
                                   double tauxAvancement, Long structuresCollectees, Long menagesCollectes,
                                   Instant derniereSynchro) implements java.io.Serializable {}

    public record AvancementAgent(Long agentId, String login, String nom, Long equipeId, String equipeCode, String regionCode, String districtCode,
                                  int nbIlots, int ilotsTermines, Long structures, Long menages, Integer joursActifs, Double menagesParJour,
                                  Instant derniereSynchro) implements java.io.Serializable {}

    /** Calendrier du test (jour N) et seuils des contrôles, pour l'affichage. */
    public record Calendrier(java.time.LocalDate dateDebut, int dureeJours, Integer jourN, java.time.LocalDate dateFinPrevue,
                             int zdMenagesMin, int zdMenagesMax, int joursSansDonnees, boolean sourceBreakout, boolean sourceJour) implements java.io.Serializable {}

    /** Une anomalie détectée par les contrôles automatiques (liste inspirée des rapports du PIGOR). */
    public record Anomalie(String type, String libelle, String regionCode, String districtCode, String communeCode, String communeNom,
                           String preZdCode, String equipeCode, String agent, Long valeur, String detail) implements java.io.Serializable {}

    public record CarteVue(Long id, String nomFichier, int version, long tailleOctets, StatutPaquet statut, Instant publieLe, Integer zoneTamponM) {
        public static CarteVue de(PaquetCarte p) {
            return p == null ? null : new CarteVue(p.getId(), p.getNomFichier(), p.getVersion(), p.getTailleOctets(), p.getStatut(), p.getPublieLe(), p.getZoneTamponM());
        }
    }

    public record EquipeAffectee(Long id, String code, String nom, String chef, int nbAgents, List<String> preZd) {}

    /** Une ligne du détail de commune : la pré-ZD, sa carte, les données arrivées dans CSWeb. */
    public record DetailPreZd(String code, String numero, StatutPreZd statut, Long equipeId, String equipeCode,
                              int nbIlots, int ilotsAffectes, int ilotsTermines, int nbAgents, Integer menagesEstimes,
                              CarteVue raster, boolean donneesRecues, Long structures, Long menages, Instant derniereMaj,
                              Instant derniereSynchro, boolean retard, String alerte) {}

    public record DetailCommune(String code, String nom, String milieu, Integer populationProjetee, String districtCode, String districtNom,
                                String regionCode, String regionNom, List<EquipeAffectee> equipes, CarteVue vecteur,
                                int nbPreZd, int preZdAffectees, int preZdAvecCarte, int preZdAvecDonnees, int preZdValidees,
                                int preZdEnRetard, Integer menagesEstimes, Long menagesListes, Long structuresListees,
                                boolean sourceBreakout, boolean sourceSynchro, List<DetailPreZd> preZd) {}

    /** Avancement d'une région (districtCode null) ou d'un district. */
    public record AvancementTerritoire(String regionCode, String regionNom, String districtCode, String districtNom,
                                       String superviseur, int nbEquipes, int nbCommunes, int communesAffectees,
                                       int nbPreZd, int preZdAffectees, int preZdAvecCarte, int preZdAvecDonnees,
                                       int preZdValidees, Integer tablettesSansSynchro, int nbTablettes,
                                       int nbIlots, int ilotsTermines, Integer menagesEstimes, Long menagesListes, Long structuresListees,
                                       Double rythmeMenagesParJour, java.time.LocalDate dateFinProjetee,
                                       double tauxAvancement) implements java.io.Serializable {}

    public record Synthese(int nbEquipes, int nbCommunes, int nbCommunesAffectees, int nbPreZd, int preZdAffectees,
                           int preZdValidees, int decoupagesEnAttente, int nbIlots, int ilotsTermines,
                           int paquetsPublies, double tauxAvancement, boolean sourceBreakout) implements java.io.Serializable {}

    // ---------------------------------------------------------------- rapport de coordination (sprint G9)
    public record RapportVue(Long id, String type, String titre, String regionCode, java.time.LocalDate periodeDu, java.time.LocalDate periodeAu,
                             Instant genereLe, String generePar, long tailleOctets) {}
    /** Contenu complet du rapport hebdomadaire, mis en page par le rédacteur PDF. */
    public record RapportHebdo(String titre, String perimetre, java.time.LocalDate periodeDu, java.time.LocalDate periodeAu, Instant genereLe,
                               String generePar, Calendrier calendrier, Synthese synthese, List<AvancementTerritoire> territoires,
                               List<AvancementEquipe> equipesEnRetard, Map<String, Long> anomaliesParType, List<Anomalie> anomalies,
                               SyntheseSignalements signalements, Double rythmeMenagesParJour, java.time.LocalDate dateFinProjetee,
                               List<String> pointsAttention) {}

    // ---------------------------------------------------------------- prêt pour le terrain (sprint G1)
    /** Feu de préparation d'une commune : VERT = tout est en place, ORANGE = réserves, ROUGE = un prérequis manque. */
    public enum Feu { VERT, ORANGE, ROUGE }
    public enum EtatControle { OK, ATTENTION, MANQUE }
    /** Un prérequis vérifié : équipe, comptes CSWeb, cartes, limites, carte de commune, synchronisation des tablettes. */
    public record ControlePreparation(String cle, String libelle, EtatControle etat, String detail, List<String> elements) {}
    public record PreparationCommune(String code, String nom, String districtCode, String regionCode, Feu feu, int nbManques, int nbReserves,
                                     List<ControlePreparation> controles) {}

    // ---------------------------------------------------------------- signalements (sprint G5)
    public record CommentaireVue(Long id, String auteur, String role, String texte, Instant le) {}
    public record SignalementVue(Long id, Signalement.Categorie categorie, String titre, String description, String communeCode, String communeNom,
                                 String districtCode, String preZdCode, Long equipeId, String equipeCode, Signalement.Responsable responsable,
                                 Signalement.Statut statut, Signalement.Priorite priorite, boolean photo, String creePar, String creeParRole,
                                 Instant creeLe, Instant modifieLe, String prisEnChargePar, Instant resoluLe, String reponse,
                                 long ancienneteJours, List<CommentaireVue> commentaires) {}
    /** Compteurs pour le tableau de bord : ouverts par statut, par responsable et par district (les plus anciens d'abord). */
    public record SyntheseSignalements(long aTraiter, long enCours, long resolus, long rejetes, long plusDe7Jours,
                                       Map<String, Long> parResponsable, List<CompteurDistrict> parDistrict) {}
    public record CompteurDistrict(String districtCode, String districtNom, String regionCode, long ouverts, long ancienneteMax) {}

    // ---------------------------------------------------------------- alertes métier (sprint G6)
    public record AlerteVue(Long id, String type, String regionCode, String districtCode, String districtNom, String sujet, String texte,
                            String destinataires, String canaux, String statut, String erreur, int nbAnomalies, Instant envoyeLe) {}
    public record ReglesAlertes(boolean actif, List<String> types, int rappelHeures, int resumeHeure, String fuseau, List<String> canauxActifs,
                                List<String> destinatairesNationaux, int superviseursAvecCourriel, int superviseursSansCourriel) {}
    public record BilanAlertes(int envoyees, int sansCanal, int echecs, List<AlerteVue> alertes) {}

    // ---------------------------------------------------------------- appareils des tablettes (sprint G7)
    public record AppareilVue(String login, String nom, Role role, String equipeCode, String districtCode, String regionCode, List<String> appareils,
                              String appareilCourant, int nbAppareils, List<String> partageAvec, Instant premiereSynchro, Instant derniereSynchro,
                              long nbSynchros, String version, Boolean aJour) {}
    public record TableauAppareils(SituationSource.Etat source, String versionAttendue, int tablettes, int jamaisSynchronisees, int changementsAppareil,
                                   int appareilsPartages, int versionsInconnues, int enRetardDeMiseAJour, List<AppareilVue> lignes) {}

    // ---------------------------------------------------------------- ZD validées (sprint G11)
    public record ZdValideeVue(List<String> preZds, String numero, String codeZd, String communeCode, String communeNom, String districtNom, String regionNom,
                               String equipeCode, List<String> ilots, Integer menages, Integer population, int version, String validePar, Instant valideLe, boolean geometrie) {}
    /** Sprint G10 : fiche de visite de contrôle. */
    public record VisiteVue(Long id, Long equipeId, String equipeCode, String preZdCode, java.time.LocalDate dateVisite, String controleurLogin, String controleurNom,
                            List<String> ilotsVerifies, Integer structuresVerifiees, Boolean conforme, String constats, String recommandations, Instant creeLe, Instant modifieLe) {}

    /** Sprint G2 : équipement du registre, avec son détenteur du moment. */
    public record EquipementVue(Long id, Equipement.Type type, String numeroSerie, String modele, String identifiantAppareil, Equipement.Etat etat,
                                Long agentTerrainId, String detenteur, String detenteurLogin, Long equipeId, String equipeCode, String regionCode, String districtCode,
                                Instant remisLe, String commentaire, Instant creeLe, String creePar) {}
    public record MouvementVue(Long id, MouvementEquipement.Type type, Long agentTerrainId, String agent, Long equipeId, String equipeCode, Instant faitLe, String faitPar, String commentaire) {}
    public record SyntheseMateriel(int total, Map<String, Long> parType, Map<String, Long> parEtat, int tablettesSansIdentifiant, List<EquipementVue> lignes) {}
    public record EquipementImporte(int ligne, String etat, String numeroSerie, String message) {}
    public record ResultatImportMateriel(int crees, int existants, int erreurs, List<EquipementImporte> lignes) {}

    /** Sprint G3 : localité attendue dans une pré-ZD. */
    public record LocaliteVue(Long id, String preZdCode, String nom, Localite.Type type, Integer menagesEstimes, Double longitude, Double latitude,
                              Localite.Source source, int ordre) {
        public static LocaliteVue de(Localite l) { return new LocaliteVue(l.getId(), l.getPreZdCode(), l.getNom(), l.getType(), l.getMenagesEstimes(), l.getLongitude(), l.getLatitude(), l.getSource(), l.getOrdre()); }
    }
    public record LocaliteImportee(int ligne, String etat, String preZd, String nom, String message) {}
    public record ResultatImportLocalites(int preZd, int localites, int erreurs, List<LocaliteImportee> lignes) {}

    /** Sprint G4 : ce que la clôture de la phase de formation (phase 0) va toucher, puis ce qu'elle a fait. */
    public record ApercuPhaseFormation(int equipes, int comptes, int communesAffectees, int preZdAffectees, int ilotsAffectes, int decoupages,
                                       List<String> codesEquipes) {}
    public record BilanPhaseFormation(ApercuPhaseFormation touche, String archive, Instant closLe, String closPar) {}

    /** Sprint G13 : synthèse d'un export de structures (avant téléchargement). */
    public record SyntheseExportStructures(long structures, long menages, long personnes, int communes, int preZd, Instant premierReleve, Instant dernierReleve,
                                           Map<String, Long> parType, List<String> sources) {}

    public record SyntheseZd(int zd, int preZd, int communes, int sansGeometrie, long menages, long population, List<ZdValideeVue> lignes) {}

    /** Commune dont le découpage en ZD est validé : une ligne par commune, téléchargeable en un dossier (GeoJSON, shapefile, correspondance, îlots). */
    public record CommuneValideeVue(String code, String nom, String districtCode, String districtNom, String regionCode, String regionNom, String equipeCode,
                                    int zd, int preZd, int ilots, int sansGeometrie, long menages, long population, int version, String validePar, Instant valideLe) {}

    /** Réglages de la plateforme modifiables sur le web. */
    public record Parametres(int phaseParDefaut, String phaseParDefautLibelle, Instant modifieLe, String modifiePar) {}

    /** Note QCM d'un agent (EVAL_DICT relu dans CSWeb) et la personne du vivier à qui elle est rattachée (null = à retrouver). */
    public record EvaluationQcmVue(Long id, String equipe, String matricule, String login, String nom, Integer note, Integer nbQuestions, Integer pourcentage,
                                   boolean reussie, int statut, String debut, Integer dureeS, String formateur, boolean demo,
                                   Long agentId, String agentNom, String agentMatricule, String agentLogin, Long agentEquipeId, String agentEquipeCode,
                                   String rattachement, String rattachePar, Instant rattacheLe, boolean compteDifferent, Instant recueLe,
                                   int nbJustes, int nbFausses, int nbSansReponse) {}

    /** Question de la banque QCM ; bonne = 1 (A) à 4 (D). */
    public record QuestionQcmVue(int numero, String theme, String libelle, String reponseA, String reponseB, String reponseC, String reponseD, int bonne, boolean active) {}

    public record ResultatImportQcm(int questions, int nouvelles, int misesAJour, int actives) {}

    /** Une question de l'épreuve d'un agent : ce qu'il a répondu (code et texte) et la bonne réponse. */
    public record ReponseQcmVue(int rang, int numero, String theme, String libelle, Integer reponse, String reponseTexte, Integer attendu, String attenduTexte,
                                boolean juste, boolean connue) {}

    /** Détail d'une note : questions réussies et ratées. */
    public record DetailEvaluationQcm(EvaluationQcmVue note, List<ReponseQcmVue> reponses, boolean banqueComplete) {}

    /** Réussite d'une question sur les épreuves visibles (repère les questions mal comprises à la formation). */
    public record BilanQuestionQcm(int numero, String theme, String libelle, int posees, int justes, int sansReponse, Integer pourcentage, String reponseFrequente) {}

    /** Notes QCM visibles et dernière relecture de CSWeb ; seuil de réussite en %. */
    public record EvaluationsQcm(int seuilReussite, Instant derniereLecture, List<EvaluationQcmVue> notes) {}

    /** Bilan d'une relecture des épreuves QCM dans CSWeb. */
    public record LectureEvaluations(Instant le, boolean cswebActif, int casLus, int nouvelles, int misesAJour, int rattachees, List<String> erreurs) {}
}
