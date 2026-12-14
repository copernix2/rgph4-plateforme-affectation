package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.IlotRepository;
import mg.instat.rgph4.domain.repository.PaquetCarteRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.domain.service.NommageCsweb;
import mg.instat.rgph4.application.port.StockageFichiers;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dépôt des fichiers d'une pré-ZD depuis l'écran « Paquets de cartes » : la carte (.mbtiles), la limite de la pré-ZD (.geojson)
 * et les limites d'îlots (ilot_*_zzzz.geojson). Chaque dépôt remplace la version en vigueur dans CSWeb
 * (voir {@link NommageCsweb}) ; toutes les versions restent conservées côté plateforme avec leur empreinte.
 */
@Service
@RequiredArgsConstructor
public class ServiceFichiersPreZd {

    private static final Pattern NOM_ZD = Pattern.compile("^zd[_-].*?[_-]([0-9]{1,4})\\.(geo)?json$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOM_ILOT = Pattern.compile("^ilot[_-].*?[_-]([0-9A-Za-z]{1,6})\\.(geo)?json$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NOM_ILOTS = Pattern.compile("^ilots[_-].*\\.(geo)?json$", Pattern.CASE_INSENSITIVE);
    private static final byte[] ENTETE_SQLITE = "SQLite format 3\0".getBytes(StandardCharsets.US_ASCII);

    private final UtilisateurCourant courant;
    private final PaquetCarteRepository paquets;
    private final PreZdRepository preZds;
    private final IlotRepository ilots;
    private final StockageFichiers stockage;
    private final ServiceDepotCsweb depot;
    private final ServiceJournal journal;
    private final ServicePerimetre perimetre;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final mg.instat.rgph4.infrastructure.carte.LecteurMbtiles lecteurMbtiles;

    /** Historique des fichiers d'une pré-ZD (toutes versions). */
    @Transactional(readOnly = true)
    public List<Vues.PaquetVue> historique(String codePreZd) {
        perimetre.preZdVisible(codePreZd);
        return paquets.findByPreZdCodeOrderByCreeLeDesc(codePreZd).stream().map(Vues.PaquetVue::de).toList();
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public List<Vues.FichierDepose> deposer(String codePreZd, List<MultipartFile> fichiers, Integer zoneTamponM) throws IOException {
        PreZd p = preZds.findById(codePreZd).orElseThrow(() -> ErreurMetier.introuvable("Pré-ZD inconnue : " + codePreZd));
        perimetre.preZdVisible(codePreZd);
        if (fichiers == null || fichiers.isEmpty()) throw ErreurMetier.invalide("Aucun fichier reçu");
        List<Vues.FichierDepose> res = new ArrayList<>();
        for (MultipartFile f : fichiers) {
            String nom = Paths.get(Objects.requireNonNull(f.getOriginalFilename(), "Nom de fichier absent")).getFileName().toString();
            ControleFichiers.verifierEspace(Files.createDirectories(stockage.racine()), f.getSize());
            try (InputStream in = f.getInputStream()) { res.add(deposerUn(p, nom, in, zoneTamponM, OrigineFichier.utilisateur(courant.utilisateur().login(), nom))); }
        }
        if (p.getEquipeId() != null) depot.demanderManifestes(Set.of(p.getEquipeId()));
        else depot.traiterApresValidation();
        return res;
    }

    /** Recharge l'état de dépôt CSWeb des fichiers déposés, après la passe de dépôt qui suit la validation. */
    @Transactional(readOnly = true)
    public List<Vues.FichierDepose> rafraichir(List<Vues.FichierDepose> deposes) {
        return deposes.stream().map(f -> paquets.findById(f.id()).map(f::avec).orElse(f)).toList();
    }

    /**
     * Publie un fichier produit par la plateforme elle-même (limite de pré-ZD ou d'îlot générée depuis les géométries importées),
     * avec le même circuit qu'un dépôt manuel : version, empreintes, CSWeb. Le manifeste est à republier par l'appelant.
     */
    @Transactional
    public Vues.FichierDepose publierContenu(PreZd p, String nomFichier, byte[] contenu) throws IOException {
        return deposerUn(p, nomFichier, new java.io.ByteArrayInputStream(contenu), null, OrigineFichier.utilisateur(courant.utilisateur().login(), nomFichier));
    }

    /** Pré-ZD qui ont des contours d'îlots mais pas encore de fichier ilots_<code>.geojson publié (reprise après mise à jour). */
    @Transactional(readOnly = true)
    public List<PreZd> preZdSansIlotsReunis() {
        if (true) return List.of(); // refonte du 14/12/2026 : plus de fichier ilots_<code>.geojson
        List<String> codes = jdbc.queryForList("""
                SELECT p.code FROM pre_zd p
                WHERE EXISTS (SELECT 1 FROM ilots i WHERE i.pre_zd_code = p.code AND i.geom IS NOT NULL)
                  AND NOT EXISTS (SELECT 1 FROM paquets_cartes q WHERE q.type = 'LIMITE_ILOTS_PREZD' AND q.statut = 'PUBLIE' AND q.pre_zd_code = p.code)
                ORDER BY p.code""", String.class);
        return codes.isEmpty() ? List.of() : preZds.findAllById(codes);
    }

    /**
     * Publie (ou republie) le fichier lim/ilots_<code>.geojson réunissant tous les îlots de la pré-ZD qui ont un contour,
     * une Feature par îlot (propriétés pre_zd, code_csweb, ilot). Rien n'est publié tant qu'aucun îlot n'a de contour.
     * Appelé après tout changement de contour d'îlot (import SIG, dépôt d'un ilot_*.geojson, fichier trouvé dans CSWeb).
     */
    @Transactional
    public Optional<Vues.FichierDepose> publierIlotsReunis(PreZd p) throws IOException {
        if (true) return Optional.empty(); // refonte du 14/12/2026 : les limites des îlots partent dans les cas ILOT
        List<Map<String, Object>> lignes = jdbc.queryForList("SELECT numero, ST_AsGeoJSON(geom, 7) AS g FROM ilots WHERE pre_zd_code = ? AND geom IS NOT NULL ORDER BY numero", p.getCode());
        if (lignes.isEmpty()) return Optional.empty();
        String codeCsweb = NommageCsweb.codeCsweb(p.getCode());
        StringBuilder sb = new StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[");
        for (int i = 0; i < lignes.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append("{\"type\":\"Feature\",\"properties\":{\"pre_zd\":\"").append(p.getCode()).append("\",\"code_csweb\":\"").append(codeCsweb)
              .append("\",\"ilot\":\"").append(lignes.get(i).get("numero")).append("\"},\"geometry\":").append(lignes.get(i).get("g")).append('}');
        }
        sb.append("]}");
        String nom = NommageCsweb.nomFichier(TypePaquet.LIMITE_ILOTS_PREZD, p.getCode(), null);
        return Optional.of(deposerUn(p, nom, new java.io.ByteArrayInputStream(sb.toString().getBytes(StandardCharsets.UTF_8)), null,
                OrigineFichier.utilisateur(courant.utilisateur().login(), nom)));
    }

    /**
     * Enregistre un fichier trouvé directement dans le dossier map/ ou lim/ de CSWeb (copié à la main, sans passer par l'écran) :
     * nouvelle version déjà déposée, géométrie mise à jour pour un GeoJSON. Le manifeste est à republier par l'appelant.
     */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.FichierDepose enregistrerDepuisCsweb(PreZd p, Path fichier) throws IOException {
        try (InputStream in = Files.newInputStream(fichier)) {
            return deposerUn(p, fichier.getFileName().toString(), in, null, OrigineFichier.csweb());
        }
    }

    private Vues.FichierDepose deposerUn(PreZd p, String nomOrigine, InputStream source, Integer zoneTamponM, OrigineFichier origine) throws IOException {
        String minuscule = nomOrigine.toLowerCase(Locale.ROOT);
        TypePaquet type;
        String ilot = null;
        if (minuscule.endsWith(".mbtiles")) type = TypePaquet.RASTER_PREZD;
        else if (minuscule.endsWith(".geojson") || minuscule.endsWith(".json")) {
            Matcher m = NOM_ILOT.matcher(nomOrigine), z = NOM_ZD.matcher(nomOrigine);
            if (NOM_ILOTS.matcher(nomOrigine).matches()) type = TypePaquet.LIMITE_ILOTS_PREZD;
            else if (m.matches()) { type = TypePaquet.LIMITE_ILOT; ilot = numeroIlot(p, m.group(1)); }
            else if (z.matches()) { type = TypePaquet.LIMITE_ZD; ilot = z.group(1); }
            else type = TypePaquet.LIMITE_PREZD;
        } else throw ErreurMetier.invalide("Fichier « " + nomOrigine + " » : attendu .mbtiles (carte), lim_*.geojson (limite), ilot_*_zzzz.geojson (îlot) ou ilots_*.geojson (îlots réunis)");

        int version = paquets.derniereVersionPreZd(type, p.getCode(), ilot) + 1;
        String nomCsweb = NommageCsweb.nomFichier(type, p.getCode(), ilot);
        String nomInterne = nomCsweb.replaceFirst("\\.(mbtiles|geojson)$", String.format("_v%02d.$1", version));
        Path dossier = stockage.racine().resolve(p.getCommuneCode()).resolve(NommageCsweb.codeCsweb(p.getCode()));
        Files.createDirectories(dossier);
        if (source instanceof java.io.ByteArrayInputStream b) ControleFichiers.verifierEspace(dossier, b.available());
        Path tmp = Files.createTempFile(dossier, "envoi", ".part");
        MessageDigest md5, sha;
        try { md5 = MessageDigest.getInstance("MD5"); sha = MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        long taille;
        byte[] entete = new byte[16];
        try (InputStream in = new DigestInputStream(new DigestInputStream(source, md5), sha); OutputStream out = Files.newOutputStream(tmp)) {
            int lu = in.readNBytes(entete, 0, 16);
            out.write(entete, 0, lu);
            taille = lu + in.transferTo(out);
        }
        try {
            if (type == TypePaquet.RASTER_PREZD) {
                if (!Arrays.equals(entete, ENTETE_SQLITE)) throw ErreurMetier.invalide("« " + nomOrigine + " » n'est pas un MBTiles valide (base SQLite attendue)");
                lecteurMbtiles.probleme(tmp).ifPresent(d -> { throw ErreurMetier.invalide("« " + nomOrigine + " » n'est pas un MBTiles exploitable : " + d); });
            } else {
                if (taille > 50_000_000L) throw ErreurMetier.invalide("« " + nomOrigine + " » dépasse 50 Mo pour un GeoJSON");
                enregistrerGeometrie(type, p, ilot, Files.readString(tmp, StandardCharsets.UTF_8), nomOrigine);
            }
        } catch (RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }
        Path cible = dossier.resolve(nomInterne);
        Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

        String chemin = NommageCsweb.chemin(type, p.getCode(), ilot);
        List<PaquetCarte> anciens = type == TypePaquet.LIMITE_ILOT || type == TypePaquet.LIMITE_ZD
                ? paquets.findByTypeAndPreZdCodeAndIlotNumeroAndStatut(type, p.getCode(), ilot, StatutPaquet.PUBLIE)
                : paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(type, p.getCommuneCode(), p.getCode(), StatutPaquet.PUBLIE);
        anciens.forEach(a -> { a.setStatut(StatutPaquet.RETIRE); a.setDepotCsweb(EtatDepot.SANS_OBJET); });
        paquets.flush(); // l'index unique « un seul publié » exige le retrait avant l'insertion du nouveau
        Instant maintenant = Instant.now();
        PaquetCarte n = paquets.save(PaquetCarte.builder().type(type).communeCode(p.getCommuneCode()).preZdCode(p.getCode()).ilotNumero(ilot)
                .version(version).nomFichier(nomInterne).tailleOctets(taille).md5(HexFormat.of().formatHex(md5.digest()))
                .sha256(HexFormat.of().formatHex(sha.digest()))
                .zoneTamponM(type != TypePaquet.RASTER_PREZD ? null : zoneTamponM != null ? zoneTamponM
                        : anciens.stream().map(PaquetCarte::getZoneTamponM).filter(Objects::nonNull).findFirst().orElse(null)) // fichier trouvé dans CSWeb : on garde le tampon connu
                // refonte du 14/12/2026 : un GeoJSON ne va plus dans CSWeb (les limites partent dans les cas REF_PREZD et ILOT) ;
                // il ne sert qu'à mettre la géométrie à jour en base, et reste dans l'historique et les exports
                .statut(StatutPaquet.PUBLIE).depotCsweb(type.geojson() ? EtatDepot.SANS_OBJET : origine.depot()).deposeLe(origine.dejaDansCsweb() ? maintenant : null)
                .cheminStockage(cible.toString()).cheminCsweb(chemin).commentaire(origine.commentaire())
                .creePar(origine.auteur()).publiePar(origine.auteur()).publieLe(maintenant).build());
        journal.tracer(origine.dejaDansCsweb() ? "FICHIER_PREZD_TROUVE_CSWEB" : "FICHIER_PREZD_DEPOSE", "PAQUET", n.getId(), Map.of("preZd", p.getCode(), "type", type.name(), "csweb", chemin,
                "origine", nomOrigine, "md5", n.getMd5(), "remplace", anciens.stream().map(PaquetCarte::getNomFichier).toList()));
        return new Vues.FichierDepose(n.getId(), nomOrigine, type, ilot, chemin, version, taille, n.getMd5(),
                anciens.isEmpty() ? null : anciens.get(0).getNomFichier(), n.getDepotCsweb(), null);
    }

    /** Numéro d'îlot tel qu'il existe dans la plateforme (correspondance exacte, puis numérique) ; créé s'il n'existe pas. */
    private String numeroIlot(PreZd p, String zzzz) {
        if (ilots.findByPreZdCodeAndNumero(p.getCode(), zzzz).isPresent()) return zzzz;
        for (Ilot i : ilots.findByPreZdCodeOrderByNumero(p.getCode())) {
            if (i.getNumero().matches("[0-9]+") && zzzz.matches("[0-9]+") && Integer.parseInt(i.getNumero()) == Integer.parseInt(zzzz)) return i.getNumero();
        }
        ilots.save(Ilot.builder().preZdCode(p.getCode()).numero(zzzz).build());
        journal.tracer("ILOTS_CREES", "PRE_ZD", p.getCode(), Map.of("numeros", List.of(zzzz), "origine", "geojson"));
        return zzzz;
    }

    /** Lit un GeoJSON (Feature, FeatureCollection ou géométrie) et met à jour la géométrie de la pré-ZD ou de l'îlot. */
    private void enregistrerGeometrie(TypePaquet type, PreZd p, String ilot, String contenu, String nomOrigine) {
        JsonNode racine;
        try { racine = json.readTree(contenu); } catch (IOException e) { throw ErreurMetier.invalide("« " + nomOrigine + " » n'est pas un GeoJSON lisible"); }
        List<String> geoms = new ArrayList<>();
        String t = racine.path("type").asText("");
        if ("FeatureCollection".equals(t)) racine.path("features").forEach(f -> { if (f.hasNonNull("geometry")) geoms.add(f.get("geometry").toString()); });
        else if ("Feature".equals(t)) { if (racine.hasNonNull("geometry")) geoms.add(racine.get("geometry").toString()); }
        else if (racine.has("coordinates")) geoms.add(racine.toString());
        if (geoms.isEmpty()) throw ErreurMetier.invalide("« " + nomOrigine + " » ne contient aucune géométrie");
        String union = "ST_Multi(ST_CollectionExtract(ST_Union(ARRAY[" + String.join(",", Collections.nCopies(geoms.size(), "ST_SetSRID(ST_GeomFromGeoJSON(?), 4326)")) + "]), 3))";
        List<Object> args = new ArrayList<>(geoms);
        try {
            if (type == TypePaquet.LIMITE_ZD || type == TypePaquet.LIMITE_ILOTS_PREZD) {
                jdbc.queryForObject("SELECT ST_IsValid(" + union + ")", Boolean.class, args.toArray()); // vérifie seulement la lisibilité : la ZD n'a pas de table ; les îlots réunis sont dérivés des îlots
            } else if (type == TypePaquet.LIMITE_PREZD) {
                args.add(p.getCode());
                jdbc.update("UPDATE pre_zd SET geom = " + union + " WHERE code = ?", args.toArray());
            } else {
                args.add(p.getCode()); args.add(ilot);
                jdbc.update("UPDATE ilots SET geom = " + union + " WHERE pre_zd_code = ? AND numero = ?", args.toArray());
            }
        } catch (org.springframework.dao.DataAccessException e) {
            throw ErreurMetier.invalide("« " + nomOrigine + " » : géométrie invalide (" + e.getMostSpecificCause().getMessage() + ")");
        }
    }
}
