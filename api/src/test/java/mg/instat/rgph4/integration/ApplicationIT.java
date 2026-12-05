package mg.instat.rgph4.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L'application démarre avec le jeu de démonstration (PostGIS + Redis en conteneurs) et le circuit de publication
 * tient ses promesses quand CSWeb n'est pas branché : rien ne passe pour « déposé ».
 */
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.demo=true", "app.demo.mot-de-passe=Demo2026!", "app.admin.mot-de-passe=AdminTest2026!", "jwt.secret=secret-de-test-assez-long-pour-hs256-0123456789",
        "csweb.actif=false", "csweb.relance-initiale-ms=3600000", "spring.cache.type=simple"})
class ApplicationIT {

    @Container @ServiceConnection
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>(DockerImageName.parse("postgis/postgis:16-3.4-alpine").asCompatibleSubstituteFor("postgres"));

    @TempDir static Path stockage;

    @DynamicPropertySource
    static void proprietes(DynamicPropertyRegistry r) { r.add("app.stockage.dossier", () -> stockage.toString()); }

    @Autowired TestRestTemplate http;
    static String jeton;
    static long idPaquet;

    private HttpHeaders entetes() {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(jeton);
        return h;
    }

    @Test @Order(1)
    void connexionDuSuperviseurNational() {
        ResponseEntity<JsonNode> r = http.postForEntity("/api/auth/login", Map.of("login", "national.demo", "motDePasse", "Demo2026!"), JsonNode.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        jeton = r.getBody().get("jetonAcces").asText();
        assertThat(jeton).isNotBlank();
        ResponseEntity<JsonNode> refus = http.postForEntity("/api/auth/login", Map.of("login", "national.demo", "motDePasse", "faux"), JsonNode.class);
        assertThat(refus.getStatusCode().value()).isIn(400, 401);
        // les dépôts et publications de paquets sont réservés à l'administrateur et au géomaticien
        ResponseEntity<JsonNode> admin = http.postForEntity("/api/auth/login", Map.of("login", "admin", "motDePasse", "AdminTest2026!"), JsonNode.class);
        assertThat(admin.getStatusCode()).isEqualTo(HttpStatus.OK);
        jeton = admin.getBody().get("jetonAcces").asText();
    }

    @Test @Order(2)
    void etatSystemeSansCsweb() {
        ResponseEntity<JsonNode> r = http.exchange("/api/systeme/etat", HttpMethod.GET, new HttpEntity<>(entetes()), JsonNode.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody().get("cswebActif").asBoolean()).isFalse();
        assertThat(r.getBody().get("demo").asBoolean()).isTrue();
        assertThat(http.getForEntity("/api/systeme/etat", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test @Order(3)
    void envoyerPuisPublierUnRasterSansCswebLeLaisseEnAttente() throws Exception {
        Path f = mbtilesMinimal(stockage.resolve("envoi_9901_001_v01.mbtiles"));
        MultiValueMap<String, Object> corps = new LinkedMultiValueMap<>();
        corps.add("fichier", new ByteArrayResource(Files.readAllBytes(f)) { @Override public String getFilename() { return "9901_001_v01.mbtiles"; } });
        corps.add("zoneTamponM", "150");
        HttpHeaders h = entetes();
        h.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<JsonNode> envoi = http.postForEntity("/api/paquets", new HttpEntity<>(corps, h), JsonNode.class);
        assertThat(envoi.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(envoi.getBody().get("statut").asText()).isEqualTo("BROUILLON");
        assertThat(envoi.getBody().get("depotCsweb").asText()).isEqualTo("SANS_OBJET");
        idPaquet = envoi.getBody().get("id").asLong();

        ResponseEntity<JsonNode> pub = http.exchange("/api/paquets/" + idPaquet + "/publier", HttpMethod.POST, new HttpEntity<>(entetes()), JsonNode.class);
        assertThat(pub.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(pub.getBody().get("statut").asText()).isEqualTo("PUBLIE");
        assertThat(pub.getBody().get("depotCsweb").asText()).isEqualTo("EN_ATTENTE");
        assertThat(pub.getBody().get("cheminCsweb").asText()).isEqualTo("map/map_9901001.mbtiles");

        JsonNode etat = http.exchange("/api/systeme/etat", HttpMethod.GET, new HttpEntity<>(entetes()), JsonNode.class).getBody();
        assertThat(etat.get("depotsEnAttente").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(etat.get("depotsEnEchec").asLong()).isZero();

        ResponseEntity<JsonNode> relance = http.exchange("/api/systeme/depots/relancer", HttpMethod.POST, new HttpEntity<>(entetes()), JsonNode.class);
        assertThat(relance.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(relance.getBody().get("cswebActif").asBoolean()).isFalse();
        assertThat(relance.getBody().get("enAttente").asLong()).isGreaterThanOrEqualTo(1);
    }

    @Test @Order(4)
    void lesVersionsNeReculentPasEtLaCarteRepond() throws Exception {
        MultiValueMap<String, Object> corps = new LinkedMultiValueMap<>();
        corps.add("fichier", new ByteArrayResource(Files.readAllBytes(mbtilesMinimal(stockage.resolve("rejoue.mbtiles")))) { @Override public String getFilename() { return "9901_001_v01.mbtiles"; } });
        corps.add("zoneTamponM", "150");
        HttpHeaders h = entetes();
        h.setContentType(MediaType.MULTIPART_FORM_DATA);
        assertThat(http.postForEntity("/api/paquets", new HttpEntity<>(corps, h), JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ResponseEntity<JsonNode> carte = http.exchange("/api/carte/regions", HttpMethod.GET, new HttpEntity<>(entetes()), JsonNode.class);
        assertThat(carte.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(carte.getBody().get("unites").size()).isGreaterThanOrEqualTo(1);
    }

    @Test @Order(5)
    void leReferentielNationalEstChargeAuDemarrage() {
        // liste INSTAT des communes et contours COD-AB embarqués (AmorcageReferentiel) : visibles dans la carte en cascade
        ResponseEntity<JsonNode> regions = http.exchange("/api/carte/regions", HttpMethod.GET, new HttpEntity<>(entetes()), JsonNode.class);
        assertThat(regions.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(regions.getBody().get("unites").size()).isEqualTo(24); // 23 régions + région démo
        long avecContour = 0;
        for (JsonNode u : regions.getBody().get("unites")) if (u.path("avecGeometrie").asBoolean()) avecContour++;
        assertThat(avecContour).isEqualTo(24);
        ResponseEntity<JsonNode> communes = http.exchange("/api/carte/communes?district=116", HttpMethod.GET, new HttpEntity<>(entetes()), JsonNode.class);
        assertThat(communes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(communes.getBody().get("unites").size()).isEqualTo(16);
        for (JsonNode u : communes.getBody().get("unites")) assertThat(u.path("avecGeometrie").asBoolean()).as(u.path("nom").asText()).isTrue();
    }

    /** Un vrai MBTiles (SQLite avec les tables metadata et tiles) : depuis le sprint sécurité, un simple en-tête est refusé. */
    static Path mbtilesMinimal(Path p) throws Exception {
        Files.deleteIfExists(p);
        try (java.sql.Connection c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + p.toAbsolutePath());
             java.sql.Statement st = c.createStatement()) {
            st.execute("CREATE TABLE metadata (name text, value text)");
            st.execute("CREATE TABLE tiles (zoom_level integer, tile_column integer, tile_row integer, tile_data blob)");
            st.execute("INSERT INTO metadata VALUES ('format', 'png')");
        }
        return p;
    }
}
