package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.PaquetCarteRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ServiceRapprochementCswebTest {

    PasserelleCsweb csweb = mock(PasserelleCsweb.class);
    PaquetCarteRepository paquets = mock(PaquetCarteRepository.class);
    PreZdRepository preZds = mock(PreZdRepository.class);
    CommuneRepository communes = mock(CommuneRepository.class);
    ServiceCarteCommune cartes = mock(ServiceCarteCommune.class);
    ServiceFichiersPreZd fichiers = mock(ServiceFichiersPreZd.class);
    ServiceDepotCsweb depot = mock(ServiceDepotCsweb.class);
    ServiceJournal journal = mock(ServiceJournal.class);
    Instant maintenant = Instant.parse("2026-12-05T10:00:00Z");
    ServiceRapprochementCsweb service = new ServiceRapprochementCsweb(csweb, paquets, preZds, communes, cartes, fichiers, depot, journal, Clock.fixed(maintenant, ZoneOffset.UTC));

    @TempDir Path volume;

    @BeforeEach
    void volumeCsweb() throws Exception {
        Files.createDirectories(volume.resolve("map"));
        Files.createDirectories(volume.resolve("lim"));
        when(csweb.fichiersLisibles()).thenReturn(true);
        when(csweb.fichiersPresents(anyString())).thenAnswer(i -> {
            Path d = volume.resolve(i.getArgument(0, String.class));
            try (var s = Files.list(d)) { return s.map(p -> p.getFileName().toString()).collect(java.util.stream.Collectors.toSet()); }
        });
        when(csweb.fichierLocal(anyString())).thenAnswer(i -> Optional.of(volume.resolve(i.getArgument(0, String.class))).filter(Files::isRegularFile));
        when(paquets.findByTypeAndCommuneCodeAndStatut(any(), anyString(), any())).thenReturn(List.of());
        when(paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(any(), anyString(), anyString(), any())).thenReturn(List.of());
        when(paquets.findByTypeAndPreZdCodeAndIlotNumeroAndStatut(any(), anyString(), any(), any())).thenReturn(List.of());
    }

    private Path fichier(String chemin, String contenu, Instant modifie) throws Exception {
        Path f = volume.resolve(chemin);
        Files.writeString(f, contenu);
        Files.setLastModifiedTime(f, FileTime.from(modifie));
        return f;
    }

    private static PaquetCarte publie(TypePaquet type, long taille, String md5, Instant deposeLe) {
        return PaquetCarte.builder().type(type).communeCode("11614").preZdCode("11614_004").version(1).nomFichier("x").tailleOctets(taille)
                .md5(md5).sha256("s").statut(StatutPaquet.PUBLIE).depotCsweb(EtatDepot.DEPOSE).deposeLe(deposeLe).cheminStockage("/x").creePar("t").build();
    }

    @Test
    void cswebNonLisible_rienExamine() {
        when(csweb.fichiersLisibles()).thenReturn(false);
        Vues.Rapprochement r = service.rapprocher();
        assertThat(r.cswebLisible()).isFalse();
        assertThat(r.examines()).isZero();
        verify(csweb, never()).fichiersPresents(anyString());
    }

    @Test
    void carteDeCommuneCopieeDansCsweb_enregistreeCommeNouvelleVersion() throws Exception {
        fichier("map/map_11614.mbtiles", "SQLite format 3\0...", maintenant.minusSeconds(60));
        fichier("map/carte_quelconque.mbtiles", "x", maintenant);
        when(communes.existsById("11614")).thenReturn(true);
        Vues.Rapprochement r = service.rapprocher();
        verify(cartes).enregistrerDepuisCsweb(eq("11614"), eq(volume.resolve("map/map_11614.mbtiles")));
        assertThat(r.nouveaux()).isEqualTo(1);
        assertThat(r.enregistres()).containsExactly("map/map_11614.mbtiles → commune 11614");
        assertThat(r.ignores()).hasSize(1).first().asString().contains("carte_quelconque.mbtiles");
        verify(journal).tracer(eq("RAPPROCHEMENT_CSWEB"), eq("CSWEB"), isNull(), any());
    }

    @Test
    void fichierDeposeParLaPlateforme_inchangeSansRecalcul() throws Exception {
        Path f = fichier("map/map_11614004.mbtiles", "contenu", maintenant.minusSeconds(600));
        when(preZds.findById("11614_004")).thenReturn(Optional.of(PreZd.builder().code("11614_004").communeCode("11614").numero("004").equipeId(7L).build()));
        when(paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet.RASTER_PREZD, "11614", "11614_004", StatutPaquet.PUBLIE))
                .thenReturn(List.of(publie(TypePaquet.RASTER_PREZD, Files.size(f), "pas-le-bon-md5", maintenant.minusSeconds(300))));
        Vues.Rapprochement r = service.rapprocher();
        assertThat(r.inchanges()).isEqualTo(1);
        assertThat(r.nouveaux()).isZero();
        verify(fichiers, never()).enregistrerDepuisCsweb(any(), any()); verify(fichiers, never()).publierIlotsReunis(any()); verifyNoInteractions(depot);
    }

    @Test
    void carteDePreZdRemplaceeDansCsweb_nouvelleVersionEtManifesteRepublie() throws Exception {
        fichier("map/map_11614004.mbtiles", "nouveau contenu", maintenant);
        when(preZds.findById("11614_004")).thenReturn(Optional.of(PreZd.builder().code("11614_004").communeCode("11614").numero("004").equipeId(7L).build()));
        when(paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet.RASTER_PREZD, "11614", "11614_004", StatutPaquet.PUBLIE))
                .thenReturn(List.of(publie(TypePaquet.RASTER_PREZD, 3L, "ancien", maintenant.minusSeconds(300))));
        Vues.Rapprochement r = service.rapprocher();
        verify(fichiers).enregistrerDepuisCsweb(any(PreZd.class), eq(volume.resolve("map/map_11614004.mbtiles")));
        verify(depot).demanderManifestes(Set.of(7L));
        assertThat(r.nouveaux()).isEqualTo(1);
    }

    @Test
    void memeContenuQueLaVersionPubliee_inchangeMemeSiLaDateEstPosterieure() throws Exception {
        Path f = fichier("lim/lim_11614004.geojson", "{}", maintenant);
        String md5 = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(Files.readAllBytes(f)));
        when(preZds.findById("11614_004")).thenReturn(Optional.of(PreZd.builder().code("11614_004").communeCode("11614").numero("004").build()));
        when(paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet.LIMITE_PREZD, "11614", "11614_004", StatutPaquet.PUBLIE))
                .thenReturn(List.of(publie(TypePaquet.LIMITE_PREZD, 2L, md5, maintenant.minusSeconds(300))));
        assertThat(service.rapprocher().inchanges()).isEqualTo(1);
        assertThat(service.rapprocher().inchanges()).isEqualTo(1); // second passage : signature mémorisée
        verify(fichiers, never()).enregistrerDepuisCsweb(any(), any()); verify(fichiers, never()).publierIlotsReunis(any());
    }

    @Test
    void limitesIlotEtZd_rattacheesALaPreZd_nomsHorsConventionIgnores() throws Exception {
        fichier("lim/ilot_11614004_0012.geojson", "{}", maintenant);
        fichier("lim/zd_11614004_03.geojson", "{}", maintenant);
        fichier("lim/lim_11614004_0012.geojson", "{}", maintenant);
        fichier("lim/lim_99999001.geojson", "{}", maintenant);
        when(preZds.findById("11614_004")).thenReturn(Optional.of(PreZd.builder().code("11614_004").communeCode("11614").numero("004").build()));
        when(preZds.findById("99999_001")).thenReturn(Optional.empty());
        Vues.Rapprochement r = service.rapprocher();
        assertThat(r.nouveaux()).isEqualTo(2);
        assertThat(r.ignores()).hasSize(2);
        verify(paquets).findByTypeAndPreZdCodeAndIlotNumeroAndStatut(TypePaquet.LIMITE_ILOT, "11614_004", "0012", StatutPaquet.PUBLIE);
        verify(paquets).findByTypeAndPreZdCodeAndIlotNumeroAndStatut(TypePaquet.LIMITE_ZD, "11614_004", "03", StatutPaquet.PUBLIE);
    }
}
