package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.EmetteurAlertes;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Alertes métier : un message par district en retard aux superviseurs du district et de la région, pas de relance avant la période de rappel. */
@ExtendWith(MockitoExtension.class)
class ServiceAlertesMetierTest {

    @Mock ServiceReporting reporting;
    @Mock AlerteEnvoyeeRepository alertes;
    @Mock UtilisateurRepository utilisateurs;
    @Mock DistrictRepository districts;
    @Mock RegionRepository regions;
    @Mock SignalementRepository signalements;
    @Mock ServiceJournal journal;
    @Mock EmetteurAlertes courriel;
    final List<String[]> envois = new ArrayList<>();
    final Clock horloge = Clock.fixed(Instant.parse("2026-12-10T05:00:00Z"), ZoneOffset.UTC); // 8 h à Antananarivo
    ServiceAlertesMetier service;

    @BeforeEach void initialiser() {
        service = new ServiceAlertesMetier(reporting, alertes, utilisateurs, districts, regions, signalements, journal, List.of(courriel), horloge,
                true, "TABLETTE_SANS_SYNCHRO, PREZD_SANS_DONNEES", 24, -1, "Indian/Antananarivo", "");
        lenient().when(alertes.save(any())).thenAnswer(i -> { AlerteEnvoyee a = i.getArgument(0); a.setId(1L); return a; });
        lenient().when(courriel.canal()).thenReturn("courriel");
    }

    private static Vues.Anomalie anomalie(String type, String district, String equipe, String agent) {
        return new Vues.Anomalie(type, type, "11", district, "11614", "Masindray", null, equipe, agent, null, null);
    }

    @Test
    void un_message_par_district_aux_superviseurs_concernes() {
        when(reporting.anomalies()).thenReturn(new ArrayList<>(List.of(anomalie("TABLETTE_SANS_SYNCHRO", "116", "EQ-01", "100101"),
                anomalie("PREZD_SANS_DONNEES", "116", "EQ-01", null), anomalie("DOUBLONS", "116", "EQ-01", null), anomalie("TABLETTE_SANS_SYNCHRO", "117", "EQ-02", "100201"))));
        when(districts.findAll()).thenReturn(List.of(District.builder().code("116").nom("Avaradrano").regionCode("11").build(), District.builder().code("117").nom("Atsimondrano").regionCode("11").build()));
        when(regions.findAll()).thenReturn(List.of(Region.builder().code("11").nom("Analamanga").build()));
        when(utilisateurs.findAll()).thenReturn(List.of(
                Utilisateur.builder().login("dep116").role(Role.SUPERVISEUR_DEPARTEMENTAL).districtCode("116").email("dep116@instat.mg").actif(true).motDePasse("x").nom("D").build(),
                Utilisateur.builder().login("reg11").role(Role.SUPERVISEUR_REGIONAL).regionCode("11").email("reg11@instat.mg").actif(true).motDePasse("x").nom("R").build(),
                Utilisateur.builder().login("dep117").role(Role.SUPERVISEUR_DEPARTEMENTAL).districtCode("117").actif(true).motDePasse("x").nom("S").build()));
        when(alertes.existsByCleAndEnvoyeLeAfter(anyString(), any())).thenReturn(false);
        when(courriel.actif()).thenReturn(true);
        doAnswer(i -> { envois.add(new String[]{i.getArgument(0), i.getArgument(1), String.join(",", (List<String>) i.getArgument(2))}); return null; })
                .when(courriel).envoyer(anyString(), anyString(), any());

        Vues.BilanAlertes b = service.verifier(false);

        assertThat(b.alertes()).hasSize(2);
        Vues.AlerteVue a116 = b.alertes().stream().filter(a -> "116".equals(a.districtCode())).findFirst().orElseThrow();
        assertThat(a116.nbAnomalies()).isEqualTo(2);           // DOUBLONS n'est pas un type configuré
        assertThat(a116.statut()).isEqualTo("ENVOYEE");
        assertThat(a116.destinataires()).contains("dep116@instat.mg").contains("reg11@instat.mg");
        assertThat(a116.texte()).contains("Avaradrano").contains("tablettes sans synchronisation").contains("100101");
        Vues.AlerteVue a117 = b.alertes().stream().filter(a -> "117".equals(a.districtCode())).findFirst().orElseThrow();
        assertThat(a117.destinataires()).isEqualTo("reg11@instat.mg"); // le départemental 117 n'a pas de courriel
        assertThat(envois).hasSize(2);
        verify(journal, times(2)).tracerPour(eq("systeme"), eq("ALERTE_METIER"), eq("ALERTE"), any(), any());
    }

