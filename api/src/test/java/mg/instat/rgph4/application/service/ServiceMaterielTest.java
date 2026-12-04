package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Registre du matériel (G2) : création, remise/retour/panne, périmètre du départemental, import CSV. */
@ExtendWith(MockitoExtension.class)
class ServiceMaterielTest {

    @Mock EquipementRepository equipements;
    @Mock MouvementEquipementRepository mouvements;
    @Mock AgentTerrainRepository agents;
    @Mock EquipeRepository equipes;
    @Mock UtilisateurRepository utilisateurs;
    @Mock ServicePerimetre perimetre;
    @Mock UtilisateurCourant courant;
    @Mock ServiceJournal journal;
    ServiceMateriel service;

    private static final Instant T = Instant.parse("2026-12-04T10:00:00Z");
    private static final UtilisateurSession NATIONAL = new UtilisateurSession(2L, "national", Role.SUPERVISEUR_NATIONAL, null, null, null);
    private static final UtilisateurSession DEPARTEMENTAL = new UtilisateurSession(3L, "dep", Role.SUPERVISEUR_DEPARTEMENTAL, null, "99", "9901");

    @BeforeEach
    void initialiser() {
        service = new ServiceMateriel(equipements, mouvements, agents, equipes, utilisateurs, perimetre, courant, journal, Clock.fixed(T, ZoneOffset.UTC));
        lenient().when(equipements.save(any())).thenAnswer(i -> { Equipement e = i.getArgument(0); if (e != null && e.getId() == null) e.setId(10L); return e; });
        lenient().when(agents.findAll()).thenReturn(List.of());
        lenient().when(equipes.findAll()).thenReturn(List.of());
        lenient().when(utilisateurs.findAll()).thenReturn(List.of());
    }

    @Test
    void creation_puis_remise_retour_et_panne() {
        when(courant.utilisateur()).thenReturn(NATIONAL);
        when(perimetre.zoneParDefaut()).thenReturn(new String[]{null, null});
        when(perimetre.zoneGeree(any(), any())).thenReturn(true);
        when(equipements.findByNumeroSerieIgnoreCase("SN-1")).thenReturn(Optional.empty());
        Equipement[] cree = new Equipement[1];
        when(equipements.findById(10L)).thenAnswer(i -> Optional.ofNullable(cree[0]));
        doAnswer(i -> { Equipement e = i.getArgument(0); e.setId(10L); cree[0] = e; return e; }).when(equipements).save(any());
        Vues.EquipementVue v = service.creer(new Requetes.Equipement(Equipement.Type.TABLETTE, " SN-1 ", "Tab A9", "abc123", null, null, null));
        assertThat(v.etat()).isEqualTo(Equipement.Etat.EN_STOCK); assertThat(v.numeroSerie()).isEqualTo("SN-1");
        verify(mouvements).save(argThat(m -> m.getType() == MouvementEquipement.Type.ENTREE));

        AgentTerrain a = AgentTerrain.builder().id(7L).nom("RABE").prenom("Marie").regionCode("99").districtCode("9901").utilisateurId(51L).build();
        Equipe eq = Equipe.builder().id(5L).code("EQ-D01").regionCode("99").districtCode("9901").build();
        when(agents.findById(7L)).thenReturn(Optional.of(a));
        when(utilisateurs.findById(51L)).thenReturn(Optional.of(Utilisateur.builder().id(51L).login("100101").equipeId(5L).build()));
        when(equipes.findById(5L)).thenReturn(Optional.of(eq));
        when(agents.findAll()).thenReturn(List.of(a)); when(equipes.findAll()).thenReturn(List.of(eq));
        when(utilisateurs.findAll()).thenReturn(List.of(Utilisateur.builder().id(51L).login("100101").equipeId(5L).build()));
        v = service.mouvement(10L, new Requetes.MouvementEquipement(MouvementEquipement.Type.REMISE, 7L, null, "remise formation"));
        assertThat(v.etat()).isEqualTo(Equipement.Etat.REMIS); assertThat(v.detenteur()).isEqualTo("Marie RABE"); assertThat(v.detenteurLogin()).isEqualTo("100101");
        assertThat(v.equipeCode()).isEqualTo("EQ-D01"); assertThat(v.districtCode()).isEqualTo("9901"); assertThat(v.remisLe()).isEqualTo(T);
        assertThatThrownBy(() -> service.mouvement(10L, new Requetes.MouvementEquipement(MouvementEquipement.Type.REMISE, 7L, null, null))).isInstanceOf(ErreurMetier.class).hasMessageContaining("Déjà remis");

        v = service.mouvement(10L, new Requetes.MouvementEquipement(MouvementEquipement.Type.PANNE, null, null, "écran cassé"));
        assertThat(v.etat()).isEqualTo(Equipement.Etat.EN_PANNE); assertThat(v.detenteur()).isEqualTo("Marie RABE");
        v = service.mouvement(10L, new Requetes.MouvementEquipement(MouvementEquipement.Type.REPARATION, null, null, null));
        assertThat(v.etat()).isEqualTo(Equipement.Etat.REMIS);
        v = service.mouvement(10L, new Requetes.MouvementEquipement(MouvementEquipement.Type.RETOUR, null, null, null));
        assertThat(v.etat()).isEqualTo(Equipement.Etat.EN_STOCK); assertThat(v.detenteur()).isNull(); assertThat(v.remisLe()).isNull();
        verify(mouvements, times(5)).save(any());
        verify(journal, times(4)).tracer(eq("EQUIPEMENT_MOUVEMENT"), eq("EQUIPEMENT"), eq(10L), anyMap());
    }

