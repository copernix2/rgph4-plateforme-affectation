package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.CasCsweb;
import mg.instat.rgph4.domain.repository.CasCswebRepository;
import mg.instat.rgph4.domain.service.cspro.CasCspro;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;
import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Jamais deux équipes actives sur la même pré-ZD : ce qui n'est plus voulu est retiré (statut 9, remplacé ou supprimé) avec une révision plus haute. */
class ServiceCasCswebTest {

    CasCswebRepository repo = mock(CasCswebRepository.class);
    GenerateurCasEquipe generateur = mock(GenerateurCasEquipe.class);
    PasserelleCsweb csweb = mock(PasserelleCsweb.class);
    PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    DictionnairesCarto2027 dicos = new DictionnairesCarto2027(LecteurDictionnaireCspro.depuisRessource("REF_PREZD.dcf"),
            LecteurDictionnaireCspro.depuisRessource("BATI.dcf"), LecteurDictionnaireCspro.depuisRessource("AFFECT.dcf"),
            LecteurDictionnaireCspro.depuisRessource("EQUIPE_TERRAIN.dcf"));
    ServiceCasCsweb service;
    List<CasCsweb> base = new ArrayList<>();

    @BeforeEach
    void init() {
        when(tx.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        when(csweb.actif()).thenReturn(true);
        when(repo.save(any())).thenAnswer(i -> { CasCsweb c = i.getArgument(0); if (c.getId() == null) { c.setId((long) (base.size() + 1)); base.add(c); } return c; });
        when(repo.findByEquipeIdOrderByDictionnaireAscCleAsc(any())).thenAnswer(i -> base.stream().filter(c -> Objects.equals(c.getEquipeId(), i.getArgument(0))).toList());
        when(repo.findByDictionnaireAndCle(any(), any())).thenAnswer(i -> base.stream().filter(c -> c.getDictionnaire().equals(i.getArgument(0)) && c.getCle().equals(i.getArgument(1))).findFirst());
        when(repo.aEnvoyer()).thenAnswer(i -> base.stream().filter(CasCsweb::aEnvoyer).toList());
        when(repo.findById(any())).thenAnswer(i -> base.stream().filter(c -> Objects.equals(c.getId(), i.getArgument(0))).findFirst());
        when(repo.findAllById(any())).thenAnswer(i -> { Collection<Long> ids = new ArrayList<>(); i.<Iterable<Long>>getArgument(0).forEach(ids::add); return base.stream().filter(c -> ids.contains(c.getId())).toList(); });
        service = new ServiceCasCsweb(repo, generateur, dicos, csweb, tx, Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC), e -> {});
    }

    private GenerateurCasEquipe.CasVoulu refPrezd(String equipe, String prezd, String version) {
        DispositionCspro d = dicos.refPrezd();
        Map<String, Object> ids = Map.of("RP_EQUIPE", "0" + equipe, "RP_PREZD", prezd);
        return new GenerateurCasEquipe.CasVoulu(DictionnairesCarto2027.REF_PREZD, d.cle(ids), prezd,
                d.cas(ids, List.of(new DispositionCspro.Ligne("RP_REC", Map.of("RP_VERSION", version, "RP_STATUT", 1)))), prezd);
    }

    private GenerateurCasEquipe.CasVoulu bati(String equipe, String prezd) {
        DispositionCspro d = dicos.bati();
        Map<String, Object> ids = Map.of("BT_EQUIPE", "0" + equipe, "BT_PREZD", prezd, "BT_ILOT", "00001", "BT_NUM", "001");
        return new GenerateurCasEquipe.CasVoulu(DictionnairesCarto2027.BATI, d.cle(ids), "b", d.cas(ids, List.of(new DispositionCspro.Ligne("BT_REC", Map.of("BT_SOURCE", 1)))), prezd);
    }

