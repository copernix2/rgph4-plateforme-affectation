package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * Rôle paramétrable (table roles) : un code, un libellé et l'ensemble des permissions cochées dans la matrice des droits.
 * Les huit rôles système portent le code du profil de base (Role) et ne se suppriment pas ; l'administrateur peut créer
 * d'autres rôles et les attribuer en plus du profil de base d'un compte.
 */
@Entity
@Table(name = "roles")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class RoleParametre {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true, length = 40) private String code;
    @Column(nullable = false, length = 80) private String libelle;
    private String description;
    /** Rôle système = profil de base (Role) : ni supprimable ni renommable dans son code. */
    @Builder.Default @Column(nullable = false) private boolean systeme = false;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "role_permissions", joinColumns = @JoinColumn(name = "role_id"))
    @Column(name = "permission", nullable = false, length = 60)
    @Enumerated(EnumType.STRING)
    @Builder.Default private Set<Permission> permissions = EnumSet.noneOf(Permission.class);
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
    @Builder.Default @Column(name = "modifie_le", nullable = false) private Instant modifieLe = Instant.now();
}
