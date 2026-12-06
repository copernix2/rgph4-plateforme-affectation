package mg.instat.rgph4.infrastructure.config;

import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;
import mg.instat.rgph4.infrastructure.cspro.LecteurDictionnaireCspro;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Dictionnaires CSPro de CARTO2027 embarqués dans l'API (src/main/resources/cspro/, copies des .dcf de l'application mobile). */
@Configuration
public class ConfigurationDictionnairesCspro {
    @Bean public DictionnairesCarto2027 dictionnairesCarto2027() {
        java.util.Map<String, String> sources = new java.util.LinkedHashMap<>();
        java.util.Map<String, DispositionCspro> d = new java.util.LinkedHashMap<>();
        for (String f : java.util.List.of("REF_PREZD.dcf", "BATI.dcf", "AFFECT.dcf", "EQUIPE_TERRAIN.dcf", "CAHIER_COMMUNE.dcf")) {
            if (f.equals("CAHIER_COMMUNE.dcf") && ConfigurationDictionnairesCspro.class.getResource("/cspro/" + f) == null) continue; // en attente du .dcf final
            DispositionCspro disp = LecteurDictionnaireCspro.depuisRessource(f);
            d.put(disp.nom(), disp);
            sources.put(disp.nom(), LecteurDictionnaireCspro.sourceRessource(f));
        }
        return new DictionnairesCarto2027(d, sources);
    }
}