    @Test
    @SuppressWarnings("unchecked")
    void affectationPuisReaffectation() {
        when(generateur.generer(eq(1L), any())).thenReturn(List.of(refPrezd("001", "11105001", "1"), bati("001", "11105001")));
        ServiceCasCsweb.Bilan b = service.publier(1L);
        assertThat(b.envoyes()).isEqualTo(2);
        ArgumentCaptor<List<CasCspro>> envoi = ArgumentCaptor.forClass(List.class);
        verify(csweb).deposerCas(eq(DictionnairesCarto2027.REF_PREZD), envoi.capture());
        assertThat(envoi.getValue()).singleElement().satisfies(c -> {
            assertThat(c.cle()).isEqualTo("000111105001");
            assertThat(c.revision()).isEqualTo(1);
            assertThat(c.supprime()).isFalse();
            assertThat(c.id()).isEqualTo(CasCspro.identifiant(DictionnairesCarto2027.REF_PREZD, "000111105001"));
        });

        // rien ne change : rien n'est renvoyé
        clearInvocations(csweb);
        assertThat(service.publier(1L).envoyes()).isZero();
        verify(csweb, never()).deposerCas(any(), any());

        // la pré-ZD passe à l'équipe 002 : REF_PREZD de 001 au statut 9, son BATI supprimé, ceux de 002 créés
        when(generateur.generer(eq(1L), any())).thenReturn(List.of());
        when(generateur.generer(eq(2L), any())).thenReturn(List.of(refPrezd("002", "11105001", "1"), bati("002", "11105001")));
        service.publier(1L);
        service.publier(2L);
        CasCsweb ancien = base.stream().filter(c -> c.getCle().startsWith("0001") && c.getDictionnaire().equals(DictionnairesCarto2027.REF_PREZD)).findFirst().orElseThrow();
        assertThat(ancien.isActif()).isFalse();
        assertThat(ancien.isSupprime()).isFalse();
        assertThat(ancien.getVersion()).isEqualTo(2);
        assertThat(ancien.getEnvoyeVersion()).isEqualTo(2);
        assertThat(ancien.getTexte()).contains("\"RP_STATUT\":9").doesNotContain("\"RP_STATUT\":1"); // RP_STATUT 9 = retirée
        CasCsweb ancienBati = base.stream().filter(c -> c.getCle().startsWith("0001") && c.getDictionnaire().equals(DictionnairesCarto2027.BATI)).findFirst().orElseThrow();
        assertThat(ancienBati.isSupprime()).isTrue();
        assertThat(base.stream().filter(c -> c.getCle().startsWith("0002") && c.isActif()).count()).isEqualTo(2);
        assertThat(base.stream().filter(c -> c.getDictionnaire().equals(DictionnairesCarto2027.REF_PREZD) && c.isActif()).count()).as("une seule équipe active sur la pré-ZD").isEqualTo(1);
    }

    @Test
    void echecDeCswebGardeLeCasAEnvoyerAvecLErreur() {
        when(generateur.generer(eq(1L), any())).thenReturn(List.of(refPrezd("001", "11105001", "1")));
        doThrow(new IllegalStateException("dictionnaire absent")).when(csweb).deposerCas(any(), any());
        ServiceCasCsweb.Bilan b = service.publier(1L);
        assertThat(b.echecs()).isEqualTo(1);
        assertThat(b.messages()).singleElement().asString().contains("REF_PREZD_DICT").contains("dictionnaire absent");
        assertThat(base.get(0).aEnvoyer()).isTrue();
        assertThat(base.get(0).getErreur()).contains("dictionnaire absent");
        // version du contenu inchangée : CSWeb revenu, le même cas repart avec la même révision
        doNothing().when(csweb).deposerCas(any(), any());
        assertThat(service.envoyer().envoyes()).isEqualTo(1);
        assertThat(base.get(0).getEnvoyeVersion()).isEqualTo(1);
    }

    @Test
    void dictionnaireInconnuDeclareDepuisLaCopieEmbarqueePuisRenvoye() {
        dicos = new DictionnairesCarto2027(dicos.refPrezd(), dicos.bati(), dicos.affect(), dicos.equipeTerrain(), Map.of(DictionnairesCarto2027.REF_PREZD, "{dcf}"));
        service = new ServiceCasCsweb(repo, generateur, dicos, csweb, tx, Clock.systemUTC(), e -> {});
        when(generateur.generer(eq(1L), any())).thenReturn(List.of(refPrezd("001", "11105001", "1")));
        doThrow(new mg.instat.rgph4.domain.service.cspro.DictionnaireInconnuException(DictionnairesCarto2027.REF_PREZD)).doNothing().when(csweb).deposerCas(any(), any());
        ServiceCasCsweb.Bilan b = service.publier(1L);
        verify(csweb).declarerDictionnaire("{dcf}");
        verify(csweb, times(2)).deposerCas(eq(DictionnairesCarto2027.REF_PREZD), any());
        assertThat(b.envoyes()).isEqualTo(1);
        assertThat(b.echecs()).isZero();
    }

    @Test
    void membreRetireDevientRemplace() {
        DispositionCspro d = dicos.equipeTerrain();
        GenerateurCasEquipe.CasVoulu m = new GenerateurCasEquipe.CasVoulu(DictionnairesCarto2027.EQUIPE_TERRAIN, d.cle(Map.of("CXID", "00011")), "x",
                d.cas(Map.of("CXID", "00011"), List.of(new DispositionCspro.Ligne("OPERATEUR", Map.of("CX106", 1, "CX108", 5)))), null);
        when(generateur.generer(eq(1L), any())).thenReturn(List.of(m));
        service.publier(1L);
        when(generateur.generer(eq(1L), any())).thenReturn(List.of());
        service.publier(1L);
        assertThat(base).singleElement().satisfies(c -> {
            assertThat(c.isActif()).isFalse();
            assertThat(c.isSupprime()).isFalse();
            assertThat(d.remplacer(c.getTexte(), "CX106", 3)).isEqualTo(c.getTexte());
        });
        verify(csweb, times(2)).deposerCas(eq(DictionnairesCarto2027.EQUIPE_TERRAIN), any());
    }

