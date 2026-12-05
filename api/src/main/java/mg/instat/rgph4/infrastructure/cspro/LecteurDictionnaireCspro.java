package mg.instat.rgph4.infrastructure.cspro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Lit un dictionnaire CSPro 8 (.dcf au format JSON) et en tire la disposition des cas. Les dictionnaires de CARTO2027 sont
 * embarqués dans l'API (src/main/resources/cspro/) : les positions suivent toujours le .dcf, jamais un codage en dur.
 */
public final class LecteurDictionnaireCspro {
    private LecteurDictionnaireCspro() {}

    /** Texte brut d'un .dcf embarqué (pour le déclarer dans CSWeb). */
    public static String sourceRessource(String nomRessource) {
        try (InputStream in = LecteurDictionnaireCspro.class.getResourceAsStream("/cspro/" + nomRessource)) {
            if (in == null) throw new IllegalStateException("Dictionnaire CSPro absent des ressources : " + nomRessource);
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Dictionnaire CSPro illisible : " + nomRessource, e);
        }
    }

    public static DispositionCspro depuisRessource(String nomRessource) {
        try (InputStream in = LecteurDictionnaireCspro.class.getResourceAsStream("/cspro/" + nomRessource)) {
            if (in == null) throw new IllegalStateException("Dictionnaire CSPro absent des ressources : " + nomRessource);
            return lire(new ObjectMapper().readTree(in));
        } catch (IOException e) {
            throw new IllegalStateException("Dictionnaire CSPro illisible : " + nomRessource, e);
        }
    }

    public static DispositionCspro lire(JsonNode dcf) {
        if (!dcf.path("relativePositions").asBoolean(false)) {
            throw new IllegalStateException("Dictionnaire " + dcf.path("name").asText() + " : positions absolues non prises en charge");
        }
        boolean zeroFillParDefaut = dcf.path("defaults").path("zeroFill").asBoolean(false);
        JsonNode niveau = dcf.path("levels").get(0);
        List<DispositionCspro.Item> ids = items(niveau.path("ids").path("items"), zeroFillParDefaut);
        List<DispositionCspro.Enregistrement> enregistrements = new ArrayList<>();
        for (JsonNode r : niveau.path("records")) {
            enregistrements.add(new DispositionCspro.Enregistrement(r.path("name").asText(), r.path("recordType").asText(),
                    r.path("occurrences").path("maximum").asInt(1), items(r.path("items"), zeroFillParDefaut)));
        }
        return new DispositionCspro(dcf.path("name").asText(), ids, enregistrements);
    }

    private static List<DispositionCspro.Item> items(JsonNode liste, boolean zeroFillParDefaut) {
        List<DispositionCspro.Item> items = new ArrayList<>();
        for (JsonNode i : liste) {
            items.add(new DispositionCspro.Item(i.path("name").asText(), i.path("length").asInt(),
                    "alpha".equals(i.path("contentType").asText("numeric")), i.path("decimals").asInt(0),
                    i.path("zeroFill").asBoolean(zeroFillParDefaut)));
        }
        return items;
    }
}