    @Test
    void pas_de_relance_avant_la_periode_de_rappel_et_consigne_sans_canal() {
        when(reporting.anomalies()).thenReturn(new ArrayList<>(List.of(anomalie("TABLETTE_SANS_SYNCHRO", "116", "EQ-01", "100101"), anomalie("PREZD_SANS_DONNEES", "117", "EQ-02", null))));
        when(districts.findAll()).thenReturn(List.of());
        when(regions.findAll()).thenReturn(List.of());
        when(utilisateurs.findAll()).thenReturn(List.of());
        when(alertes.existsByCleAndEnvoyeLeAfter(eq("RETARD:116"), any())).thenReturn(true);
        when(alertes.existsByCleAndEnvoyeLeAfter(eq("RETARD:117"), any())).thenReturn(false);
        when(courriel.actif()).thenReturn(false);

        Vues.BilanAlertes b = service.verifier(false);

        assertThat(b.alertes()).hasSize(1);
        assertThat(b.alertes().get(0).districtCode()).isEqualTo("117");
        assertThat(b.sansCanal()).isEqualTo(1);
        verify(courriel, never()).envoyer(anyString(), anyString(), any());
    }

    @Test
    void resume_quotidien_force_resume_avancement_anomalies_et_signalements() {
        when(reporting.anomalies()).thenReturn(new ArrayList<>(List.of(anomalie("DOUBLONS", "116", "EQ-01", null))));
        when(reporting.synthese()).thenReturn(new Vues.Synthese(3, 10, 8, 40, 30, 12, 2, 300, 150, 20, 30.0, true));
        when(districts.findAll()).thenReturn(List.of());
        when(regions.findAll()).thenReturn(List.of(Region.builder().code("11").nom("Analamanga").build()));
        when(utilisateurs.findAll()).thenReturn(List.of(Utilisateur.builder().login("nat").role(Role.SUPERVISEUR_NATIONAL).email("nat@instat.mg").actif(true).motDePasse("x").nom("N").build()));
        when(signalements.countByStatut(Signalement.Statut.A_TRAITER)).thenReturn(4L);
        when(signalements.countByStatut(Signalement.Statut.EN_COURS)).thenReturn(1L);
        when(signalements.findAllByOrderByCreeLeDesc()).thenReturn(List.of(Signalement.builder().categorie(Signalement.Categorie.AUTRE).titre("t").creePar("x").creeLe(Instant.parse("2026-11-01T00:00:00Z")).build()));
        when(courriel.actif()).thenReturn(false);

        Vues.BilanAlertes b = service.verifier(true);

        Vues.AlerteVue r = b.alertes().stream().filter(a -> a.type().equals("RESUME_QUOTIDIEN")).findFirst().orElseThrow();
        assertThat(r.sujet()).contains("30.0 %").contains("1 anomalie").contains("5 signalement");
        assertThat(r.texte()).contains("12 pré-ZD validées sur 40").contains("Analamanga : 1").contains("1 ouvert(s) depuis plus de 7 jours");
        assertThat(r.destinataires()).isEqualTo("nat@instat.mg");
        assertThat(r.statut()).isEqualTo("SANS_CANAL");
    }
}
