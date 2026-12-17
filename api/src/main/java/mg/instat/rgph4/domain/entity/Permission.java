package mg.instat.rgph4.domain.entity;

import java.util.EnumSet;
import java.util.Set;

import static mg.instat.rgph4.domain.entity.Role.*;

/**
 * Catalogue des permissions de la plateforme (modèle KATS PRAPS-2, demande d'Oumar du 12/12/2026) : chaque route de l'API
 * et chaque page du menu dépendent d'une permission, que l'administrateur accorde rôle par rôle dans la matrice des droits.
 * Les rôles par défaut de chaque permission reproduisent les droits décidés le 03/12/2026 ; ils servent de semence aux
 * huit rôles système et ne sont plus consultés ensuite (la base fait foi).
 * Une permission « sensible » demande une confirmation dans la matrice ; une permission « verrouillée » ne peut pas être
 * retirée au rôle ADMIN (sinon plus personne ne pourrait gérer les comptes et les droits).
 */
public enum Permission {
    // Vue d'ensemble
    TABLEAU_BORD_LIRE("tableau_bord.lire", Domaine.VUE_ENSEMBLE, "Voir le tableau de bord et les indicateurs", G.SUPERVISION),
    CARTE_LIRE("carte.lire", Domaine.VUE_ENSEMBLE, "Voir la carte de situation et les cartes de pré-ZD", G.SUPERVISION_CONTROLE_GEO),
    COMMUNES_LIRE("communes.lire", Domaine.VUE_ENSEMBLE, "Voir la situation commune par commune", G.SUPERVISION_CONTROLE_GEO),
    COMMUNES_RECUPERER("communes.recuperer", Domaine.VUE_ENSEMBLE, "Récupérer les données CSWeb d'une commune", EnumSet.of(SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL)),
    // Référentiels et cartes
    REFERENTIEL_IMPORTER("referentiel.importer", Domaine.REFERENTIEL, "Importer le référentiel (communes, pré-ZD, îlots, SIG)", G.CARTES, true, false),
    PAQUETS_LIRE("paquets.lire", Domaine.REFERENTIEL, "Voir les paquets de cartes et l'état de CSWeb", G.SUPERVISION_CONTROLE_GEO_CHEF),
    CARTES_DEPOSER("cartes.deposer", Domaine.REFERENTIEL, "Déposer, publier et retirer des cartes (MBTiles, limites)", G.CARTES, true, false),
    CARTES_TELECHARGER("cartes.telecharger", Domaine.REFERENTIEL, "Télécharger un paquet de cartes, contrôler les cas et les dépôts CSWeb", EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, GEOMATICIEN)),
    CSWEB_RELANCER("csweb.relancer", Domaine.REFERENTIEL, "Relancer les dépôts CSWeb et republier les cas d'une équipe", G.NATIONAUX, true, false),
    LOCALITES_GERER("localites.gerer", Domaine.REFERENTIEL, "Gérer les localités des pré-ZD", EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, GEOMATICIEN)),
    // Équipes et affectation
    EQUIPES_LIRE("equipes.lire", Domaine.EQUIPES, "Voir les équipes et le vivier", G.SUPERVISION_CONTROLE),
    EQUIPES_GERER("equipes.gerer", Domaine.EQUIPES, "Créer, modifier et supprimer les équipes, changer leur phase", EnumSet.of(ADMIN), true, false),
    // Demande d'Oumar du 14/12/2026 : les coordonnateurs créent les équipes de leur territoire à partir des agents dont ils disposent
    EQUIPES_COMPOSER("equipes.composer", Domaine.EQUIPES, "Créer les équipes de son territoire à partir du vivier (saisie ou import)", G.SUPERVISION),
    VIVIER_GERER("vivier.gerer", Domaine.EQUIPES, "Ajouter, importer et modifier les agents du vivier", G.SUPERVISION),
    MEMBRES_GERER("membres.gerer", Domaine.EQUIPES, "Ajouter et retirer des membres d'une équipe", G.SUPERVISION),
    // 14/12/2026 : ouverte aux coordonnateurs régionaux et de district, dans leur territoire (ServiceAffectation)
    AFFECTATION_COMMUNES("affectation.communes", Domaine.EQUIPES, "Affecter les communes et les pré-ZD aux équipes de son territoire", G.SUPERVISION),
    // Demande d'Oumar du 16/12/2026 : notes de l'évaluation QCM de la formation, relues dans CSWeb (EVAL_DICT)
    EVALUATIONS_LIRE("evaluations.lire", Domaine.EQUIPES, "Voir les notes de l'évaluation QCM des agents", G.SUPERVISION_CONTROLE),
    EVALUATIONS_BANQUE("evaluations.banque", Domaine.EQUIPES, "Importer la banque de questions de l'évaluation QCM", G.NATIONAUX),
    EVALUATIONS_RATTACHER("evaluations.rattacher", Domaine.EQUIPES, "Rattacher à un agent une note QCM non retrouvée (matricule inconnu, compte démo)", G.SUPERVISION),
    PRE_ZD_LIRE("pre_zd.lire", Domaine.EQUIPES, "Voir les pré-ZD et leurs îlots", G.SUPERVISION_CONTROLE_GEO),
    // Contrôle qualité
    DECOUPAGES_LIRE("decoupages.lire", Domaine.CONTROLE, "Voir les découpages en ZD", EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR, CHEF_EQUIPE)),
    DECOUPAGES_DECIDER("decoupages.decider", Domaine.CONTROLE, "Valider ou rejeter un découpage en ZD", EnumSet.of(SUPERVISEUR_NATIONAL, CONTROLEUR), true, false),
    CONTROLES_LIRE("controles.lire", Domaine.CONTROLE, "Voir les contrôles (anomalies) et la performance des agents", G.SUPERVISION_CONTROLE),
    ZD_LIRE("zd.lire", Domaine.CONTROLE, "Voir et exporter les ZD validées", G.SUPERVISION_CONTROLE_GEO),
    // Terrain et logistique
    SIGNALEMENTS_LIRE("signalements.lire", Domaine.TERRAIN, "Voir et créer des signalements", EnumSet.allOf(Role.class)),
    SIGNALEMENTS_TRAITER("signalements.traiter", Domaine.TERRAIN, "Traiter et clore les signalements", G.SUPERVISION_CONTROLE_GEO),
    APPAREILS_LIRE("appareils.lire", Domaine.TERRAIN, "Voir les appareils (tablettes) et leur état", G.SUPERVISION_CONTROLE),
    MATERIEL_LIRE("materiel.lire", Domaine.TERRAIN, "Voir le matériel", G.SUPERVISION_CONTROLE),
    MATERIEL_GERER("materiel.gerer", Domaine.TERRAIN, "Importer, modifier et déplacer le matériel", G.SUPERVISION),
    VISITES_LIRE("visites.lire", Domaine.TERRAIN, "Voir les visites de contrôle", EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR, GEOMATICIEN, CHEF_EQUIPE)),
    VISITES_SAISIR("visites.saisir", Domaine.TERRAIN, "Saisir, modifier et supprimer une visite de contrôle", G.SUPERVISION_CONTROLE),
    CODE_TABLETTE_LIRE("code_tablette.lire", Domaine.TERRAIN, "Répondre au code de réinitialisation d'une tablette", EnumSet.allOf(Role.class)),
    // Rapports et exports
    RAPPORTS_LIRE("rapports.lire", Domaine.RAPPORTS, "Voir et produire les rapports PDF", EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL)),
    EXPORTS_STRUCTURES("exports.structures", Domaine.RAPPORTS, "Exporter les structures (CSV)", G.SUPERVISION),
    // Tablette (profils de terrain)
    ILOTS_AFFECTER("ilots.affecter", Domaine.TABLETTE, "Chef d'équipe : affecter les îlots à ses agents et suivre leur statut", EnumSet.of(CHEF_EQUIPE)),
    DECOUPAGES_SOUMETTRE("decoupages.soumettre", Domaine.TABLETTE, "Chef d'équipe : soumettre le découpage en ZD d'une commune", EnumSet.of(CHEF_EQUIPE)),
    MES_ILOTS_LIRE("mes_ilots.lire", Domaine.TABLETTE, "Agent : voir ses îlots et sa ligne de reporting", EnumSet.of(AGENT)),
    // Administration
    COMPTES_LIRE("comptes.lire", Domaine.ADMINISTRATION, "Voir les comptes", EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR, CHEF_EQUIPE)),
    COMPTES_GERER("comptes.gerer", Domaine.ADMINISTRATION, "Créer, modifier et importer les comptes", EnumSet.of(ADMIN), true, true),
    COMPTES_MOT_DE_PASSE("comptes.mot_de_passe", Domaine.ADMINISTRATION, "Réinitialiser un mot de passe, débloquer un compte, recréer un compte tablette", G.SUPERVISION),
    DROITS_GERER("droits.gerer", Domaine.ADMINISTRATION, "Gérer les rôles et les permissions", EnumSet.of(ADMIN), true, true),
    ALERTES_LIRE("alertes.lire", Domaine.ADMINISTRATION, "Voir les alertes envoyées", G.NATIONAUX),
    ALERTES_CONFIGURER("alertes.configurer", Domaine.ADMINISTRATION, "Régler et tester l'envoi des alertes", EnumSet.of(ADMIN)),
    JOURNAL_LIRE("journal.lire", Domaine.ADMINISTRATION, "Lire le journal des actions", G.NATIONAUX),
    PARAMETRES_MODIFIER("parametres.modifier", Domaine.ADMINISTRATION, "Modifier les réglages de la plateforme", EnumSet.of(ADMIN), true, false),
    SYSTEME_LIRE("systeme.lire", Domaine.ADMINISTRATION, "Voir l'état du système, des sauvegardes et de la synchronisation", G.NATIONAUX),
    SYSTEME_GERER("systeme.gerer", Domaine.ADMINISTRATION, "Relancer le breakout, redéclarer les dictionnaires CSWeb, clore la phase de formation", EnumSet.of(ADMIN), true, false);

    public enum Domaine {
        VUE_ENSEMBLE("Vue d'ensemble"), REFERENTIEL("Référentiels et cartes"), EQUIPES("Équipes et affectation"), CONTROLE("Contrôle qualité"),
        TERRAIN("Terrain et logistique"), RAPPORTS("Rapports et exports"), TABLETTE("Profils de tablette"), ADMINISTRATION("Administration");
        public final String libelle;
        Domaine(String libelle) { this.libelle = libelle; }
    }

    /** Groupes de rôles de la semence (classe imbriquée : une constante d'enum ne peut pas lire un champ statique déclaré après elle). */
    private static final class G {
        static final Set<Role> NATIONAUX = EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL);
        static final Set<Role> SUPERVISION = EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL);
        static final Set<Role> SUPERVISION_CONTROLE = EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR);
        static final Set<Role> SUPERVISION_CONTROLE_GEO = EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR, GEOMATICIEN);
        static final Set<Role> SUPERVISION_CONTROLE_GEO_CHEF = EnumSet.of(ADMIN, SUPERVISEUR_NATIONAL, SUPERVISEUR_REGIONAL, SUPERVISEUR_DEPARTEMENTAL, CONTROLEUR, GEOMATICIEN, CHEF_EQUIPE);
        static final Set<Role> CARTES = EnumSet.of(ADMIN, GEOMATICIEN);
    }

    public final String code;
    public final Domaine domaine;
    public final String libelle;
    private final Set<Role> rolesParDefaut;
    /** Demande une confirmation dans la matrice des droits. */
    public final boolean sensible;
    /** Ne peut pas être retirée au rôle ADMIN. */
    public final boolean verrouillee;

    Permission(String code, Domaine domaine, String libelle, Set<Role> rolesParDefaut) { this(code, domaine, libelle, rolesParDefaut, false, false); }

    Permission(String code, Domaine domaine, String libelle, Set<Role> rolesParDefaut, boolean sensible, boolean verrouillee) {
        this.code = code; this.domaine = domaine; this.libelle = libelle; this.rolesParDefaut = rolesParDefaut;
        this.sensible = sensible; this.verrouillee = verrouillee;
    }

    /** Permissions accordées par défaut à un rôle système (semence de la matrice). */
    public static Set<Permission> parDefaut(Role role) {
        EnumSet<Permission> s = EnumSet.noneOf(Permission.class);
        for (Permission p : values()) if (p.rolesParDefaut.contains(role)) s.add(p);
        return s;
    }

    public static Permission deCode(String code) {
        for (Permission p : values()) if (p.code.equals(code)) return p;
        throw new IllegalArgumentException("Permission inconnue : " + code);
    }
}
