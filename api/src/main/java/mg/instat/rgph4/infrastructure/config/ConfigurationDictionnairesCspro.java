package mg.instat.rgph4.infrastructure.config;

import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;
import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Dictionnaires CSPro de CARTO2027 embarqués dans l'API (src/main/resources/cspro/, copies des .dcf de l'application mobile). */
@Configuration
public class ConfigurationDictionnairesCspro {
    @Bean public DictionnairesCarto2027 dictionnairesCarto2027() throws java.io.IOException {
        java.util.Map<String, String> sources = new java.util.LinkedHashMap<>();
        java.util.Map<String, DispositionCspro> d = new java.util.LinkedHashMap<>();
        for (String f : java.util.List.of("REF_PREZD.dcf", "BATI.dcf", "AFFECT.dcf", "EQUIPE_TERRAIN.dcf", "CAHIER_COMMUNE.dcf", "ILOT.dcf")) {
            // cahier commune et ILOT (limites des îlots, 14/12/2026) : alimentés seulement si leur .dcf est embarqué
            if ((f.equals("CAHIER_COMMUNE.dcf") || f.equals("ILOT.dcf")) && ConfigurationDictionnairesCspro.class.getResource("/cspro/" + f) == null) continue;
            DispositionCspro disp = LecteurDictionnaireCspro.depuisRessource(f);
            d.put(disp.nom(), disp);
            sources.put(disp.nom(), LecteurDictionnaireCspro.sourceRessource(f));
        }
        // Dictionnaires du mobile seul (src/main/resources/cspro/mobile/) : la plateforme n'y écrit rien, mais les déclare dans CSWeb
        // avec les autres (bouton « Dictionnaires CSPro dans CSWeb »), pour que la structure du serveur suive celle des tablettes.
        for (String f : java.util.List.of("CAHIER_FOKONTANY.dcf", "ILOT.dcf", "UD.dcf", "LOC.dcf", "MEN.dcf", "ZD.dcf", "CAHIER_DISTRICT.dcf")) {
            if (ConfigurationDictionnairesCspro.class.getResource("/cspro/mobile/" + f) == null) continue;
            String nom = new com.fasterxml.jackson.databind.ObjectMapper().readTree(LecteurDictionnaireCspro.sourceRessource("mobile/" + f)).path("name").asText(f);
            sources.put(nom, LecteurDictionnaireCspro.sourceRessource("mobile/" + f));
        }
        return new DictionnairesCarto2027(d, sources);
    }
}
