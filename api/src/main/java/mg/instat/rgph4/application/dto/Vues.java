package mg.instat.rgph4.application.dto;

import mg.instat.rgph4.domain.entity.*;

import java.time.Instant;
import java.util.List;

/** Réponses de l'API. */
public final class Vues {
    private Vues() {}

    public record UtilisateurVue(Long id, String login, String nom, String prenom, String telephone, String email,
                                 Role role, Long equipeId, String equipeCode, String regionCode, String districtCode, boolean actif,
                                 Instant cswebSynchroLe, String cswebErreur, Instant derniereConnexion) {}

    public record Jetons(String jetonAcces, String jetonRafraichissement, String type, long expireDans, UtilisateurVue utilisateur) {}

    public record EquipeVue(Long id, String code, String nom, String regionCode, String districtCode, boolean actif,
                            String chef, int nbAgents, List<String> communes, int nbPreZd) {}

    public record CommuneVue(String code, String nom, String districtCode, String districtNom, String regionCode,
                             String milieu, List<String> equipes, long nbPreZd) {}

    public record PreZdVue(String code, String communeCode, String communeNom, String numero, Integer populationEstimee,
                           Integer menagesEstimes, Long equipeId, String equipeCode, StatutPreZd statut,
                           int nbIlots, int nbIlotsAffectes, int nbIlotsTermines, Integer versionRaster) {}

    public record IlotVue(Long id, String preZdCode, String numero, Long agentId, String agentLogin, String agentNom,
                          StatutIlot statut, Integer structuresAttendues, Instant affecteLe) {}

    public record PaquetVue(Long id, TypePaquet type, String communeCode, String preZdCode, int version, String nomFichier,
                            long tailleOctets, String md5, String sha256, Integer zoneTamponM, StatutPaquet statut,
                            String cheminCsweb, String commentaire, String creePar, Instant creeLe,
                            String publiePar, Instant publieLe) {
        public static PaquetVue de(PaquetCarte p) {
            return new PaquetVue(p.getId(), p.getType(), p.getCommuneCode(), p.getPreZdCode(), p.getVersion(),
                    p.getNomFichier(), p.getTailleOctets(), p.getMd5(), p.getSha256(), p.getZoneTamponM(), p.getStatut(),
                    p.getCheminCsweb(), p.getCommentaire(), p.getCreePar(), p.getCreeLe(), p.getPubliePar(), p.getPublieLe());
        }
    }

    public record ZdVue(String numero, List<String> ilots, Integer menages, Integer population) {}

    public record DecoupageVue(Long id, String preZdCode, String equipeCode, int version, StatutDecoupage statut,
                               String soumisPar, Instant soumisLe, String decidePar, Instant decideLe,
                               String commentaire, String motifRejet, List<ZdVue> zds) {}

    public record AvancementEquipe(Long equipeId, String equipeCode, String equipeNom, String regionCode, String districtCode, String chef,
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

    public record DetailCommune(String code, String nom, String milieu, String districtCode, String districtNom,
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
}
