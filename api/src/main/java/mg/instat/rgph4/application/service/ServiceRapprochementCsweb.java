package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.PaquetCarte;
import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.entity.StatutPaquet;
import mg.instat.rgph4.domain.entity.TypePaquet;
import mg.instat.rgph4.domain.repository.CommuneRepository;
import mg.instat.rgph4.domain.repository.PaquetCarteRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.domain.service.NommageCsweb;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rapprochement avec le dossier de fichiers de CSWeb : une carte ou une limite copiée directement dans map/ ou lim/
 * (sans passer par l'écran Paquets) est reconnue à son nom, comparée à la version en vigueur et, si elle diffère,
 * enregistrée comme nouvelle version déjà déposée. La ligne de la pré-ZD ou de la commune est ainsi mise à jour,
 * le manifeste de l'équipe republié. Tourne périodiquement et à la demande (bouton de l'écran Paquets).
 * Ne lit le volume que si CSWeb est branché en mode « volume ».
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ServiceRapprochementCsweb {

    private static final Pattern CARTE_PREZD = Pattern.compile("^map_([0-9]{4,5})([0-9]{3})\\.mbtiles$", Pattern.CASE_INSENSITIVE);
    private static final Pattern LIMITE = Pattern.compile("^(lim|ilots|ilot|zd)_([0-9]{4,5})([0-9]{3})(?:_([0-9A-Za-z]{1,6}))?\\.geojson$", Pattern.CASE_INSENSITIVE);

    private final PasserelleCsweb csweb;
    private final PaquetCarteRepository paquets;
    private final PreZdRepository preZds;
    private final CommuneRepository communes;
    private final ServiceCarteCommune cartesCommunes;
    private final ServiceFichiersPreZd fichiersPreZd;
    private final ServiceDepotCsweb depot;
    private final ServiceJournal journal;
    private final Clock horloge;

    /** Signature (taille|date) des fichiers déjà comparés, pour ne pas recalculer l'empreinte à chaque passage. */
    private final Map<String, String> verifies = new ConcurrentHashMap<>();
    private volatile Vues.Rapprochement dernier;

    public Optional<Vues.Rapprochement> dernier() { return Optional.ofNullable(dernier); }

    @Scheduled(fixedDelayString = "${app.rapprochement-csweb.intervalle-ms:600000}", initialDelayString = "${app.rapprochement-csweb.initiale-ms:90000}")
    public void periodique() {
        try { rapprocher(); } catch (RuntimeException e) { log.warn("Rapprochement CSWeb impossible : {}", e.getMessage()); }
    }

    public synchronized Vues.Rapprochement rapprocher() {
        Instant debut = horloge.instant();
        List<String> enregistres = new ArrayList<>(), ignores = new ArrayList<>(), erreurs = new ArrayList<>();
        int examines = 0, nouveaux = 0, inchanges = 0;
        boolean lisible = csweb.fichiersLisibles();
        Set<Long> equipes = new HashSet<>();
        Set<String> cartes = lisible ? csweb.fichiersPresents(NommageCsweb.DOSSIER_CARTES) : Set.of();
        Set<String> limites = lisible ? csweb.fichiersPresents(NommageCsweb.DOSSIER_LIMITES) : Set.of();
        Set<String> communesAFusionner = new LinkedHashSet<>(); // communes dont une carte de pré-ZD a changé : map_ccccc.mbtiles à refaire
        for (String nom : trier(cartes)) {
            Optional<Path> f = csweb.fichierLocal(NommageCsweb.DOSSIER_CARTES + "/" + nom);
            if (f.isEmpty()) continue;
            examines++;
            String commune = NommageCsweb.communeDeCarte(nom);
            Matcher m = CARTE_PREZD.matcher(nom);
            try {
                if (commune != null) {
                    if (!communes.existsById(commune)) { ignores.add(nom + " : commune inconnue " + commune); continue; }
                    PaquetCarte courant = premier(paquets.findByTypeAndCommuneCodeAndStatut(TypePaquet.CARTE_COMMUNE, commune, StatutPaquet.PUBLIE));
                    switch (comparer(f.get(), courant)) {
                        case INCHANGE -> inchanges++;
                        case NOUVEAU -> { cartesCommunes.enregistrerDepuisCsweb(commune, f.get()); nouveaux++; enregistres.add("map/" + nom + " → commune " + commune); memoriser(f.get()); }
                    }
                } else if (m.matches()) {
                    Optional<PreZd> p = preZds.findById(m.group(1) + "_" + m.group(2));
                    if (p.isEmpty()) { ignores.add(nom + " : pré-ZD inconnue " + m.group(1) + "_" + m.group(2)); continue; }
                    PaquetCarte courant = premier(paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(TypePaquet.RASTER_PREZD, p.get().getCommuneCode(), p.get().getCode(), StatutPaquet.PUBLIE));
                    switch (comparer(f.get(), courant)) {
                        case INCHANGE -> inchanges++;
                        case NOUVEAU -> { fichiersPreZd.enregistrerDepuisCsweb(p.get(), f.get()); nouveaux++; enregistres.add("map/" + nom + " → pré-ZD " + p.get().getCode()); memoriser(f.get()); if (p.get().getEquipeId() != null) equipes.add(p.get().getEquipeId()); communesAFusionner.add(p.get().getCommuneCode()); }
                    }
                } else ignores.add(nom + " : nom hors convention (map_ccccc.mbtiles ou map_cccccppp.mbtiles)");
            } catch (IOException | RuntimeException e) {
                erreurs.add("map/" + nom + " : " + e.getMessage());
                log.warn("Rapprochement CSWeb, map/{} : {}", nom, e.getMessage());
            }
        }
        Map<String, PreZd> ilotsAReunir = new LinkedHashMap<>(); // pré-ZD dont un contour d'îlot a changé : ilots_<code>.geojson à régénérer
        for (String nom : trier(limites)) {
            Optional<Path> f = csweb.fichierLocal(NommageCsweb.DOSSIER_LIMITES + "/" + nom);
            if (f.isEmpty()) continue;
            examines++;
            Matcher m = LIMITE.matcher(nom);
            if (!m.matches()) { ignores.add(nom + " : nom hors convention (lim_, ilots_, ilot_ ou zd_ + code pré-ZD)"); continue; }
            String prefixe = m.group(1).toLowerCase(Locale.ROOT), suffixe = m.group(4);
            boolean sansSuffixe = prefixe.equals("lim") || prefixe.equals("ilots");
            if (sansSuffixe != (suffixe == null)) { ignores.add(nom + " : nom hors convention (lim_cccccppp, ilots_cccccppp ou ilot_cccccppp_zzzz / zd_cccccppp_nn)"); continue; }
            try {
                Optional<PreZd> p = preZds.findById(m.group(2) + "_" + m.group(3));
                if (p.isEmpty()) { ignores.add(nom + " : pré-ZD inconnue " + m.group(2) + "_" + m.group(3)); continue; }
                TypePaquet type = switch (prefixe) { case "ilot" -> TypePaquet.LIMITE_ILOT; case "ilots" -> TypePaquet.LIMITE_ILOTS_PREZD; case "zd" -> TypePaquet.LIMITE_ZD; default -> TypePaquet.LIMITE_PREZD; };
                PaquetCarte courant = sansSuffixe
                        ? premier(paquets.findByTypeAndCommuneCodeAndPreZdCodeAndStatut(type, p.get().getCommuneCode(), p.get().getCode(), StatutPaquet.PUBLIE))
                        : premier(paquets.findByTypeAndPreZdCodeAndIlotNumeroAndStatut(type, p.get().getCode(), suffixe, StatutPaquet.PUBLIE));
                switch (comparer(f.get(), courant)) {
                    case INCHANGE -> inchanges++;
                    case NOUVEAU -> { fichiersPreZd.enregistrerDepuisCsweb(p.get(), f.get()); nouveaux++; enregistres.add("lim/" + nom + " → pré-ZD " + p.get().getCode()); memoriser(f.get()); if (p.get().getEquipeId() != null) equipes.add(p.get().getEquipeId()); if (type == TypePaquet.LIMITE_ILOT) ilotsAReunir.put(p.get().getCode(), p.get()); }
                }
            } catch (IOException | RuntimeException e) {
                erreurs.add("lim/" + nom + " : " + e.getMessage());
                log.warn("Rapprochement CSWeb, lim/{} : {}", nom, e.getMessage());
            }
        }
        for (PreZd p : fichiersPreZd.preZdSansIlotsReunis()) { // pré-ZD importées avant la mise en place du fichier réuni
            if (!ilotsAReunir.containsKey(p.getCode())) { ilotsAReunir.put(p.getCode(), p); if (p.getEquipeId() != null) equipes.add(p.getEquipeId()); }
        }
        communesAFusionner.addAll(cartesCommunes.communesSansCarteFusionnee()); // communes dont les cartes de pré-ZD datent d'avant la fusion automatique
        for (String commune : communesAFusionner) {
            try { cartesCommunes.fusionnerCartesPreZd(commune).ifPresent(x -> enregistres.add(x.cheminCsweb() + " fusionné")); }
            catch (IOException | RuntimeException e) { erreurs.add("map/" + NommageCsweb.nomCarteCommune(commune) + " : " + e.getMessage()); }
        }
        for (PreZd p : ilotsAReunir.values()) {
            try { fichiersPreZd.publierIlotsReunis(p).ifPresent(x -> enregistres.add(x.cheminCsweb() + " régénéré")); }
            catch (IOException | RuntimeException e) { erreurs.add("lim/ilots_" + NommageCsweb.codeCsweb(p.getCode()) + ".geojson : " + e.getMessage()); }
        }
        if (!equipes.isEmpty()) depot.demanderManifestes(equipes); // les md5 des manifestes suivent les nouvelles versions
        if (nouveaux > 0) journal.tracer("RAPPROCHEMENT_CSWEB", "CSWEB", null, Map.of("nouveaux", nouveaux, "fichiers", enregistres));
        dernier = new Vues.Rapprochement(debut, lisible, examines, nouveaux, inchanges, enregistres, ignores, erreurs);
        return dernier;
    }

    enum Verdict { INCHANGE, NOUVEAU }

    /**
     * Compare le fichier du volume à la version publiée : même taille et date antérieure au dépôt par la plateforme → inchangé sans
     * calcul ; sinon empreinte MD5 (une fois par signature taille|date) et nouvelle version si elle diffère.
     */
    private Verdict comparer(Path f, PaquetCarte courant) throws IOException {
        long taille = Files.size(f);
        Instant modifie = Files.getLastModifiedTime(f).toInstant();
        String signature = taille + "|" + modifie.toEpochMilli();
        if (courant != null) {
            if (courant.getTailleOctets() == taille && courant.getDeposeLe() != null && !modifie.isAfter(courant.getDeposeLe())) return Verdict.INCHANGE;
            String connue = verifies.get(f.toString());
            if (connue != null && connue.equals(signature + "|" + courant.getMd5())) return Verdict.INCHANGE;
            String md5 = md5(f);
            if (md5.equalsIgnoreCase(courant.getMd5())) { verifies.put(f.toString(), signature + "|" + courant.getMd5()); return Verdict.INCHANGE; }
            return Verdict.NOUVEAU;
        }
        return Verdict.NOUVEAU;
    }

    private void memoriser(Path f) throws IOException {
        verifies.put(f.toString(), Files.size(f) + "|" + Files.getLastModifiedTime(f).toMillis() + "|" + md5(f));
    }

    private static String md5(Path f) throws IOException {
        try (InputStream in = Files.newInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] tampon = new byte[1 << 16];
            int n;
            while ((n = in.read(tampon)) > 0) md.update(tampon, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static PaquetCarte premier(List<PaquetCarte> l) { return l.isEmpty() ? null : l.get(0); }
    private static List<String> trier(Set<String> s) { List<String> l = new ArrayList<>(s); Collections.sort(l); return l; }
}
