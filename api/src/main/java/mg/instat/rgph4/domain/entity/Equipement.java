package mg.instat.rgph4.domain.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/** Équipement suivi (sprint G2) : tablette, power bank, GPS, carte SIM… avec son détenteur du moment. */
@Entity @Table(name = "equipements")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Equipement {
    public enum Type { TABLETTE, POWER_BANK, GPS, CARTE_SIM, CHARGEUR, AUTRE }
    public enum Etat { EN_STOCK, REMIS, EN_PANNE, PERDU, RETIRE }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Type type;
    @Column(name = "numero_serie", nullable = false) private String numeroSerie;
    private String modele;
    @Column(name = "identifiant_appareil") private String identifiantAppareil;
    @Builder.Default @Enumerated(EnumType.STRING) @Column(nullable = false) private Etat etat = Etat.EN_STOCK;
    @Column(name = "agent_terrain_id") private Long agentTerrainId;
    @Column(name = "equipe_id") private Long equipeId;
    @Column(name = "region_code") private String regionCode;
    @Column(name = "district_code") private String districtCode;
    @Column(name = "remis_le") private Instant remisLe;
    private String commentaire;
    @Builder.Default @Column(name = "cree_le", nullable = false) private Instant creeLe = Instant.now();
    @Column(name = "cree_par") private String creePar;
}
