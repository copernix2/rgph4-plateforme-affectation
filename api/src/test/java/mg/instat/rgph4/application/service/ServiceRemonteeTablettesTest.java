package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.Decoupage;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.domain.service.cspro.CasCspro;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Remontée des tablettes : ZD soumises regroupées par commune, brouillons ignorés ; clôture recopiée sur la pré-ZD. */
class ServiceRemonteeTablettesTest {

    private static CasCspro.Distant cas(String texte) { return new CasCspro.Distant(UUID.randomUUID(), texte, List.of()); }

    private static String zd(String num, int statut, int version, String... ilots) {
        StringBuilder il = new StringBuilder();
        for (String i : ilots) il.append(il.length() == 0 ? "" : ",").append("{\"ZDI_ILOT\":\"").append(i).append("\"}");
        return "{\"id\":{\"ZD_EQUIPE\":\"1001\",\"ZD_COMMUNE\":\"11105\",\"ZD_NUM\":\"" + num + "\"},\"ZD_REC\":{\"ZD_STATUT\":" + statut
                + ",\"ZD_VERSION\":" + version + ",\"ZD_PAR\":\"100100\",\"ZD_NB_MEN\":150},\"ZD_ILOTS\":[" + il + "]}";
    }

    @Test
    @SuppressWarnings("unchecked")
    void zd_soumises_et_cloture() {
        PasserelleCsweb csweb = mock(PasserelleCsweb.class);
        EquipeRepository equipes = mock(EquipeRepository.class);
        PreZdRepository preZds = mock(PreZdRepository.class);
        ServiceDecoupage decoupages = mock(ServiceDecoupage.class);
        Equipe e = Equipe.builder().id(7L).code("001").phase(1).actif(true).build();
        PreZd p = PreZd.builder().code("11105_001").communeCode("11105").equipeId(7L).build();
        when(csweb.actif()).thenReturn(true);
        when(equipes.findAllByOrderByCode()).thenReturn(List.of(e));
        when(preZds.findByEquipeIdOrderByCode(7L)).thenReturn(List.of(p));
        when(csweb.casDistants(ServiceRemonteeTablettes.ZD, "1001")).thenReturn(Map.of(
                "a", cas(zd("001", 2, 2, "1110500100001")), "b", cas(zd("002", 2, 2, "1110500100002", "1110500400001")), "c", cas(zd("003", 1, 1, "1110500400002"))));
        when(csweb.casDistants(DictionnairesCarto2027.REF_PREZD, "1001")).thenReturn(Map.of("x", cas(
                "{\"id\":{\"RP_EQUIPE\":\"1001\",\"RP_PREZD\":\"11105001\"},\"RP_REC\":{\"RP_STATUT\":1,\"RP_CLOTURE\":1,\"RP_CLOT_DATE\":2612071430,\"RP_CLOT_PAR\":\"100100\",\"RP_CLOT_MEN\":380}}")));
        when(decoupages.recevoirDeTablette(anyLong(), anyString(), anyInt(), any(), anyList())).thenReturn(Optional.of(new Decoupage()));
        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class));
        var s = new ServiceRemonteeTablettes(csweb, equipes, preZds, decoupages, tx, Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), ZoneOffset.UTC), "Indian/Antananarivo");

        var r = s.lire();
        assertThat(r.decoupagesRecus()).isEqualTo(1);
        assertThat(r.clotures()).isEqualTo(1);
        ArgumentCaptor<List<Requetes.ZdSoumise>> zds = ArgumentCaptor.forClass(List.class);
        verify(decoupages).recevoirDeTablette(eq(7L), eq("11105"), eq(2), eq("100100"), zds.capture());
        assertThat(zds.getValue()).extracting(Requetes.ZdSoumise::numero).containsExactly("001", "002"); // le brouillon 003 n'est pas soumis
        assertThat(p.isCloturee()).isTrue();
        assertThat(p.getClotureMenages()).isEqualTo(380);
        assertThat(p.getClotureLe()).isEqualTo(Instant.parse("2026-12-07T11:30:00Z")); // 14 h 30 à Antananarivo (UTC+3)
    }
}
