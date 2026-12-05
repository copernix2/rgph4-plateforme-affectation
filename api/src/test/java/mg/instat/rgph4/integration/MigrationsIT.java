package mg.instat.rgph4.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Les migrations Flyway V1 à V11 s'appliquent sur un PostGIS vierge, et les règles portées par la base tiennent. */
@Testcontainers
class MigrationsIT {

    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>(DockerImageName.parse("postgis/postgis:16-3.4-alpine").asCompatibleSubstituteFor("postgres"));

    static JdbcTemplate jdbc;

    @BeforeAll
    static void migrer() {
        PGSimpleDataSource ds = new PGSimpleDataSource();
        ds.setUrl(PG.getJdbcUrl());
        ds.setUser(PG.getUsername());
        ds.setPassword(PG.getPassword());
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
    }

    @Test
    void toutesLesMigrationsSontAppliquees() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);
        assertThat(n).isGreaterThanOrEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT PostGIS_Version()", String.class)).contains("3.");
    }

    @Test
    void uneSeuleVersionParCleEtUnSeulPaquetPublie() {
        jdbc.update("INSERT INTO regions(code, nom) VALUES ('98','R') ON CONFLICT DO NOTHING");
        jdbc.update("INSERT INTO districts(code, nom, region_code) VALUES ('9801','D','98') ON CONFLICT DO NOTHING");
        jdbc.update("INSERT INTO communes(code, nom, district_code) VALUES ('9801','C','9801') ON CONFLICT DO NOTHING");
        jdbc.update("INSERT INTO pre_zd(code, commune_code, numero) VALUES ('9801_001','9801','001') ON CONFLICT DO NOTHING");
        String ins = "INSERT INTO paquets_cartes(type, commune_code, pre_zd_code, version, nom_fichier, taille_octets, md5, sha256, statut, chemin_stockage, cree_par) "
                + "VALUES ('RASTER_PREZD','9801','9801_001',?,?,1,'a','b',?,'/x',?)";
        jdbc.update(ins, 1, "f1", "PUBLIE", "t");
        assertThatThrownBy(() -> jdbc.update(ins, 1, "f1bis", "BROUILLON", "t")).isInstanceOf(DuplicateKeyException.class);
        assertThatThrownBy(() -> jdbc.update(ins, 2, "f2", "PUBLIE", "t")).isInstanceOf(DuplicateKeyException.class);
        jdbc.update(ins, 2, "f2", "BROUILLON", "t");
        assertThat(jdbc.queryForObject("SELECT depot_csweb FROM paquets_cartes WHERE nom_fichier = 'f2'", String.class)).isEqualTo("SANS_OBJET");
    }

    @Test
    void recalculDesPointsDepuisLesContours() {
        jdbc.update("INSERT INTO regions(code, nom) VALUES ('97','R') ON CONFLICT DO NOTHING");
        jdbc.update("INSERT INTO districts(code, nom, region_code) VALUES ('9701','D','97') ON CONFLICT DO NOTHING");
        jdbc.update("INSERT INTO communes(code, nom, district_code, geom) VALUES ('9701','C','9701', ST_Multi(ST_MakeEnvelope(47.5,-18.9,47.6,-18.8,4326))) ON CONFLICT DO NOTHING");
        mg.instat.rgph4.infrastructure.seed.Amorcage.recalculerPoints(jdbc);
        Double x = jdbc.queryForObject("SELECT ST_X(point) FROM communes WHERE code = '9701'", Double.class);
        assertThat(x).isBetween(47.5, 47.6);
        assertThat(jdbc.queryForObject("SELECT point IS NOT NULL FROM districts WHERE code = '9701'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject("SELECT point IS NOT NULL FROM regions WHERE code = '97'", Boolean.class)).isTrue();
    }
}
