package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Un cas CSPro écrit par la plateforme dans un dictionnaire de CSWeb (voir la migration V21). */
@Entity @Table(name = "cas_csweb")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CasCsweb {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false) private String dictionnaire;
    @Column(nullable = false) private String cle;
    @Column(nullable = false) private UUID guid;
    @Column(name = "equipe_id") private Long equipeId;
    @Column(name = "pre_zd_code") private String preZdCode;
    private String libelle;
    @Column(nullable = false) private String texte;
    @Builder.Default @Column(nullable = false) private boolean actif = true;
    @Builder.Default @Column(nullable = false) private boolean supprime = false;
    @Builder.Default @Column(nullable = false) private int version = 1;
    @Builder.Default @Column(name = "envoye_version", nullable = false) private int envoyeVersion = 0;
    @Column(name = "envoye_le") private Instant envoyeLe;
    private String erreur;
    /** Îlot (ILOT_DICT) validé ou redessiné sur la tablette : la plateforme ne réécrit plus sa limite. */
    @Builder.Default @Column(name = "repris_par_tablette", nullable = false) private boolean reprisParTablette = false;
    @Builder.Default @Column(nullable = false) private int tentatives = 0;
    @Builder.Default @Column(name = "modifie_le", nullable = false) private Instant modifieLe = Instant.now();

    public boolean aEnvoyer() { return envoyeVersion < version; }
}
