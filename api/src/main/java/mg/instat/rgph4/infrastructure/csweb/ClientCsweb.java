package mg.instat.rgph4.infrastructure.csweb;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.service.ErreurMetier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** Appels à CSWeb Community : jeton OAuth du compte de service, comptes des tablettes, fichiers (cartes et manifestes). */
@Slf4j
@Component
public class ClientCsweb implements mg.instat.rgph4.application.port.PasserelleCsweb {

    private final CswebProperties props;
    private final RestClient http;
    private String jeton;
    private Instant jetonExpire = Instant.EPOCH;

    public ClientCsweb(CswebProperties props) {
        this.props = props;
        // HTTP/1.1 et corps bufferisé (Content-Length) : Apache/PHP de CSWeb ne gère ni l'upgrade h2c ni toujours le chunked
        var client = java.net.http.HttpClient.newBuilder().version(java.net.http.HttpClient.Version.HTTP_1_1)
                .connectTimeout(java.time.Duration.ofSeconds(10)).build();
        var fabrique = new org.springframework.http.client.JdkClientHttpRequestFactory(client);
        fabrique.setReadTimeout(java.time.Duration.ofMinutes(5));
        this.http = RestClient.builder().baseUrl(props.urlApi() == null ? "http://csweb-app/api" : props.urlApi())
                .requestFactory(new org.springframework.http.client.BufferingClientHttpRequestFactory(fabrique)).build();
    }

    @Override public boolean actif() { return props.actif(); }

    private synchronized String jeton() {
        if (jeton != null && Instant.now().isBefore(jetonExpire)) return jeton;
        Map<String, String> corps = Map.of("client_id", props.clientId(), "client_secret", props.clientSecret(),
                "grant_type", "password", "username", props.compteService(), "password", props.motDePasseService());
        JsonNode rep = http.post().uri("/token").contentType(MediaType.APPLICATION_JSON).body(corps)
                .retrieve().body(JsonNode.class);
        if (rep == null || !rep.hasNonNull("access_token")) throw new IllegalStateException("CSWeb n'a pas renvoyé de jeton");
        jeton = rep.get("access_token").asText();
        jetonExpire = Instant.now().plusSeconds(Math.max(60, rep.path("expires_in").asLong(3600) - 60));
        return jeton;
    }

    /** Crée ou met à jour le compte de tablette. motDePasse peut être null pour une mise à jour sans changement. */
    @Override public void enregistrerCompte(String login, String prenom, String nom, String email, String telephone, String motDePasse) {
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("username", login);
        u.put("firstName", prenom == null || prenom.isBlank() ? "-" : prenom);
        u.put("lastName", nom);
        u.put("email", email == null ? "" : email);
        u.put("phone", telephone == null ? "" : telephone);
        // le schéma JSON de CSWeb exige le rôle sous forme de chaîne ("1"), un entier est rejeté (et renvoyé en 404)
        u.put("role", String.valueOf(props.roleTablette()));
        if (motDePasse != null) u.put("password", motDePasse);
        try {
            http.put().uri("/users/{login}", login).header("Authorization", "Bearer " + jeton())
                    .contentType(MediaType.APPLICATION_JSON).body(u).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            if (motDePasse == null) throw ErreurMetier.invalide("Compte absent de CSWeb : recréez le compte tablette pour le créer");
            try {
                http.post().uri("/users").header("Authorization", "Bearer " + jeton())
                        .contentType(MediaType.APPLICATION_JSON).body(u).retrieve().toBodilessEntity();
            } catch (HttpClientErrorException.NotFound e2) {
                // CSWeb répond 404 quand le corps ne passe pas sa validation JSON
                throw new IllegalStateException("CSWeb a refusé le compte " + login + " (données invalides, voir le journal CSWeb)");
            }
        }
    }

    /** CSWeb n'a pas d'état « désactivé » : le compte de tablette est supprimé ; il est recréé à la réactivation. */
    @Override public void supprimerCompte(String login) {
        try {
            http.delete().uri("/users/{login}", login).header("Authorization", "Bearer " + jeton()).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound ignore) {
            // déjà absent
        }
    }

