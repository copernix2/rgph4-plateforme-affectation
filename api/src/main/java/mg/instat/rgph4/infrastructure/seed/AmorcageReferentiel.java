package mg.instat.rgph4.infrastructure.seed;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.service.ServiceReferentiel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.Map;

/**
 * Référentiel national embarqué dans l'application, chargé au démarrage quand la base ne le contient pas encore :
 * la liste INSTAT des communes (referentiel/communes_madagascar.csv : 23 régions, 115 districts, 1 727 communes avec leur point,
 * le nombre de fokontany et de ZD prévues) puis les contours des communes (referentiel/communes_cod_ab.geojson : limites
 * COD-AB de Madagascar, HDX/OCHA–BNGRC, CC BY-IGO, rapprochées des codes INSTAT ; voir docs/donnees/cod_ab/).
 * Les régions et districts prennent la fusion des contours de leurs communes. Idempotent : la liste n'est chargée que si la base
 * n'a aucune commune (hors jeu de démonstration 99xx) ; les contours ne sont posés qu'une fois (trace CONTOURS_COD_AB_CHARGES
 * dans le journal) et seulement sur les communes qui n'en ont pas (un contour venu d'un dossier SIG est conservé).
 * APP_REFERENTIEL_CHARGER=false le désactive (tests).
 */
@Slf4j
@Component
@Order(10)
@RequiredArgsConstructor
public class AmorcageReferentiel implements ApplicationRunner {

    static final String LISTE_COMMUNES = "referentiel/communes_madagascar.csv";
    static final String CONTOURS_COMMUNES = "referentiel/communes_cod_ab.geojson";

    private final ServiceReferentiel referentiel;
    private final JdbcTemplate jdbc;
    private final mg.instat.rgph4.application.service.ServiceJournal journal;

    @Value("${app.referentiel.charger:true}") private boolean charger;

    @Override
    public void run(ApplicationArguments args) {
        if (!charger) return;
        try {
            Integer reelles = jdbc.queryForObject("SELECT count(*) FROM communes WHERE code NOT LIKE '99%'", Integer.class);
            if (reelles == null || reelles == 0) {
                try (InputStream in = new ClassPathResource(LISTE_COMMUNES).getInputStream()) {
                    Map<String, Integer> r = referentiel.importerCommunes(in);
                    log.info("Référentiel national chargé : {} régions, {} districts, {} communes, {} points", r.get("regions"), r.get("districts"), r.get("communes"), r.get("points"));
                }
            }
            Integer deja = jdbc.queryForObject("SELECT count(*) FROM journal WHERE action = 'CONTOURS_COD_AB_CHARGES'", Integer.class);
            if (deja == null || deja == 0) {
                try (InputStream in = new ClassPathResource(CONTOURS_COMMUNES).getInputStream()) {
                    Map<String, Integer> r = referentiel.importerGeometries("commune", in, true);
                    journal.tracer("CONTOURS_COD_AB_CHARGES", "REFERENTIEL", "commune", new java.util.HashMap<>(r));
                    log.info("Contours COD-AB des communes chargés : {} communes, {} déjà pourvues ou inconnues", r.get("misesAJour"), r.get("ignorees"));
                }
            }
        } catch (Exception e) {
            // le démarrage ne doit pas échouer pour le référentiel : il reste importable depuis l'écran Référentiel
            log.error("Chargement du référentiel national impossible : {}", e.getMessage());
        }
    }
}
