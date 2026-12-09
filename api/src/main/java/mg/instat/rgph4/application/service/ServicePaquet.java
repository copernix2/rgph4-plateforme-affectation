package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.application.port.StockageFichiers;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Paquets de cartes versionnés :
 *  - raster de la pré-ZD avec zone tampon : COMMUNE_PPP_vNN.mbtiles
 *  - mosaïque vectorielle de la commune   : COMMUNE_vNN_vect.mbtiles
 * Toutes les versions sont conservées ; une seule est publiée à la fois par pré-ZD (raster) ou par commune (vecteur).
 */
@Service
@RequiredArgsConstructor
public class ServicePaquet {

    public static final Pattern NOM_RASTER = Pattern.compile("^([0-9A-Za-z]{2,8})_([0-9]{3})_v([0-9]{2})\\.mbtiles$");
    public static final Pattern NOM_VECTEUR = Pattern.compile("^([0-9A-Za-z]{2,8})_v([0-9]{2})_vect\\.mbtiles$");
    private static final byte[] ENTETE_SQLITE = "SQLite format 3\0".getBytes(java.nio.charset.StandardCharsets.US_ASCII);

    private final UtilisateurCourant courant;
    private final PaquetCarteRepository paquets;
    private final CommuneRepository communes;
    private final PreZdRepository preZds;
    private final StockageFichiers stockage;
    private final PasserelleCsweb csweb;
    private final ServiceManifeste manifeste;
    private final ServiceDepotCsweb depot;
    private final ServiceJournal journal;
    private final ServicePerimetre perimetre;
    private final mg.instat.rgph4.infrastructure.carte.LecteurMbtiles lecteurMbtiles;
    private final ServiceCarteCommune carteCommune;

    public List<Vues.PaquetVue> lister(String commune) {
        return (commune == null ? paquets.findAllByOrderByCreeLeDesc() : paquets.findByCommuneCodeOrderByCreeLeDesc(commune))
                .stream().map(Vues.PaquetVue::de).toList();
    }

    /** Décode le nom de fichier ; lève une erreur explicite si le nommage n'est pas respecté. */
    public static Object[] decoderNom(String nom) {
        Matcher r = NOM_RASTER.matcher(nom);
        if (r.matches()) return new Object[]{TypePaquet.RASTER_PREZD, r.group(1), r.group(1) + "_" + r.group(2), Integer.parseInt(r.group(3))};
        Matcher v = NOM_VECTEUR.matcher(nom);
        if (v.matches()) return new Object[]{TypePaquet.VECTEUR_COMMUNE, v.group(1), null, Integer.parseInt(v.group(2))};
        throw ErreurMetier.invalide("Nom de fichier non conforme : « " + nom + " ». Attendu COMMUNE_PPP_vNN.mbtiles (raster pré-ZD) "
                + "ou COMMUNE_vNN_vect.mbtiles (mosaïque vectorielle de la commune)");
    }

