package mg.instat.rgph4.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.ManifesteEquipeRepository;
import mg.instat.rgph4.domain.repository.PaquetCarteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** La file de dépôt ne confond jamais « publié » et « reçu par CSWeb ». */
class ServiceDepotCswebTest {

    PaquetCarteRepository paquets = mock(PaquetCarteRepository.class);
    ManifesteEquipeRepository manifestes = mock(ManifesteEquipeRepository.class);
    ServiceManifeste serviceManifeste = mock(ServiceManifeste.class);
    ServiceCasCsweb serviceCas = mock(ServiceCasCsweb.class);
    PasserelleCsweb csweb = mock(PasserelleCsweb.class);
    PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    ServiceDepotCsweb depot;

    @BeforeEach
    void init() {
        when(tx.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        depot = new ServiceDepotCsweb(paquets, manifestes, serviceManifeste, serviceCas, csweb, tx, new SyncTaskExecutor(), new ObjectMapper());
        when(csweb.racine()).thenReturn("RGPH4");
        when(serviceCas.publier(any())).thenReturn(new ServiceCasCsweb.Bilan(0, 0, List.of()));
        when(serviceCas.envoyer()).thenReturn(new ServiceCasCsweb.Bilan(0, 0, List.of()));
    }

    private static PaquetCarte paquet(long id, String chemin) {
        return PaquetCarte.builder().id(id).type(TypePaquet.RASTER_PREZD).communeCode("11614").preZdCode("11614_004").version(1)
                .nomFichier("map_11614004_v0" + id + ".mbtiles").tailleOctets(1L).md5("a").sha256("b").statut(StatutPaquet.PUBLIE)
                .depotCsweb(EtatDepot.EN_ATTENTE).cheminStockage(chemin).cheminCsweb("map/map_11614004.mbtiles").creePar("t").build();
    }

    @Test
    void cswebNonBrancheLesFichiersRestentEnAttente() {
        when(csweb.actif()).thenReturn(false);
        when(paquets.countByStatutAndDepotCsweb(StatutPaquet.PUBLIE, EtatDepot.EN_ATTENTE)).thenReturn(3L);
        ServiceDepotCsweb.Bilan b = depot.traiter();
        assertThat(b.cswebActif()).isFalse();
        assertThat(b.enAttente()).isEqualTo(3L);
        assertThat(b.messages()).anyMatch(m -> m.contains("CSWeb non branché"));
        verify(csweb, never()).deposerFichier(any(), any());
    }

    @Test
    void deposeLesFichiersPresentsEtMarqueEnEchecCeuxQuiManquent(@TempDir Path dossier) throws Exception {
        Path present = dossier.resolve("v1.mbtiles");
        Files.writeString(present, "SQLite format 3\0");
        PaquetCarte ok = paquet(1, present.toString());
        PaquetCarte absent = paquet(2, dossier.resolve("inexistant.mbtiles").toString());
        when(csweb.actif()).thenReturn(true);
        when(paquets.findByStatutAndDepotCswebInOrderByPublieLe(eq(StatutPaquet.PUBLIE), any())).thenReturn(List.of(ok, absent));
        when(paquets.findById(1L)).thenReturn(Optional.of(ok));
        when(paquets.findById(2L)).thenReturn(Optional.of(absent));
        when(manifestes.findByEtatInOrderByDemandeLe(any())).thenReturn(List.of());

        ServiceDepotCsweb.Bilan b = depot.traiter();

        verify(csweb).deposerFichier("map/map_11614004.mbtiles", present);
        assertThat(b.paquetsDeposes()).isEqualTo(1);
        assertThat(b.echecs()).isEqualTo(1);
        assertThat(ok.getDepotCsweb()).isEqualTo(EtatDepot.DEPOSE);
        assertThat(ok.getDeposeLe()).isNotNull();
        assertThat(absent.getDepotCsweb()).isEqualTo(EtatDepot.ECHEC);
        assertThat(absent.getDepotErreur()).contains("fichier absent");
        assertThat(absent.getDepotTentatives()).isEqualTo(1);
        assertThat(b.messages()).hasSize(1);
    }

    @Test
    void unePanneCswebMetLePaquetEnEchecSansArreterLaPasse(@TempDir Path dossier) throws Exception {
        Path f1 = Files.writeString(dossier.resolve("a"), "x"), f2 = Files.writeString(dossier.resolve("b"), "y");
        PaquetCarte p1 = paquet(1, f1.toString()), p2 = paquet(2, f2.toString());
        when(csweb.actif()).thenReturn(true);
        when(paquets.findByStatutAndDepotCswebInOrderByPublieLe(eq(StatutPaquet.PUBLIE), any())).thenReturn(List.of(p1, p2));
        when(paquets.findById(1L)).thenReturn(Optional.of(p1));
        when(paquets.findById(2L)).thenReturn(Optional.of(p2));
        doThrow(new ErreurMetier(org.springframework.http.HttpStatus.BAD_GATEWAY, "Dépôt dans CSWeb impossible : volume absent"))
                .when(csweb).deposerFichier(any(), eq(f1));
        when(manifestes.findByEtatInOrderByDemandeLe(any())).thenReturn(List.of());

        ServiceDepotCsweb.Bilan b = depot.traiter();

        assertThat(p1.getDepotCsweb()).isEqualTo(EtatDepot.ECHEC);
        assertThat(p2.getDepotCsweb()).isEqualTo(EtatDepot.DEPOSE);
        assertThat(b.echecs()).isEqualTo(1);
        assertThat(b.paquetsDeposes()).isEqualTo(1);
    }

    @Test
    void lesManifestesEnAttenteSontRegeneresEtDeposes() {
        ManifesteEquipe m = ManifesteEquipe.builder().equipeId(3L).build();
        when(csweb.actif()).thenReturn(true);
        when(paquets.findByStatutAndDepotCswebInOrderByPublieLe(any(), any())).thenReturn(List.of());
        when(manifestes.findByEtatInOrderByDemandeLe(any())).thenReturn(List.of(m));
        when(manifestes.findById(3L)).thenReturn(Optional.of(m));
        when(serviceManifeste.construire(3L)).thenReturn(Map.of("format", 1, "equipe", "001", "univers", "1001"));

        ServiceDepotCsweb.Bilan b = depot.traiter();

        verify(csweb).deposerFichier(eq("RGPH4/equipes/1001/manifest.json"), any());
        assertThat(b.manifestesDeposes()).isEqualTo(1);
        assertThat(m.getEtat()).isEqualTo(EtatDepot.DEPOSE);
    }

    @Test
    void demanderManifestesCreeOuRemetEnAttenteLaLigneDeLEquipe() {
        ManifesteEquipe existant = ManifesteEquipe.builder().equipeId(2L).etat(EtatDepot.DEPOSE).build();
        when(manifestes.findById(2L)).thenReturn(Optional.of(existant));
        when(manifestes.findById(9L)).thenReturn(Optional.empty());
        when(csweb.actif()).thenReturn(false);
        depot.demanderManifestes(java.util.Arrays.asList(9L, null, 2L));
        assertThat(existant.getEtat()).isEqualTo(EtatDepot.EN_ATTENTE);
        verify(manifestes, Mockito.times(2)).save(any());
    }
}
