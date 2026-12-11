package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Problème signalé depuis le terrain ou le central (sprint G5), affecté à un responsable et suivi par statut. */
@Entity @Table(name = "signalements")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Signalement {
    public enum Categorie { CARTE_ABSENTE, CARTE_ILLISIBLE, LIMITE_ERRONEE, LOCALITE_MANQUANTE, TABLETTE, SYNCHRONISATION, AUTRE }
    public enum Responsable { NON_AFFECTE, LABO_SIG, CELLULE_CARTO, INFORMATIQUE }
    public enum Statut { A_TRAITER, EN_COURS, RESOLU, REJETE }
    public enum Priorite { BASSE, NORMALE, HAUTE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Categorie categorie;
    @Column(nullable = false) private String titre;
    private String description;
    @Column(name = "commune_code") private String communeCode;
    @Column(name = "pre_zd_code") private String preZdCode;
    @Column(name = "equipe_id") private Long equipeId;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private Responsable responsable = Responsable.NON_AFFECTE;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private Statut statut = Statut.A_TRAITER;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private Priorite priorite = Priorite.NORMALE;
    @Column(name = "photo_chemin") private String photoChemin;
    @Column(name = "photo_type") private String photoType;
    @Column(name = "cree_par", nullable = false) private String creePar;
    @Column(name = "cree_par_role") private String creeParRole;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
    @Builder.Default @Column(name = "modifie_le", nullable = false) private Instant modifieLe = Instant.now();
    @Column(name = "pris_en_charge_par") private String prisEnChargePar;
    @Column(name = "resolu_le") private Instant resoluLe;
    private String reponse;

    /** Responsable proposé d'après la catégorie, quand le déclarant n'en choisit pas. */
    public static Responsable responsableParDefaut(Categorie c) {
        return switch (c) {
            case CARTE_ABSENTE, CARTE_ILLISIBLE, LIMITE_ERRONEE -> Responsable.LABO_SIG;
            case LOCALITE_MANQUANTE -> Responsable.CELLULE_CARTO;
            case TABLETTE, SYNCHRONISATION -> Responsable.INFORMATIQUE;
            case AUTRE -> Responsable.NON_AFFECTE;
        };
    }
}