    @Test
    void casDejaEcritParUneTabletteGardeSonGuid() {
        UUID guidTablette = UUID.randomUUID();
        GenerateurCasEquipe.CasVoulu b = bati("001", "11105001");
        when(generateur.generer(eq(1L), any())).thenReturn(List.of(b));
        when(csweb.casDistants(DictionnairesCarto2027.BATI, "0001")).thenReturn(Map.of(b.cle(), new CasCspro.Distant(guidTablette, "", List.of())));
        assertThat(service.publier(1L).envoyes()).isEqualTo(1);
        ArgumentCaptor<List<CasCspro>> envoi = ArgumentCaptor.captor();
        verify(csweb).deposerCas(eq(DictionnairesCarto2027.BATI), envoi.capture());
        assertThat(envoi.getValue().get(0).id()).isEqualTo(guidTablette);
        assertThat(base.get(0).getGuid()).isEqualTo(guidTablette);
        // synchro BOTH (07/12/2026) : chaque envoi suivant, retrait compris, relit CSWeb pour repartir de l'horloge de la tablette
        clearInvocations(csweb);
        when(generateur.generer(eq(1L), any())).thenReturn(List.of());
        service.publier(1L);
        verify(csweb).casDistants(DictionnairesCarto2027.BATI, "0001");
    }

    /** Cahier commune : la plateforme ne rédige que COM1 ; le questionnaire du chef (autres lignes) et l'horloge de la tablette sont repris. */
    @Test
    void cahierCommunePartageNeRemplaceQueSesLignes() {
        DispositionCspro.Item id = new DispositionCspro.Item("COM_ID", 9, true, 0, false);
        DispositionCspro com = new DispositionCspro(DictionnairesCarto2027.COMMUNE, List.of(id), List.of(
                new DispositionCspro.Enregistrement("COM1", "1", 1, List.of(new DispositionCspro.Item("COM_POP_PROJ", 8, false, 0, true), new DispositionCspro.Item("COM15", 1, false, 0, false))),
                new DispositionCspro.Enregistrement("COM2", "2", 99, List.of(new DispositionCspro.Item("COM_FKT", 3, true, 0, false)))));
        Map<String, DispositionCspro> d = new LinkedHashMap<>(dicos.dispositions()); d.put(DictionnairesCarto2027.COMMUNE, com);
        service = new ServiceCasCsweb(repo, generateur, new DictionnairesCarto2027(d, Map.of()), csweb, tx, Clock.fixed(Instant.parse("2026-12-06T06:00:00Z"), ZoneOffset.UTC), e -> {});
        String cle = "000111105"; UUID guidTablette = UUID.randomUUID();
        String texteChef = "{\"id\":{\"COM_ID\":\"" + cle + "\"},\"COM1\":{\"COM_POP_PROJ\":0,\"COM15\":3},\"COM2\":[{\"COM_FKT\":\"001\"},{\"COM_FKT\":\"002\"}]}"; // COM15 = 3 : réponse du chef dans COM1
        when(generateur.generer(eq(1L), any())).thenReturn(List.of(new GenerateurCasEquipe.CasVoulu(DictionnairesCarto2027.COMMUNE, cle, "11105",
                com.cas(Map.of("COM_ID", cle), List.of(new DispositionCspro.Ligne("COM1", Map.of("COM_POP_PROJ", 98500)))), null)));
        when(csweb.casDistants(DictionnairesCarto2027.COMMUNE, "0001")).thenReturn(Map.of(cle,
                new CasCspro.Distant(guidTablette, texteChef, List.of(Map.of("deviceId", "tablette-1", "revision", 3)))));
        assertThat(service.publier(1L).envoyes()).isEqualTo(1);
        ArgumentCaptor<List<CasCspro>> envoi = ArgumentCaptor.captor();
        verify(csweb).deposerCas(eq(DictionnairesCarto2027.COMMUNE), envoi.capture());
        CasCspro c = envoi.getValue().get(0);
        assertThat(c.id()).isEqualTo(guidTablette);
        assertThat(c.texte()).isEqualTo("{\"id\":{\"COM_ID\":\"" + cle + "\"},\"COM1\":{\"COM_POP_PROJ\":98500,\"COM15\":3},\"COM2\":[{\"COM_FKT\":\"001\"},{\"COM_FKT\":\"002\"}]}");
        assertThat(c.horloge()).containsExactly(Map.of("deviceId", "tablette-1", "revision", 3));
        assertThat(c.supprime()).isFalse();
        // la commune n'est plus voulue : le cahier reste tel quel dans CSWeb, rien n'est renvoyé
        clearInvocations(csweb);
        when(generateur.generer(eq(1L), any())).thenReturn(List.of());
        assertThat(service.publier(1L).envoyes()).isZero();
        verify(csweb, never()).deposerCas(any(), any());
        assertThat(base.get(0).isActif()).isFalse();
        assertThat(base.get(0).isSupprime()).isFalse();
    }
}
