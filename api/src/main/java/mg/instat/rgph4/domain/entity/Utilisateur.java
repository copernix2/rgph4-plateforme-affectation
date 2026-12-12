package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity @Table(name = "utilisateurs")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Utilisateur {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true) private String login;
    @Column(nullable = false) private String nom;
    private String prenom;
    private String telephone;
    private String email;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Role role;
    @Column(name = "equipe_id") private Long equipeId;
    /** Rôles paramétrables attribués en plus du profil de base (codes de la table roles). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "utilisateur_roles", joinColumns = @JoinColumn(name = "utilisateur_id"))
    @Column(name = "role_id", nullable = false)
    @Builder.Default private java.util.Set<Long> rolesSupplementaires = new java.util.HashSet<>();
    private Integer phase;
    @Column(name = "region_code") private String regionCode;
    @Column(name = "district_code") private String districtCode;
    @Column(name = "mot_de_passe", nullable = false) private String motDePasse;
    /** Code à 4 chiffres d'un compte de tablette, relisible par les superviseurs ; null pour les profils web. */
    @Column(name = "mot_de_passe_tablette") private String motDePasseTablette;
    @Builder.Default @Column(nullable = false) private boolean actif = true;
    @Column(name = "csweb_synchro_le") private Instant cswebSynchroLe;
    @Column(name = "csweb_erreur") private String cswebErreur;
    @Column(name = "derniere_connexion") private Instant derniereConnexion;
    /** Mot de passe initial (créé ou réinitialisé par un administrateur) : à changer à la prochaine connexion, expire après quelques jours. */
    @Builder.Default @Column(name = "mdp_a_changer", nullable = false) private boolean mdpAChanger = false;
    @Column(name = "mdp_modifie_le") private Instant mdpModifieLe;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
    @Builder.Default @Column(name = "modifie_le", nullable = false) private Instant modifieLe = Instant.now();

    @PreUpdate void majDate() { modifieLe = Instant.now(); }

    public String nomComplet() { return prenom == null ? nom : prenom + " " + nom; }
}
