package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.EtatDepot;
import mg.instat.rgph4.domain.entity.PaquetCarte;
import mg.instat.rgph4.domain.entity.StatutPaquet;
import mg.instat.rgph4.domain.entity.TypePaquet;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.PaquetCarteRepository;
import mg.instat.rgph4.domain.service.NommageCsweb;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.StockageFichiers;
import org.springframework.cache.annotation.CacheEvict;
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
import java.util.stream.Collectors;

/**
 * Carte de la commune (map/map_ccccc.mbtiles dans CSWeb). Son absence n'empêche pas l'affectation : elle est signalée
 * dans la liste des communes et dans les contrôles du tableau de bord.
 */
@Service
@RequiredArgsConstructor
public class ServiceCarteCommune {

    private static final byte[] ENTETE_SQLITE = "SQLite format 3\0".getBytes(StandardCharsets.US_ASCII);

    private final UtilisateurCourant courant;
    private final PaquetCarteRepository paquets;
    private final CommuneRepository communes;
    private final StockageFichiers stockage;
    private final PasserelleCsweb csweb;
    private final ServiceJournal journal;
    private final ServiceDepotCsweb depot;
    private final ServicePerimetre perimetre;
    private final mg.instat.rgph4.infrastructure.carte.LecteurMbtiles lecteurMbtiles;

    /** Communes dont la carte est présente : déposée par la plateforme, ou copiée directement dans le dossier map/ de CSWeb. */
    @Transactional(readOnly = true)
    public Set<String> communesAvecCarte() {
        Set<String> res = paquets.findByStatut(StatutPaquet.PUBLIE).stream().filter(p -> p.getType() == TypePaquet.CARTE_COMMUNE)
                .map(PaquetCarte::getCommuneCode).collect(Collectors.toCollection(HashSet::new));
        csweb.fichiersPresents(NommageCsweb.DOSSIER_CARTES).stream().map(NommageCsweb::communeDeCarte).filter(Objects::nonNull).forEach(res::add);
        return res;
    }

    /**
     * Dépose (ou remplace) la carte d'une commune. Le fichier est renommé map_<code commune>.mbtiles dans CSWeb quel que soit
     * son nom d'origine (l'écran prévient en rouge quand le nom reçu diffère du nom attendu).
     */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.FichierDepose deposer(String codeCommune, MultipartFile fichier) throws IOException {
        communes.findById(codeCommune).orElseThrow(() -> ErreurMetier.introuvable("Commune inconnue : " + codeCommune));
        perimetre.communeVisible(codeCommune);
        if (fichier == null || fichier.isEmpty()) throw ErreurMetier.invalide("Aucun fichier reçu");
        String nomOrigine = Paths.get(Objects.requireNonNull(fichier.getOriginalFilename(), "Nom de fichier absent")).getFileName().toString();
        if (!nomOrigine.toLowerCase(Locale.ROOT).endsWith(".mbtiles")) throw ErreurMetier.invalide("Fichier « " + nomOrigine + " » : une carte de commune est un .mbtiles");
        try (InputStream in = fichier.getInputStream()) {
            return enregistrer(codeCommune, nomOrigine, in, fichier.getSize(), OrigineFichier.utilisateur(courant.utilisateur().login(), nomOrigine));
        }
    }

    /** Enregistre une carte de commune trouvée directement dans le dossier map/ de CSWeb (nouvelle version, déjà déposée). */
    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.FichierDepose enregistrerDepuisCsweb(String codeCommune, Path fichier) throws IOException {
        communes.findById(codeCommune).orElseThrow(() -> ErreurMetier.introuvable("Commune inconnue : " + codeCommune));
        try (InputStream in = Files.newInputStream(fichier)) {
            return enregistrer(codeCommune, fichier.getFileName().toString(), in, Files.size(fichier), OrigineFichier.csweb());
        }
    }

    private Vues.FichierDepose enregistrer(String codeCommune, String nomOrigine, InputStream source, long tailleAnnoncee, OrigineFichier origine) throws IOException {
        String attendu = NommageCsweb.nomCarteCommune(codeCommune);
        int version = paquets.derniereVersion(TypePaquet.CARTE_COMMUNE, codeCommune, null) + 1;
        String nomInterne = attendu.replaceFirst("\\.mbtiles$", String.format("_v%02d.mbtiles", version));
        Path dossier = stockage.racine().resolve(codeCommune);
        Files.createDirectories(dossier);
        ControleFichiers.verifierEspace(dossier, tailleAnnoncee);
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
        if (!Arrays.equals(entete, ENTETE_SQLITE)) {
            Files.deleteIfExists(tmp);
            throw ErreurMetier.invalide("« " + nomOrigine + " » n'est pas un MBTiles valide (base SQLite attendue)");
        }
        java.util.Optional<String> defaut = lecteurMbtiles.probleme(tmp);
        if (defaut.isPresent()) {
            Files.deleteIfExists(tmp);
            throw ErreurMetier.invalide("« " + nomOrigine + " » n'est pas un MBTiles exploitable : " + defaut.get());
        }
        Path cible = dossier.resolve(nomInterne);
        Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        String chemin = NommageCsweb.cheminCarteCommune(codeCommune);

        List<PaquetCarte> anciens = paquets.findByTypeAndCommuneCodeAndStatut(TypePaquet.CARTE_COMMUNE, codeCommune, StatutPaquet.PUBLIE);
        anciens.forEach(a -> { a.setStatut(StatutPaquet.RETIRE); a.setDepotCsweb(EtatDepot.SANS_OBJET); });
        paquets.flush(); // l'index unique « un seul publié » exige le retrait avant l'insertion du nouveau
        Instant maintenant = Instant.now();
        PaquetCarte n = paquets.save(PaquetCarte.builder().type(TypePaquet.CARTE_COMMUNE).communeCode(codeCommune).version(version)
                .nomFichier(nomInterne).tailleOctets(taille).md5(HexFormat.of().formatHex(md5.digest())).sha256(HexFormat.of().formatHex(sha.digest()))
                .statut(StatutPaquet.PUBLIE).depotCsweb(origine.depot()).deposeLe(origine.dejaDansCsweb() ? maintenant : null)
                .cheminStockage(cible.toString()).cheminCsweb(chemin).commentaire(origine.commentaire())
                .creePar(origine.auteur()).publiePar(origine.auteur()).publieLe(maintenant).build());
        journal.tracer(origine.dejaDansCsweb() ? "CARTE_COMMUNE_TROUVEE_CSWEB" : "CARTE_COMMUNE_DEPOSEE", "PAQUET", n.getId(),
                Map.of("commune", codeCommune, "csweb", chemin, "origine", nomOrigine, "md5", n.getMd5(), "remplace", anciens.stream().map(PaquetCarte::getNomFichier).toList()));
        if (!origine.dejaDansCsweb()) depot.traiterApresValidation(); // le dépôt dans CSWeb est rejoué par la file après validation
        return new Vues.FichierDepose(n.getId(), nomOrigine, TypePaquet.CARTE_COMMUNE, null, chemin, version, taille, n.getMd5(),
                anciens.isEmpty() ? null : anciens.get(0).getNomFichier(), n.getDepotCsweb(), null);
    }
}
