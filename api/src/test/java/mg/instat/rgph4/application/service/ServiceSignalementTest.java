package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.StockageFichiers;
import mg.instat.rgph4.application.port.UtilisateurCourant;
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
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Signalements : responsable déduit de la catégorie, périmètre du chef d'équipe, clôture exigeant une réponse, ancienneté. */
@ExtendWith(MockitoExtension.class)
class ServiceSignalementTest {

    @Mock SignalementRepository signalements;
    @Mock CommentaireSignalementRepository commentaires;
    @Mock CommuneRepository communes;
    @Mock DistrictRepository districts;
    @Mock EquipeRepository equipes;
    @Mock ServicePerimetre perimetre;
    @Mock UtilisateurCourant courant;
    @Mock StockageFichiers stockage;
    @Mock ServiceJournal journal;
    final Clock horloge = Clock.fixed(Instant.parse("2026-12-10T08:00:00Z"), ZoneOffset.UTC);
    ServiceSignalement service;

    @BeforeEach void initialiser() { service = new ServiceSignalement(signalements, commentaires, communes, districts, equipes, perimetre, courant, stockage, journal, horloge); }

    private static final UtilisateurSession CHEF = new UtilisateurSession(10L, "100100", Role.CHEF_EQUIPE, 1L, null, null);
    private static final UtilisateurSession NATIONAL = new UtilisateurSession(2L, "national", Role.SUPERVISEUR_NATIONAL, null, null, null);

    @Test
    void creation_par_le_chef_affecte_le_responsable_de_la_categorie_et_son_equipe() {
        when(courant.utilisateur()).thenReturn(CHEF);
        when(perimetre.preZdVisible("1161401")).thenReturn(PreZd.builder().code("1161401").communeCode("11614").equipeId(1L).build());
        when(signalements.save(any())).thenAnswer(i -> { Signalement s = i.getArgument(0); s.setId(7L); return s; });
        when(communes.findAllById(any())).thenReturn(List.of(Commune.builder().code("11614").nom("Masindray").districtCode("116").build()));
        when(equipes.findAllById(any())).thenReturn(List.of(Equipe.builder().id(1L).code("EQ-D01").nom("E1").build()));
        Vues.SignalementVue v = service.creer(new Requetes.CreerSignalement(Signalement.Categorie.LIMITE_ERRONEE, " Limite fausse ", null, null, "1161401", null, null));
        assertThat(v.id()).isEqualTo(7L);
        assertThat(v.responsable()).isEqualTo(Signalement.Responsable.LABO_SIG);
        assertThat(v.statut()).isEqualTo(Signalement.Statut.A_TRAITER);
        assertThat(v.communeCode()).isEqualTo("11614");
        assertThat(v.communeNom()).isEqualTo("Masindray");
        assertThat(v.equipeCode()).isEqualTo("EQ-D01");
        assertThat(v.titre()).isEqualTo("Limite fausse");
        verify(journal).tracer(eq("SIGNALEMENT_CREE"), eq("SIGNALEMENT"), eq(7L), any());
    }

    @Test
    void le_chef_ne_voit_que_son_equipe_et_ne_traite_pas() {
        when(courant.utilisateur()).thenReturn(CHEF);
        Signalement autre = Signalement.builder().id(3L).categorie(Signalement.Categorie.AUTRE).titre("x").equipeId(2L).creePar("200100").build();
        when(signalements.findById(3L)).thenReturn(Optional.of(autre));
        assertThatThrownBy(() -> service.voir(3L)).isInstanceOf(ErreurMetier.class).hasMessageContaining("périmètre");
        assertThatThrownBy(() -> service.traiter(3L, new Requetes.TraiterSignalement(null, Signalement.Statut.EN_COURS, null, null)))
                .isInstanceOf(ErreurMetier.class).hasMessageContaining("signalements.traiter");
        verify(signalements, never()).findAllByOrderByCreeLeDesc();
    }

    @Test
    void cloture_sans_reponse_refusee_puis_resolution_datee() {
        when(courant.utilisateur()).thenReturn(NATIONAL);
        Signalement s = Signalement.builder().id(5L).categorie(Signalement.Categorie.TABLETTE).titre("Écran cassé").creePar("100100")
                .creeLe(Instant.parse("2026-12-01T08:00:00Z")).build();
        when(signalements.findById(5L)).thenReturn(Optional.of(s));
        assertThatThrownBy(() -> service.traiter(5L, new Requetes.TraiterSignalement(null, Signalement.Statut.RESOLU, null, null)))
                .isInstanceOf(ErreurMetier.class).hasMessageContaining("réponse");
        Vues.SignalementVue v = service.traiter(5L, new Requetes.TraiterSignalement(null, Signalement.Statut.RESOLU, Signalement.Priorite.HAUTE, "Tablette remplacée"));
        assertThat(v.statut()).isEqualTo(Signalement.Statut.RESOLU);
        assertThat(v.resoluLe()).isEqualTo(horloge.instant());
        assertThat(v.prisEnChargePar()).isEqualTo("national");
        assertThat(v.ancienneteJours()).isEqualTo(9);
        verify(journal).tracer(eq("SIGNALEMENT_TRAITE"), eq("SIGNALEMENT"), eq(5L), any());
    }

    @Test
    void synthese_compte_les_ouverts_anciens_par_responsable_et_district() {
        when(courant.utilisateur()).thenReturn(NATIONAL);
        Signalement vieux = Signalement.builder().id(1L).categorie(Signalement.Categorie.CARTE_ABSENTE).titre("a").communeCode("11614").creePar("x")
                .creeLe(Instant.parse("2026-11-20T08:00:00Z")).responsable(Signalement.Responsable.LABO_SIG).build();
        Signalement recent = Signalement.builder().id(2L).categorie(Signalement.Categorie.TABLETTE).titre("b").communeCode("11614").creePar("x")
                .creeLe(Instant.parse("2026-12-09T08:00:00Z")).responsable(Signalement.Responsable.INFORMATIQUE).statut(Signalement.Statut.EN_COURS).build();
        Signalement clos = Signalement.builder().id(3L).categorie(Signalement.Categorie.AUTRE).titre("c").creePar("x")
                .creeLe(Instant.parse("2026-11-01T08:00:00Z")).statut(Signalement.Statut.RESOLU).build();
        when(signalements.findAllByOrderByCreeLeDesc()).thenReturn(List.of(recent, vieux, clos));
        when(communes.findAllById(any())).thenReturn(List.of(Commune.builder().code("11614").nom("Masindray").districtCode("116").build()));
        when(districts.findAll()).thenReturn(List.of(District.builder().code("116").nom("Antananarivo Avaradrano").regionCode("11").build()));
        Vues.SyntheseSignalements sy = service.synthese();
        assertThat(sy.aTraiter()).isEqualTo(1);
        assertThat(sy.enCours()).isEqualTo(1);
        assertThat(sy.resolus()).isEqualTo(1);
        assertThat(sy.plusDe7Jours()).isEqualTo(1);
        assertThat(sy.parResponsable()).containsEntry("LABO_SIG", 1L).containsEntry("INFORMATIQUE", 1L).containsEntry("NON_AFFECTE", 0L);
        assertThat(sy.parDistrict()).singleElement().satisfies(d -> {
            assertThat(d.districtNom()).isEqualTo("Antananarivo Avaradrano");
            assertThat(d.ouverts()).isEqualTo(2);
            assertThat(d.ancienneteMax()).isEqualTo(20);
        });
        verifyNoInteractions(stockage);
    }
}
