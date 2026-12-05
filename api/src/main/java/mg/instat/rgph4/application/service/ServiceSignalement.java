package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.UtilisateurSession;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.StockageFichiers;
import mg.instat.rgph4.application.port.UtilisateurCourant;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Signalements (sprint G5) : un problème relevé sur le terrain ou au central (carte absente, limite erronée, tablette…)
 * est affecté à un responsable (labo SIG, cellule carto, informatique) et suivi jusqu'à sa résolution.
 * Périmètre : le chef d'équipe et l'agent voient ceux de leur équipe ; les superviseurs ceux des communes de leur territoire
 * (et des équipes qui y travaillent) ; les profils nationaux tout. Le traitement (responsable, statut, réponse) est réservé
 * aux profils d'encadrement ; chacun peut commenter ce qu'il voit.
 */
@Service
@RequiredArgsConstructor
public class ServiceSignalement {

    static final long PHOTO_MAX_OCTETS = 5L * 1024 * 1024;
    private static final Set<Role> TRAITANTS = EnumSet.of(Role.ADMIN, Role.SUPERVISEUR_NATIONAL, Role.SUPERVISEUR_REGIONAL,
            Role.SUPERVISEUR_DEPARTEMENTAL, Role.CONTROLEUR, Role.GEOMATICIEN);
    private static final Map<String, String> TYPES_PHOTO = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");

    private final SignalementRepository signalements;
    private final CommentaireSignalementRepository commentaires;
    private final CommuneRepository communes;
    private final DistrictRepository districts;
    private final EquipeRepository equipes;
    private final ServicePerimetre perimetre;
    private final UtilisateurCourant courant;
    private final StockageFichiers stockage;
    private final ServiceJournal journal;
    private final Clock horloge;

    // ------------------------------------------------------------------ lecture

    @Transactional(readOnly = true)
    public List<Vues.SignalementVue> lister(Signalement.Statut statut, Signalement.Responsable responsable, String communeCode) {
        List<Signalement> liste = visibles().stream()
                .filter(s -> statut == null || s.getStatut() == statut)
                .filter(s -> responsable == null || s.getResponsable() == responsable)
                .filter(s -> communeCode == null || communeCode.isBlank() || communeCode.equals(s.getCommuneCode()))
                .toList();
        return vues(liste, false);
    }

    @Transactional(readOnly = true)
    public Vues.SignalementVue voir(Long id) {
        return vues(List.of(visible(id)), true).get(0);
    }

    /** Tableau de bord des signalements du périmètre : par statut, par responsable, par district, avec les plus anciens. */
    @Transactional(readOnly = true)
    public Vues.SyntheseSignalements synthese() {
        List<Signalement> liste = visibles();
        Instant seuil = horloge.instant().minus(Duration.ofDays(7));
        long aTraiter = liste.stream().filter(s -> s.getStatut() == Signalement.Statut.A_TRAITER).count();
        long enCours = liste.stream().filter(s -> s.getStatut() == Signalement.Statut.EN_COURS).count();
        long resolus = liste.stream().filter(s -> s.getStatut() == Signalement.Statut.RESOLU).count();
        long rejetes = liste.stream().filter(s -> s.getStatut() == Signalement.Statut.REJETE).count();
        List<Signalement> ouverts = liste.stream().filter(ServiceSignalement::ouvert).toList();
        long anciens = ouverts.stream().filter(s -> s.getCreeLe().isBefore(seuil)).count();
        Map<String, Long> parResponsable = new TreeMap<>();
        for (Signalement.Responsable r : Signalement.Responsable.values()) parResponsable.put(r.name(), 0L);
        ouverts.forEach(s -> parResponsable.merge(s.getResponsable().name(), 1L, Long::sum));
        Map<String, Commune> cm = communesDe(liste);
        Map<String, District> dm = districts.findAll().stream().collect(Collectors.toMap(District::getCode, d -> d, (a, b) -> a));
        Map<String, List<Signalement>> parDistrict = new TreeMap<>();
        ouverts.forEach(s -> {
            Commune c = s.getCommuneCode() == null ? null : cm.get(s.getCommuneCode());
            parDistrict.computeIfAbsent(c == null ? "" : c.getDistrictCode(), k -> new ArrayList<>()).add(s);
        });
        Instant maintenant = horloge.instant();
        List<Vues.CompteurDistrict> districtsVue = parDistrict.entrySet().stream().map(e -> {
            District d = dm.get(e.getKey());
            long max = e.getValue().stream().mapToLong(s -> Duration.between(s.getCreeLe(), maintenant).toDays()).max().orElse(0);
            return new Vues.CompteurDistrict(e.getKey(), d == null ? (e.getKey().isEmpty() ? "Sans commune" : e.getKey()) : d.getNom(),
                    d == null ? null : d.getRegionCode(), e.getValue().size(), max);
        }).sorted(Comparator.comparingLong(Vues.CompteurDistrict::ouverts).reversed().thenComparing(Vues.CompteurDistrict::districtCode)).toList();
        return new Vues.SyntheseSignalements(aTraiter, enCours, resolus, rejetes, anciens, parResponsable, districtsVue);
    }

