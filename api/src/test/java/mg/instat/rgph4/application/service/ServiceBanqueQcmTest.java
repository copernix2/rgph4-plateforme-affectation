package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.QuestionQcm;
import mg.instat.rgph4.domain.repository.QuestionQcmRepository;
import mg.instat.rgph4.infrastructure.fichiers.LecteurTableauxFichiers;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Banque de questions QCM : le classeur du mobile tel quel, ou le modèle CSV. */
class ServiceBanqueQcmTest {

    private final QuestionQcmRepository repo = mock(QuestionQcmRepository.class);
    private final ServiceBanqueQcm service = new ServiceBanqueQcm(repo, new LecteurTableauxFichiers(), mock(UtilisateurCourant.class), mock(ServiceJournal.class), Clock.systemUTC());

    @SuppressWarnings("unchecked")
    private List<QuestionQcm> enregistrees() {
        ArgumentCaptor<Iterable<QuestionQcm>> c = ArgumentCaptor.forClass(Iterable.class);
        verify(repo).saveAll(c.capture());
        List<QuestionQcm> l = new ArrayList<>(); c.getValue().forEach(l::add); return l;
    }

    @Test
    void importe_le_classeur_du_mobile() throws Exception {
        try (var in = getClass().getResourceAsStream("/qcm/banque_qcm.xlsx")) {
            var r = service.importer("banque_qcm.xlsx", in);
            assertThat(r.questions()).isEqualTo(83);
        }
        QuestionQcm q1 = enregistrees().get(0);
        assertThat(q1.getNumero()).isEqualTo(1);
        assertThat(q1.getBonne()).isEqualTo(4);
        assertThat(q1.reponse(4)).startsWith("La phase");
    }

    @Test
    void importe_le_modele_csv_avec_guillemets() throws Exception {
        var r = service.importer("modele.csv", new ByteArrayInputStream(("\ufeff" + ServiceBanqueQcm.MODELE).getBytes(StandardCharsets.UTF_8)));
        assertThat(r.questions()).isEqualTo(2);
        assertThat(enregistrees().get(0).getReponseD()).isEqualTo("La phase : 0 = formation, 1 = terrain");
    }

    @Test
    void refuse_une_bonne_reponse_vide() {
        String csv = "numero;question;reponse_a;reponse_b;bonne\n5;Q ?;x;y;C\n";
        assertThatThrownBy(() -> service.importer("b.csv", new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(ErreurMetier.class).hasMessageContaining("ligne 2");
    }
}