    @Test
    void le_departemental_ne_voit_que_son_district() {
        when(courant.utilisateur()).thenReturn(DEPARTEMENTAL);
        Equipement mien = Equipement.builder().id(1L).type(Equipement.Type.GPS).numeroSerie("G1").regionCode("99").districtCode("9901").build();
        Equipement autre = Equipement.builder().id(2L).type(Equipement.Type.GPS).numeroSerie("G2").regionCode("99").districtCode("9902").build();
        when(equipements.findAllByOrderByTypeAscNumeroSerieAsc()).thenReturn(List.of(mien, autre));
        Vues.SyntheseMateriel s = service.synthese(null, null, null, null);
        assertThat(s.total()).isEqualTo(1); assertThat(s.lignes()).extracting(Vues.EquipementVue::numeroSerie).containsExactly("G1");
        when(equipements.findById(2L)).thenReturn(Optional.of(autre));
        assertThatThrownBy(() -> service.lire(2L)).isInstanceOf(ErreurMetier.class).hasMessageContaining("territoire");
    }

    @Test
    void import_csv_cree_met_a_jour_et_signale_les_erreurs() throws Exception {
        when(courant.utilisateur()).thenReturn(NATIONAL);
        when(perimetre.zoneParDefaut()).thenReturn(new String[]{null, null});
        when(perimetre.zoneGeree("11", null)).thenReturn(true);
        Equipement existant = Equipement.builder().id(3L).type(Equipement.Type.GPS).numeroSerie("GPS-1").build();
        when(equipements.findByNumeroSerieIgnoreCase(anyString())).thenAnswer(i -> "GPS-1".equalsIgnoreCase(i.getArgument(0)) ? Optional.of(existant) : Optional.empty());
        String csv = "type;numero_serie;modele;identifiant_appareil;zone\nTABLETTE;SN-1;Tab A9;abc;11\ngps;GPS-1;Garmin;;\nVELO;V-1;;;\nPOWER_BANK;;;;\n";
        Vues.ResultatImportMateriel r = service.importer(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        assertThat(r.crees()).isEqualTo(1); assertThat(r.existants()).isEqualTo(1); assertThat(r.erreurs()).isEqualTo(2);
        assertThat(r.lignes()).extracting(Vues.EquipementImporte::etat).containsExactly("CREE", "EXISTANT", "ERREUR", "ERREUR");
        assertThat(existant.getModele()).isEqualTo("Garmin");
        verify(equipements).save(argThat(e -> "SN-1".equals(e.getNumeroSerie()) && "11".equals(e.getRegionCode()) && "abc".equals(e.getIdentifiantAppareil())));
    }
}
