package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity @Table(name = "paquets_cartes")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PaquetCarte {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private TypePaquet type;
    @Column(name = "commune_code", nullable = false) private String communeCode;
    @Column(name = "pre_zd_code") private String preZdCode;
    @Column(name = "ilot_numero") private String ilotNumero;
    @Column(nullable = false) private Integer version;
    @Column(name = "nom_fichier", nullable = false, unique = true) private String nomFichier;
    @Column(name = "taille_octets", nullable = false) private Long tailleOctets;
    @Column(nullable = false) private String md5;
    @Column(nullable = false) private String sha256;
    @Column(name = "zone_tampon_m") private Integer zoneTamponM;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private StatutPaquet statut = StatutPaquet.BROUILLON;
    @Column(name = "chemin_stockage", nullable = false) private String cheminStockage;
    @Column(name = "chemin_csweb") private String cheminCsweb;
    private String commentaire;
    @Column(name = "cree_par", nullable = false) private String creePar;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
    @Column(name = "publie_par") private String publiePar;
    @Column(name = "publie_le") private Instant publieLe;
    /** Dépôt effectif du fichier dans CSWeb, distinct du statut : un paquet PUBLIE peut être EN_ATTENTE si CSWeb n'est pas joignable. */
    @Builder.Default @Enumerated(EnumType.STRING) @Column(name = "depot_csweb", nullable = false) private EtatDepot depotCsweb = EtatDepot.SANS_OBJET;
    @Column(name = "depot_erreur") private String depotErreur;
    @Builder.Default @Column(name = "depot_tentatives", nullable = false) private int depotTentatives = 0;
    @Column(name = "depose_le") private Instant deposeLe;
}