    @Transactional
    public Vues.PaquetVue envoyer(MultipartFile fichier, Integer zoneTamponM, String commentaire) throws IOException {
        String nom = Paths.get(Objects.requireNonNull(fichier.getOriginalFilename(), "Nom de fichier absent")).getFileName().toString();
        Object[] d = decoderNom(nom);
        TypePaquet type = (TypePaquet) d[0];
        String commune = (String) d[1];
        String preZd = (String) d[2];
        int version = (Integer) d[3];
        if (!communes.existsById(commune)) throw ErreurMetier.invalide("Commune inconnue : " + commune);
        perimetre.communeVisible(commune); // un géomaticien de région ne dépose que dans son périmètre
        if (preZd != null && !preZds.existsById(preZd)) throw ErreurMetier.invalide("Pré-ZD inconnue : " + preZd);
        if (paquets.existsByNomFichier(nom)) throw ErreurMetier.conflit("Le fichier " + nom + " a déjà été envoyé ; incrémentez la version");
        int derniere = paquets.derniereVersion(type, commune, preZd);
        if (version <= derniere) throw ErreurMetier.conflit("Version v" + String.format("%02d", version) + " refusée : la dernière est v" + String.format("%02d", derniere));
        if (type == TypePaquet.RASTER_PREZD && zoneTamponM == null) throw ErreurMetier.invalide("Indiquez la zone tampon (en mètres) du raster");

        Path dossier = stockage.racine().resolve(commune);
        Files.createDirectories(dossier);
        ControleFichiers.verifierEspace(dossier, fichier.getSize());
        Path tmp = Files.createTempFile(dossier, "envoi", ".part");
        MessageDigest md5, sha;
        try {
            md5 = MessageDigest.getInstance("MD5");
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        long taille;
        byte[] entete = new byte[16];
        try (InputStream in = new DigestInputStream(new DigestInputStream(fichier.getInputStream(), md5), sha);
             OutputStream out = Files.newOutputStream(tmp)) {
            int lu = in.readNBytes(entete, 0, 16);
            out.write(entete, 0, lu);
            taille = lu + in.transferTo(out);
        }
        if (!Arrays.equals(entete, ENTETE_SQLITE)) {
            Files.deleteIfExists(tmp);
            throw ErreurMetier.invalide("Le fichier n'est pas un MBTiles valide (base SQLite attendue)");
        }
        Optional<String> defaut = lecteurMbtiles.probleme(tmp);
        if (defaut.isPresent()) {
            Files.deleteIfExists(tmp);
            throw ErreurMetier.invalide("Le fichier " + nom + " n'est pas un MBTiles exploitable : " + defaut.get());
        }
        Path cible = dossier.resolve(nom);
        Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

        PaquetCarte p = paquets.save(PaquetCarte.builder().type(type).communeCode(commune).preZdCode(preZd).version(version)
                .nomFichier(nom).tailleOctets(taille).md5(HexFormat.of().formatHex(md5.digest()))
                .sha256(HexFormat.of().formatHex(sha.digest())).zoneTamponM(type == TypePaquet.RASTER_PREZD ? zoneTamponM : null)
                .cheminStockage(cible.toString()).commentaire(commentaire).creePar(courant.utilisateur().login()).build());
        journal.tracer("PAQUET_ENVOYE", "PAQUET", p.getId(), Map.of("fichier", nom, "taille", taille, "md5", p.getMd5()));
        return Vues.PaquetVue.de(p);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.PaquetVue publier(Long id) {
        PaquetCarte p = paquets.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Paquet introuvable"));
        if (p.getStatut() == StatutPaquet.PUBLIE) return Vues.PaquetVue.de(p);
        String chemin = cheminCsweb(p, csweb.racine());
        List<PaquetCarte> anciens = p.getType() == TypePaquet.RASTER_PREZD
                ? paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(p.getType(), p.getCommuneCode(), p.getPreZdCode(), StatutPaquet.PUBLIE)
                : paquets.findByTypeAndCommuneCodeAndStatut(p.getType(), p.getCommuneCode(), StatutPaquet.PUBLIE);
        anciens.forEach(a -> { a.setStatut(StatutPaquet.RETIRE); a.setDepotCsweb(EtatDepot.SANS_OBJET); });
        paquets.flush(); // l'index unique « un seul publié » exige le retrait avant la publication
        p.setStatut(StatutPaquet.PUBLIE);
        p.setCheminCsweb(chemin);
        p.setPubliePar(courant.utilisateur().login());
        p.setPublieLe(Instant.now());
        p.setDepotCsweb(EtatDepot.EN_ATTENTE);
        p.setDepotErreur(null);
        paquets.flush();
        journal.tracer("PAQUET_PUBLIE", "PAQUET", id, Map.of("fichier", p.getNomFichier(),
                "remplace", anciens.stream().map(PaquetCarte::getNomFichier).toList()));
        depot.demanderManifestes(manifeste.equipesDeLaCommune(p.getCommuneCode()));
        if (p.getType() == TypePaquet.RASTER_PREZD) {
            try { carteCommune.fusionnerCartesPreZd(p.getCommuneCode()); }
            catch (IOException e) { throw new java.io.UncheckedIOException(e); }
        }
        return Vues.PaquetVue.de(p);
    }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.PaquetVue retirer(Long id) {
        PaquetCarte p = paquets.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Paquet introuvable"));
        p.setStatut(StatutPaquet.RETIRE);
        p.setDepotCsweb(EtatDepot.SANS_OBJET);
        paquets.flush();
        journal.tracer("PAQUET_RETIRE", "PAQUET", id, Map.of("fichier", p.getNomFichier()));
        depot.demanderManifestes(manifeste.equipesDeLaCommune(p.getCommuneCode()));
        return Vues.PaquetVue.de(p);
    }

    /** Chemin CSWeb d'un paquet : convention map/ et lim/ pour les fichiers de pré-ZD, RGPH4/cartes/ pour la mosaïque de commune. */
    public static String cheminCsweb(PaquetCarte p, String racine) {
        if (p.getCheminCsweb() != null) return p.getCheminCsweb();
        if (p.getType() == TypePaquet.VECTEUR_COMMUNE) return racine + "/cartes/" + p.getCommuneCode() + "/" + p.getNomFichier();
        return mg.instat.rgph4.domain.service.NommageCsweb.chemin(p.getType(), p.getPreZdCode(), p.getIlotNumero());
    }

    /** Vue d'un paquet relue hors transaction, après la passe de dépôt. */
    public Vues.PaquetVue vue(Long id) { return Vues.PaquetVue.de(lire(id)); }

    public PaquetCarte lire(Long id) {
        return paquets.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Paquet introuvable"));
    }
}
