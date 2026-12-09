package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.PaquetCarteRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.infrastructure.config.StockageProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServicePaquetTest {

    @Mock PaquetCarteRepository paquets;
    @Mock CommuneRepository communes;
    @Mock PreZdRepository preZds;
    @Mock mg.instat.rgph4.application.port.StockageFichiers stockage;
    @Spy mg.instat.rgph4.application.port.UtilisateurCourant courant = new mg.instat.rgph4.infrastructure.security.CourantSpring();
    @Mock PasserelleCsweb csweb;
    @Mock ServiceManifeste manifeste;
    @Mock ServiceDepotCsweb depot;
    @Mock ServiceJournal journal;
    @Mock ServicePerimetre perimetre;
    @Mock mg.instat.rgph4.infrastructure.carte.LecteurMbtiles lecteurMbtiles;
    @Mock ServiceCarteCommune carteCommune;
    @InjectMocks ServicePaquet service;

    @BeforeEach void session() { SessionTest.connecter(Role.SUPERVISEUR_NATIONAL, null, null, null); }
    @AfterEach void fin() { SessionTest.deconnecter(); }

    @Test
    void decoderNom_rasterEtVecteur() {
        Object[] r = ServicePaquet.decoderNom("11614_004_v02.mbtiles");
        assertThat(r).containsExactly(TypePaquet.RASTER_PREZD, "11614", "11614_004", 2);
        Object[] v = ServicePaquet.decoderNom("11614_v01_vect.mbtiles");
        assertThat(v).containsExactly(TypePaquet.VECTEUR_COMMUNE, "11614", null, 1);
        assertThatThrownBy(() -> ServicePaquet.decoderNom("carte.mbtiles")).isInstanceOf(ErreurMetier.class).hasMessageContaining("non conforme");
    }

    @Test
    void envoyer_refuseUneVersionDejaDepassee() throws Exception {
        when(communes.existsById("11614")).thenReturn(true);
        when(preZds.existsById("11614_004")).thenReturn(true);
        when(paquets.existsByNomFichier("11614_004_v01.mbtiles")).thenReturn(false);
        when(paquets.derniereVersion(TypePaquet.RASTER_PREZD, "11614", "11614_004")).thenReturn(2);
        MockMultipartFile f = new MockMultipartFile("fichier", "11614_004_v01.mbtiles", "application/octet-stream", "SQLite format 3\0".getBytes());
        assertThatThrownBy(() -> service.envoyer(f, 150, null)).isInstanceOf(ErreurMetier.class).hasMessageContaining("v01 refusée");
        verify(stockage, never()).racine();
    }

    @Test
    void publier_marqueEnAttenteEtRetireLAncienSansEcrireDansCswebPendantLaTransaction() {
        PaquetCarte ancien = PaquetCarte.builder().id(1L).type(TypePaquet.RASTER_PREZD).communeCode("11614").preZdCode("11614_004").version(1)
                .nomFichier("11614_004_v01.mbtiles").tailleOctets(1L).md5("a").sha256("b").statut(StatutPaquet.PUBLIE).depotCsweb(EtatDepot.DEPOSE)
                .cheminStockage("/x/v1").creePar("t").build();
        PaquetCarte nouveau = PaquetCarte.builder().id(2L).type(TypePaquet.RASTER_PREZD).communeCode("11614").preZdCode("11614_004").version(2)
                .nomFichier("11614_004_v02.mbtiles").tailleOctets(1L).md5("a").sha256("b").cheminStockage("/x/v2").creePar("t").build();
        when(paquets.findById(2L)).thenReturn(Optional.of(nouveau));
        when(paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet.RASTER_PREZD, "11614", "11614_004", StatutPaquet.PUBLIE)).thenReturn(List.of(ancien));
        when(csweb.racine()).thenReturn("RGPH4");
        when(manifeste.equipesDeLaCommune("11614")).thenReturn(Set.of(3L));

        Vues.PaquetVue vue = service.publier(2L);

        assertThat(vue.statut()).isEqualTo(StatutPaquet.PUBLIE);
        assertThat(vue.depotCsweb()).isEqualTo(EtatDepot.EN_ATTENTE);
        assertThat(vue.cheminCsweb()).isEqualTo("map/map_11614004.mbtiles");
        assertThat(ancien.getStatut()).isEqualTo(StatutPaquet.RETIRE);
        assertThat(ancien.getDepotCsweb()).isEqualTo(EtatDepot.SANS_OBJET);
        verify(csweb, never()).deposerFichier(anyString(), any());
        verify(depot).demanderManifestes(Set.of(3L));
        verify(journal).tracer(eq("PAQUET_PUBLIE"), eq("PAQUET"), eq(2L), any());
    }

    @Test
    void publier_unPaquetDejaPublieNeChangeRien() {
        PaquetCarte p = PaquetCarte.builder().id(5L).type(TypePaquet.VECTEUR_COMMUNE).communeCode("11614").version(1).nomFichier("11614_v01_vect.mbtiles")
                .tailleOctets(1L).md5("a").sha256("b").statut(StatutPaquet.PUBLIE).depotCsweb(EtatDepot.DEPOSE).cheminStockage("/x").creePar("t").build();
        when(paquets.findById(5L)).thenReturn(Optional.of(p));
        assertThat(service.publier(5L).depotCsweb()).isEqualTo(EtatDepot.DEPOSE);
        verifyNoInteractions(depot, journal);
    }

    @Test
    void retirer_sortLePaquetDeLaFileDeDepot() {
        PaquetCarte p = PaquetCarte.builder().id(5L).type(TypePaquet.VECTEUR_COMMUNE).communeCode("11614").version(1).nomFichier("11614_v01_vect.mbtiles")
                .tailleOctets(1L).md5("a").sha256("b").statut(StatutPaquet.PUBLIE).depotCsweb(EtatDepot.EN_ATTENTE).cheminStockage("/x").creePar("t").build();
        when(paquets.findById(5L)).thenReturn(Optional.of(p));
        when(manifeste.equipesDeLaCommune("11614")).thenReturn(Set.of());
        Vues.PaquetVue v = service.retirer(5L);
        assertThat(v.statut()).isEqualTo(StatutPaquet.RETIRE);
        assertThat(v.depotCsweb()).isEqualTo(EtatDepot.SANS_OBJET);
        verify(depot).demanderManifestes(Set.of());
    }
}
