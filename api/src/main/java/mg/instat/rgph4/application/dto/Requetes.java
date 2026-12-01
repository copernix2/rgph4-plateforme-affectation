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
    public record Rafraichir(@NotBlank String jetonRafraichissement) {}
    public record ChangerMotDePasse(@NotBlank String ancien, @NotBlank @Size(min = 8, max = 72) String nouveau) {}

    public record CreerUtilisateur(
            @NotBlank @Pattern(regexp = "[a-z0-9._-]{3,64}", message = "minuscules, chiffres, point, tiret ; 3 à 64 caractères") String login,
            @NotBlank String nom, String prenom, String telephone, @Email String email,
            @NotNull Role role, Long equipeId, String regionCode,
            @NotBlank @Size(min = 8, max = 72) String motDePasse) {}

    public record ModifierUtilisateur(@NotBlank String nom, String prenom, String telephone, @Email String email,
                                      @NotNull Role role, Long equipeId, String regionCode, Boolean actif) {}

    public record ReinitialiserMotDePasse(@NotBlank @Size(min = 8, max = 72) String motDePasse) {}

    public record Equipe(@NotBlank @Pattern(regexp = "[A-Z0-9_-]{2,20}") String code, @NotBlank String nom,
                         String regionCode, Boolean actif) {}

    public record AffecterCommune(@NotBlank String communeCode, @NotNull Long equipeId) {}

    public record AffecterPreZd(@NotEmpty List<String> preZdCodes, Long equipeId) {}

    public record AffecterIlots(@NotEmpty List<Long> ilotIds, Long agentId) {}

    public record CreerIlots(@NotEmpty List<@Pattern(regexp = "[0-9A-Za-z]{1,6}") String> numeros) {}

    public record StatutIlotMaj(@NotNull StatutIlot statut) {}

    public record ZdSoumise(@NotBlank @Pattern(regexp = "[0-9]{1,4}") String numero,
                            @NotEmpty List<String> ilots, @PositiveOrZero Integer menages, @PositiveOrZero Integer population) {}

    public record SoumettreDecoupage(@NotBlank String preZdCode, @NotEmpty List<@Valid ZdSoumise> zds, String commentaire) {}

    public record Rejet(@NotBlank String motif) {}
}