    /** Nombre de signalements ouverts par commune, pour les listes et le détail de commune. */
    @Transactional(readOnly = true)
    public Map<String, Long> ouvertsParCommune() {
        Map<String, Long> res = new HashMap<>();
        signalements.compterOuvertsParCommune().forEach(l -> res.put((String) l[0], ((Number) l[1]).longValue()));
        return res;
    }

    // ------------------------------------------------------------------ écriture

    @Transactional
    public Vues.SignalementVue creer(Requetes.CreerSignalement r) {
        UtilisateurSession u = courant.utilisateur();
        String commune = vide(r.communeCode()) ? null : perimetre.communeVisible(r.communeCode()).getCode();
        String preZd = null;
        if (!vide(r.preZdCode())) {
            PreZd p = perimetre.preZdVisible(r.preZdCode());
            preZd = p.getCode();
            if (commune == null) commune = p.getCommuneCode();
        }
        Long equipeId = r.equipeId() != null ? perimetre.equipeVisible(r.equipeId()).getId() : u.equipeId();
        Signalement s = signalements.save(Signalement.builder().categorie(r.categorie()).titre(r.titre().trim())
                .description(vide(r.description()) ? null : r.description().trim()).communeCode(commune).preZdCode(preZd).equipeId(equipeId)
                .responsable(Signalement.responsableParDefaut(r.categorie())).priorite(r.priorite() == null ? Signalement.Priorite.NORMALE : r.priorite())
                .creePar(u.login()).creeParRole(u.role().name()).creeLe(horloge.instant()).modifieLe(horloge.instant()).build());
        journal.tracer("SIGNALEMENT_CREE", "SIGNALEMENT", s.getId(), details(s));
        return vues(List.of(s), true).get(0);
    }

    /** Prise en charge : responsable, statut, priorité, réponse. Réservé aux profils d'encadrement. */
    @Transactional
    public Vues.SignalementVue traiter(Long id, Requetes.TraiterSignalement r) {
        UtilisateurSession u = courant.utilisateur();
        if (!TRAITANTS.contains(u.role())) throw ErreurMetier.interdit("Seuls les superviseurs, le contrôleur et le géomaticien traitent les signalements");
        Signalement s = visible(id);
        Instant maintenant = horloge.instant();
        if (r.responsable() != null) s.setResponsable(r.responsable());
        if (r.priorite() != null) s.setPriorite(r.priorite());
        if (r.reponse() != null) s.setReponse(vide(r.reponse()) ? null : r.reponse().trim());
        if (r.statut() != null && r.statut() != s.getStatut()) {
            if ((r.statut() == Signalement.Statut.RESOLU || r.statut() == Signalement.Statut.REJETE) && vide(s.getReponse()))
                throw ErreurMetier.invalide("Une réponse est attendue pour clore un signalement");
            s.setStatut(r.statut());
            s.setResoluLe(r.statut() == Signalement.Statut.RESOLU || r.statut() == Signalement.Statut.REJETE ? maintenant : null);
        }
        if (s.getStatut() != Signalement.Statut.A_TRAITER && s.getPrisEnChargePar() == null) s.setPrisEnChargePar(u.login());
        s.setModifieLe(maintenant);
        journal.tracer("SIGNALEMENT_TRAITE", "SIGNALEMENT", s.getId(), details(s));
        return vues(List.of(s), true).get(0);
    }