    /** Dépose un fichier dans l'arborescence CSWeb (chemin relatif à la racine des fichiers CSWeb). */
    @Override public void deposerFichier(String cheminRelatif, Path source) {
        try {
            if ("api".equalsIgnoreCase(props.modeFichiers())) {
                byte[] contenu = Files.readAllBytes(source);
                String md5 = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(contenu));
                http.put().uri("/files/" + cheminRelatif + "/content").header("Authorization", "Bearer " + jeton())
                        .header("Content-MD5", md5).contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .body(contenu).retrieve().toBodilessEntity();
            } else {
                Path cible = Paths.get(props.dossierFichiers()).resolve(cheminRelatif).normalize();
                if (!cible.startsWith(Paths.get(props.dossierFichiers()).normalize())) throw new IllegalArgumentException("Chemin hors racine");
                Files.createDirectories(cible.getParent());
                Path tmp = cible.resolveSibling(cible.getFileName() + ".part");
                Files.copy(source, tmp, StandardCopyOption.REPLACE_EXISTING);
                try {
                    // lisible par Apache (www-data) dans le conteneur CSWeb
                    Files.setPosixFilePermissions(tmp, java.nio.file.attribute.PosixFilePermissions.fromString("rw-r--r--"));
                } catch (UnsupportedOperationException ignore) {
                    // système de fichiers non POSIX
                }
                Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (IOException | RestClientException | java.security.NoSuchAlgorithmException e) {
            log.error("Dépôt CSWeb impossible pour {} : {}", cheminRelatif, e.getMessage());
            throw new ErreurMetier(HttpStatus.BAD_GATEWAY, "Dépôt dans CSWeb impossible : " + e.getMessage());
        }
    }

    /**
     * Noms des fichiers présents dans un dossier de l'arborescence CSWeb (mode « volume » : lecture directe du volume partagé).
     * Vide en mode « api » ou si le dossier est illisible : seuls les dépôts faits par la plateforme sont alors connus.
     */
    @Override public java.util.Set<String> fichiersPresents(String dossier) {
        if (!actif() || "api".equalsIgnoreCase(props.modeFichiers()) || props.dossierFichiers() == null) return java.util.Set.of();
        Path d = Paths.get(props.dossierFichiers()).resolve(dossier).normalize();
        if (!Files.isDirectory(d)) return java.util.Set.of();
        try (java.util.stream.Stream<Path> s = Files.list(d)) {
            return s.filter(Files::isRegularFile).map(x -> x.getFileName().toString()).collect(java.util.stream.Collectors.toSet());
        } catch (IOException e) {
            log.warn("Lecture du dossier CSWeb {} impossible : {}", dossier, e.getMessage());
            return java.util.Set.of();
        }
    }

    @Override public boolean fichiersLisibles() {
        return actif() && !"api".equalsIgnoreCase(props.modeFichiers()) && props.dossierFichiers() != null && Files.isDirectory(Paths.get(props.dossierFichiers()));
    }

    @Override public java.util.Optional<Path> fichierLocal(String cheminRelatif) {
        if (!actif() || "api".equalsIgnoreCase(props.modeFichiers()) || props.dossierFichiers() == null) return java.util.Optional.empty();
        Path racine = Paths.get(props.dossierFichiers()).normalize();
        Path f = racine.resolve(cheminRelatif).normalize();
        if (!f.startsWith(racine) || !Files.isRegularFile(f)) return java.util.Optional.empty();
        return java.util.Optional.of(f);
    }

    @Override public String racine() { return props.racine() == null ? "RGPH4" : props.racine(); }

    /**
     * Écrit des cas dans un dictionnaire : POST /dictionaries/{dict}/cases, le format de synchronisation des tablettes (CSPro 7.5+ :
     * « level-1 » = JSON compact du niveau tel que CSEntry 8 le lit, horloge vectorielle). L'appareil déclaré est « plateforme » ; CSWeb garde une mise à jour
     * quand l'horloge envoyée n'est pas inférieure à la sienne, d'où la révision incrémentée à chaque envoi.
     */
    @Override public void deposerCas(String dictionnaire, java.util.List<mg.instat.rgph4.domain.service.cspro.CasCspro> cas) {
        if (cas.isEmpty()) return;
        java.util.List<Map<String, Object>> corps = new java.util.ArrayList<>();
        for (var c : cas) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.id().toString());
            m.put("caseids", c.cle());
            m.put("label", c.libelle() == null ? "" : c.libelle());
            m.put("level-1", c.texte());
            m.put("deleted", c.supprime());
            m.put("verified", false);
            m.put("clock", horloge(c));
            corps.add(m);
        }
        try {
            http.post().uri("/dictionaries/{dict}/cases", dictionnaire).header("Authorization", "Bearer " + jeton())
                    .header("x-csw-device", mg.instat.rgph4.domain.service.cspro.CasCspro.APPAREIL)
                    .contentType(MediaType.APPLICATION_JSON).body(corps).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            // CSWeb répond 404 quand le dictionnaire n'est pas déclaré (et aussi quand le corps ne passe pas sa validation)
            throw new mg.instat.rgph4.domain.service.cspro.DictionnaireInconnuException(dictionnaire);
        } catch (RestClientException e) {
            throw new IllegalStateException("Écriture des cas " + dictionnaire + " refusée par CSWeb : " + e.getMessage());
        }
    }

    /** GET /dictionaries/{dict}/cases filtré par l'en-tête x-csw-universe : clé du cas → guid, texte et horloge. Un cas écrit d'abord par
     *  une tablette (AFFECT du chef, cahier commune) garde ainsi son guid et ses autres enregistrements quand la plateforme le réécrit. */
    @Override public java.util.Map<String, mg.instat.rgph4.domain.service.cspro.CasCspro.Distant> casDistants(String dictionnaire, String univers) {
        java.util.Map<String, mg.instat.rgph4.domain.service.cspro.CasCspro.Distant> parCle = new LinkedHashMap<>();
        try {
            com.fasterxml.jackson.databind.JsonNode liste = http.get().uri("/dictionaries/{dict}/cases", dictionnaire)
                    .header("Authorization", "Bearer " + jeton())
                    .header("x-csw-device", mg.instat.rgph4.domain.service.cspro.CasCspro.APPAREIL)
                    .header("x-csw-universe", univers)
                    .retrieve().body(com.fasterxml.jackson.databind.JsonNode.class);
            if (liste == null || !liste.isArray()) return parCle; // CSWeb répond un tableau, vide s'il n'y a aucun cas
            for (com.fasterxml.jackson.databind.JsonNode c : liste) {
                if (!c.hasNonNull("id") || !c.hasNonNull("caseids")) continue;
                java.util.List<Map<String, Object>> horloge = new java.util.ArrayList<>();
                if (c.get("clock") != null && c.get("clock").isArray()) {
                    for (com.fasterxml.jackson.databind.JsonNode h : c.get("clock")) {
                        if (h.hasNonNull("deviceId")) horloge.add(Map.of("deviceId", h.get("deviceId").asText(), "revision", h.path("revision").asInt(0)));
                    }
                }
                try {
                    parCle.put(c.get("caseids").asText(), new mg.instat.rgph4.domain.service.cspro.CasCspro.Distant(
                            java.util.UUID.fromString(c.get("id").asText()), c.path("level-1").asText(""), horloge, c.path("deleted").asBoolean(false)));
                } catch (IllegalArgumentException ignore) { /* guid illisible */ }
            }
            return parCle;
        } catch (HttpClientErrorException.NotFound e) {
            return parCle; // dictionnaire pas encore déclaré
        } catch (RestClientException e) {
            throw new IllegalStateException("Lecture des cas " + dictionnaire + " refusée par CSWeb : " + e.getMessage());
        }
    }

    /** Horloge vectorielle envoyée : celle que CSWeb détient (autres appareils) avec l'entrée de la plateforme portée à sa révision,
     *  pour que la mise à jour soit strictement postérieure et ne passe pas par la fusion de conflit de CSWeb. */
    private static java.util.List<Map<String, Object>> horloge(mg.instat.rgph4.domain.service.cspro.CasCspro c) {
        java.util.List<Map<String, Object>> h = new java.util.ArrayList<>();
        if (c.horloge() != null) for (Map<String, Object> e : c.horloge()) {
            if (!mg.instat.rgph4.domain.service.cspro.CasCspro.APPAREIL.equals(e.get("deviceId"))) h.add(e);
        }
        h.add(Map.of("deviceId", mg.instat.rgph4.domain.service.cspro.CasCspro.APPAREIL, "revision", c.revision()));
        return h;
    }

    /** Déclare le dictionnaire dans CSWeb (ou le met à jour s'il existe) : POST /dictionaries/ avec le texte du .dcf. */
    @Override public void declarerDictionnaire(String contenuDcf) {
        try {
            http.post().uri("/dictionaries/").header("Authorization", "Bearer " + jeton())
                    .contentType(MediaType.TEXT_PLAIN).body(contenuDcf.getBytes(java.nio.charset.StandardCharsets.UTF_8)).retrieve().toBodilessEntity();
        } catch (RestClientException e) {
            throw new IllegalStateException("Déclaration du dictionnaire refusée par CSWeb : " + e.getMessage());
        }
    }
}
