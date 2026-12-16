package mg.instat.rgph4.application.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import mg.instat.rgph4.domain.entity.Role;
import mg.instat.rgph4.domain.entity.StatutIlot;

import java.util.List;

/** Corps des requêtes de l'API. */
public final class Requetes {
    private Requetes() {}

    public record Connexion(@NotBlank String login, @NotBlank String motDePasse) {}
    public record Rafraichir(String jetonRafraichissement) {}
    /** Sprint G10 : fiche de visite de contrôle. */
    public record Visite(@NotNull Long equipeId, String preZdCode, @NotNull java.time.LocalDate dateVisite, List<String> ilotsVerifies, Integer structuresVerifiees,
                         Boolean conforme, @NotBlank @Size(max = 4000) String constats, @Size(max = 4000) String recommandations) {}
    /** Sprint G2 : équipement du registre et mouvement. */
    public record Equipement(@NotNull mg.instat.rgph4.domain.entity.Equipement.Type type, @NotBlank @Size(max = 80) String numeroSerie, @Size(max = 120) String modele,
                             @Size(max = 64) String identifiantAppareil, String regionCode, String districtCode, String commentaire) {}
    public record MouvementEquipement(@NotNull mg.instat.rgph4.domain.entity.MouvementEquipement.Type type, Long agentTerrainId, Long equipeId, String commentaire) {}
    /** Sprint G3 : localité saisie à la main (liste complète remplacée à chaque enregistrement). */
    public record LocaliteSaisie(@NotBlank @Size(max = 120) String nom, mg.instat.rgph4.domain.entity.Localite.Type type, Integer menagesEstimes, Double longitude, Double latitude) {}
    public record ChangerMotDePasse(@NotBlank String ancien, @NotBlank @Size(min = 8, max = 72) String nouveau) {}
    /** Sprint G17 : mot de passe oublié (login ou e-mail) puis réinitialisation par jeton. */
    public record MotDePasseOublie(@NotBlank @Size(max = 160) String identifiant) {}
    public record Reinitialiser(@NotBlank String jeton, @NotBlank @Size(min = 8, max = 72) String motDePasse) {}

    public record CreerUtilisateur(
            @NotBlank @Pattern(regexp = "[a-z0-9._-]{3,64}", message = "minuscules, chiffres, point, tiret ; 3 à 64 caractères") String login,
            @NotBlank String nom, String prenom, String telephone, @Email String email,
            @NotNull Role role, Long equipeId, String regionCode, String districtCode,
            @NotBlank @Size(min = 4, max = 72) String motDePasse, List<String> roles) {}

    /** roles = codes des rôles supplémentaires (null = inchangés). */
    public record ModifierUtilisateur(@NotBlank String nom, String prenom, String telephone, @Email String email,
                                      @NotNull Role role, Long equipeId, String regionCode, String districtCode, Boolean actif, List<String> roles) {}

    public record CreerRole(@NotBlank @Pattern(regexp = "[A-Z0-9_]{2,40}", message = "majuscules, chiffres et _ ; 2 à 40 caractères") String code,
                            @NotBlank @Size(max = 80) String libelle, String description, List<String> permissions) {}
    public record ModifierRole(@NotBlank @Size(max = 80) String libelle, String description, @NotNull List<String> permissions) {}

    /** 8 caractères au moins pour un profil web ; un code à 4 chiffres suffit pour un compte de tablette (règle vérifiée par le service). */
    public record ReinitialiserMotDePasse(@NotBlank @Size(min = 4, max = 72) String motDePasse) {}

    /** Personne du vivier : zone = région ou district de recrutement (facultative). */
    public record AgentTerrain(@NotBlank String nom, String prenom, String telephone, @Email String email, String regionCode, String districtCode, String matricule) {}

    /**
     * Composition d'une équipe à partir du vivier : le chef puis les agents. Le code (001…) et le nom (celui du chef) sont attribués
     * par la plateforme ; la zone vient du chef quand elle n'est pas donnée.
     */
    /** phase absente : la phase par défaut réglée sur le web. */
    public record CreerEquipe(@Min(0) @Max(9) Integer phase, @NotNull Long chefId, List<Long> agentIds, String regionCode, String districtCode) {}

    /** phase : 0 formation, 1 terrain ; la changer renomme les identifiants des membres (Z de ZXXXYY) et leur donne un nouveau code. */
    public record ModifierEquipe(String regionCode, String districtCode, Boolean actif, @Min(0) @Max(9) Integer phase) {}

    public record AjouterMembres(@NotEmpty List<Long> agentIds) {}

    /** toutesLesPreZd : affecte aussi toutes les pré-ZD libres de la commune ; sinon preZdCodes = la partie confiée. */
    public record AffecterCommune(@NotBlank String communeCode, @NotNull Long equipeId, Boolean toutesLesPreZd, List<String> preZdCodes) {}

    public record AffecterPreZd(@NotEmpty List<String> preZdCodes, Long equipeId) {}

    public record AffecterIlots(@NotEmpty List<Long> ilotIds, Long agentId) {}

    public record CreerIlots(@NotEmpty List<@Pattern(regexp = "[0-9A-Za-z]{1,6}") String> numeros) {}

    public record StatutIlotMaj(@NotNull StatutIlot statut) {}

    /** Une ZD : numéro dans la commune, îlots en code complet (code CSWeb de la pré-ZD + numéro d'îlot). */
    public record ZdSoumise(@NotBlank @Pattern(regexp = "[0-9]{1,4}") String numero,
                            @NotEmpty List<String> ilots, @PositiveOrZero Integer menages, @PositiveOrZero Integer population) {}

    /** Découpage d'une commune en ZD par l'équipe du chef connecté (décision du 07/12/2026 : à l'échelle de la commune). */
    public record SoumettreDecoupage(@NotBlank String communeCode, @NotEmpty List<@Valid ZdSoumise> zds, String commentaire) {}

    public record Rejet(@NotBlank String motif) {}

    // ---------------------------------------------------------------- signalements (sprint G5)
    public record CreerSignalement(@NotNull mg.instat.rgph4.domain.entity.Signalement.Categorie categorie, @NotBlank @Size(max = 200) String titre,
                                   @Size(max = 4000) String description, String communeCode, String preZdCode, Long equipeId,
                                   mg.instat.rgph4.domain.entity.Signalement.Priorite priorite) {}
    public record TraiterSignalement(mg.instat.rgph4.domain.entity.Signalement.Responsable responsable, mg.instat.rgph4.domain.entity.Signalement.Statut statut,
                                     mg.instat.rgph4.domain.entity.Signalement.Priorite priorite, @Size(max = 4000) String reponse) {}
    public record Commenter(@NotBlank @Size(max = 4000) String texte) {}

    /** Phase proposée d'office : 0 formation, 1 terrain. */
    public record PhaseParDefaut(@NotNull @Min(0) @Max(1) Integer phase) {}

    /** Rattachement manuel d'une note QCM ; reporterMatricule : donner à l'agent le matricule saisi sur la tablette s'il n'en a pas. */
    public record RattacherEvaluation(@NotNull Long agentId, boolean reporterMatricule) {}
}