    @Transactional
    public Vues.SignalementVue commenter(Long id, Requetes.Commenter r) {
        UtilisateurSession u = courant.utilisateur();
        Signalement s = visible(id);
        commentaires.save(CommentaireSignalement.builder().signalementId(s.getId()).auteur(u.login()).role(u.role().name())
                .texte(r.texte().trim()).le(horloge.instant()).build());
        s.setModifieLe(horloge.instant());
        journal.tracer("SIGNALEMENT_COMMENTE", "SIGNALEMENT", s.getId(), Map.of("titre", s.getTitre()));
        return vues(List.of(s), true).get(0);
    }

    /** Photo jointe (JPEG, PNG ou WebP, 5 Mo au plus), une seule par signalement : la nouvelle remplace l'ancienne. */
    @Transactional
    public Vues.SignalementVue deposerPhoto(Long id, MultipartFile fichier) throws IOException {
        Signalement s = visible(id);
        if (fichier == null || fichier.isEmpty()) throw ErreurMetier.invalide("Aucun fichier reçu");
        if (fichier.getSize() > PHOTO_MAX_OCTETS) throw ErreurMetier.invalide("Photo trop lourde : 5 Mo au plus");
        String type = typePhoto(fichier);
        String ext = TYPES_PHOTO.get(type);
        if (ext == null) throw ErreurMetier.invalide("Format de photo non pris en charge (JPEG, PNG ou WebP attendu)");
        Path dossier = stockage.racine().resolve("signalements");
        Files.createDirectories(dossier);
        Path cible = dossier.resolve(id + "." + ext);
        Path tmp = Files.createTempFile(dossier, "photo", ".part");
        try { fichier.transferTo(tmp); Files.move(tmp, cible, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        finally { Files.deleteIfExists(tmp); }
        if (s.getPhotoChemin() != null && !s.getPhotoChemin().equals(cible.toString())) Files.deleteIfExists(Path.of(s.getPhotoChemin()));
        s.setPhotoChemin(cible.toString());
        s.setPhotoType(type);
        s.setModifieLe(horloge.instant());
        return vues(List.of(s), true).get(0);
    }

    public record Photo(byte[] octets, String type) {}

    @Transactional(readOnly = true)
    public Photo photo(Long id) throws IOException {
        Signalement s = visible(id);
        if (s.getPhotoChemin() == null) throw ErreurMetier.introuvable("Pas de photo pour ce signalement");
        Path p = Path.of(s.getPhotoChemin());
        if (!Files.isRegularFile(p)) throw ErreurMetier.introuvable("Photo absente du stockage");
        return new Photo(Files.readAllBytes(p), s.getPhotoType() == null ? "image/jpeg" : s.getPhotoType());
    }

    // ------------------------------------------------------------------ périmètre et vues

    private List<Signalement> visibles() {
        UtilisateurSession u = courant.utilisateur();
        if (u.voitToutLePays()) return signalements.findAllByOrderByCreeLeDesc();
        if (u.role() == Role.CHEF_EQUIPE || u.role() == Role.AGENT) {
            return u.equipeId() == null ? List.of() : signalements.findByEquipeIdOrderByCreeLeDesc(u.equipeId());
        }
        Set<String> communesVues = perimetre.communesVisibles().orElse(Set.of());
        Set<Long> equipesVues = perimetre.equipesVisibles().stream().map(Equipe::getId).collect(Collectors.toSet());
        Map<Long, Signalement> res = new LinkedHashMap<>();
        if (!communesVues.isEmpty()) signalements.findByCommuneCodeInOrderByCreeLeDesc(communesVues).forEach(s -> res.put(s.getId(), s));
        equipesVues.forEach(e -> signalements.findByEquipeIdOrderByCreeLeDesc(e).forEach(s -> res.putIfAbsent(s.getId(), s)));
        return res.values().stream().sorted(Comparator.comparing(Signalement::getCreeLe).reversed()).toList();
    }

    private Signalement visible(Long id) {
        Signalement s = signalements.findById(id).orElseThrow(() -> ErreurMetier.introuvable("Signalement introuvable"));
        UtilisateurSession u = courant.utilisateur();
        if (u.voitToutLePays() || u.login().equals(s.getCreePar())) return s;
        if (u.role() == Role.CHEF_EQUIPE || u.role() == Role.AGENT) {
            if (u.equipeId() != null && u.equipeId().equals(s.getEquipeId())) return s;
            throw ErreurMetier.interdit("Ce signalement n'est pas dans votre périmètre");
        }
        boolean ok = (s.getCommuneCode() != null && perimetre.communesVisibles().map(c -> c.contains(s.getCommuneCode())).orElse(true))
                || (s.getEquipeId() != null && perimetre.equipesVisibles().stream().anyMatch(e -> e.getId().equals(s.getEquipeId())));
        if (!ok) throw ErreurMetier.interdit("Ce signalement n'est pas dans votre périmètre");
        return s;
    }

    private List<Vues.SignalementVue> vues(List<Signalement> liste, boolean avecCommentaires) {
        if (liste.isEmpty()) return List.of();
        Map<String, Commune> cm = communesDe(liste);
        Set<Long> eqIds = liste.stream().map(Signalement::getEquipeId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, Equipe> em = eqIds.isEmpty() ? Map.of() : equipes.findAllById(eqIds).stream().collect(Collectors.toMap(Equipe::getId, e -> e));
        Map<Long, List<CommentaireSignalement>> com = new HashMap<>();
        if (avecCommentaires) commentaires.findBySignalementIdInOrderByLe(liste.stream().map(Signalement::getId).toList())
                .forEach(c -> com.computeIfAbsent(c.getSignalementId(), k -> new ArrayList<>()).add(c));
        Instant maintenant = horloge.instant();
        return liste.stream().map(s -> {
            Commune c = s.getCommuneCode() == null ? null : cm.get(s.getCommuneCode());
            Equipe e = s.getEquipeId() == null ? null : em.get(s.getEquipeId());
            Instant fin = s.getResoluLe() != null ? s.getResoluLe() : maintenant;
            return new Vues.SignalementVue(s.getId(), s.getCategorie(), s.getTitre(), s.getDescription(), s.getCommuneCode(), c == null ? null : c.getNom(),
                    c == null ? null : c.getDistrictCode(), s.getPreZdCode(), s.getEquipeId(), e == null ? null : e.getCode(), s.getResponsable(), s.getStatut(),
                    s.getPriorite(), s.getPhotoChemin() != null, s.getCreePar(), s.getCreeParRole(), s.getCreeLe(), s.getModifieLe(), s.getPrisEnChargePar(),
                    s.getResoluLe(), s.getReponse(), Math.max(0, Duration.between(s.getCreeLe(), fin).toDays()),
                    com.getOrDefault(s.getId(), List.of()).stream().map(x -> new Vues.CommentaireVue(x.getId(), x.getAuteur(), x.getRole(), x.getTexte(), x.getLe())).toList());
        }).toList();
    }

    private Map<String, Commune> communesDe(List<Signalement> liste) {
        Set<String> codes = liste.stream().map(Signalement::getCommuneCode).filter(Objects::nonNull).collect(Collectors.toSet());
        return codes.isEmpty() ? Map.of() : communes.findAllById(codes).stream().collect(Collectors.toMap(Commune::getCode, c -> c));
    }

    private static boolean ouvert(Signalement s) { return s.getStatut() == Signalement.Statut.A_TRAITER || s.getStatut() == Signalement.Statut.EN_COURS; }
    private static boolean vide(String s) { return s == null || s.isBlank(); }

    private static Map<String, Object> details(Signalement s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("titre", s.getTitre()); m.put("categorie", s.getCategorie().name()); m.put("statut", s.getStatut().name()); m.put("responsable", s.getResponsable().name());
        if (s.getCommuneCode() != null) m.put("commune", s.getCommuneCode());
        if (s.getPreZdCode() != null) m.put("preZd", s.getPreZdCode());
        return m;
    }

    private static String typePhoto(MultipartFile f) throws IOException {
        byte[] b = f.getInputStream().readNBytes(12);
        if (b.length > 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return "image/jpeg";
        if (b.length > 7 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length > 11 && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return "";
    }
}
