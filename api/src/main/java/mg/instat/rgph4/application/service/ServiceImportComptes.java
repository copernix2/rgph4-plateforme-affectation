package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.DistrictRepository;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.RegionRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import mg.instat.rgph4.domain.service.IdentifiantsTablette;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Import CSV des agents (chefs d'équipe et agents cartographes). Les équipes sont créées automatiquement, numérotées
 * de 1 à N (code 001…), et rattachées à une zone : une région ou un district. Chaque compte reçoit le login ZXXXYY
 * (Z = phase choisie à l'import, 0 formation / 1 terrain) et un mot de passe numérique rendu une seule fois.
 * Colonnes : equipe;zone;role;nom;prenom;telephone;email
 *  - equipe : numéro 1…N ; vide = même équipe que la ligne précédente (une ligne CHEF sans numéro ouvre l'équipe N+1) ;
 *  - zone   : code de région ou de district (facultatif ; la première valeur de l'équipe fait foi) ;
 *  - role   : CHEF ou AGENT.
 * Rejouable : un compte déjà présent (même login, ou même nom et prénom dans l'équipe) est mis à jour sans changer son mot de passe.
 */
@Service
@RequiredArgsConstructor
public class ServiceImportComptes {

    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final RegionRepository regions;
    private final DistrictRepository districts;
    private final PasswordEncoder encodeur;
    private final ServiceUtilisateur serviceUtilisateur;
    private final ServiceJournal journal;

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.ResultatImportComptes importer(InputStream csv, Phase phase) throws IOException {
        if (phase == null) throw ErreurMetier.invalide("Choisissez la phase : formation ou terrain");
        int z = phase.chiffre;
        List<String[]> lignes = ServiceReferentiel.lireCsv(csv, 4, false);
        List<Vues.CompteImporte> comptes = new ArrayList<>();
        int equipesCreees = 0, crees = 0, existants = 0, erreurs = 0, n = 1;
        Map<Integer, Equipe> cache = new HashMap<>();
        int courante = plusGrandNumero(z);
        int nbExistantes = courante;
        Integer numeroLigne = null;
        for (String[] l : lignes) {
            n++;
            String colEquipe = vide(l[0]), zone = vide(l[1]), roleTexte = l[2].trim().toUpperCase(Locale.ROOT);
            String nom = l.length > 3 ? l[3].trim() : "", prenom = l.length > 4 ? vide(l[4]) : null;
            String tel = l.length > 5 ? vide(l[5]) : null, email = l.length > 6 ? vide(l[6]) : null;
            String codeEq = null;
            try {
                Role role = roleTexte.startsWith("CHEF") ? Role.CHEF_EQUIPE : roleTexte.startsWith("AGENT") ? Role.AGENT : null;
                if (role == null) throw ErreurMetier.invalide("rôle « " + l[2] + " » inconnu (CHEF ou AGENT)");
                if (nom.isEmpty()) throw ErreurMetier.invalide("nom manquant");
                if (colEquipe != null) {
                    if (!colEquipe.matches("[0-9]{1,3}") || Integer.parseInt(colEquipe) == 0) throw ErreurMetier.invalide("numéro d'équipe « " + colEquipe + " » invalide (1 à 999)");
                    numeroLigne = Integer.parseInt(colEquipe);
                } else if (role == Role.CHEF_EQUIPE || numeroLigne == null) {
                    // chef sans numéro : son équipe si elle existe déjà (import rejoué), sinon l'équipe suivante
                    Integer deja = equipeDuChef(z, nom, prenom);
                    numeroLigne = deja != null ? deja : ++courante;
                }
                codeEq = String.format("%03d", numeroLigne);
                Equipe e = cache.get(numeroLigne);
                if (e == null) {
                    Optional<Equipe> ex = equipes.findByPhaseAndCode(z, codeEq);
                    if (ex.isPresent()) e = ex.get();
                    else {
                        String[] rd = zoneDe(zone);
                        e = equipes.save(Equipe.builder().code(codeEq).phase(z).nom("Équipe " + numeroLigne + (phase == Phase.FORMATION ? " (formation)" : ""))
                                .regionCode(rd[0]).districtCode(rd[1]).build());
                        journal.tracer("EQUIPE_CREEE", "EQUIPE", e.getId(), Map.of("code", codeEq, "phase", z, "origine", "import"));
                        equipesCreees++;
                    }
                    cache.put(numeroLigne, e);
                    courante = Math.max(courante, numeroLigne);
                } else if (zone != null && e.getRegionCode() == null && e.getDistrictCode() == null) {
                    String[] rd = zoneDe(zone);
                    e.setRegionCode(rd[0]); e.setDistrictCode(rd[1]);
                }
                final Equipe eq = e;
                Optional<Utilisateur> homonyme = utilisateurs.findByEquipeIdAndRole(eq.getId(), role).stream()
                        .filter(u -> u.isActif() && u.getNom().equalsIgnoreCase(nom) && Objects.equals(minuscule(u.getPrenom()), minuscule(prenom))).findFirst();
                String yy = role == Role.CHEF_EQUIPE ? IdentifiantsTablette.CHEF
                        : homonyme.map(u -> IdentifiantsTablette.numeroAgent(u.getLogin())).orElseGet(() -> prochainNumero(eq));
                String login = IdentifiantsTablette.login(z, codeEq, yy);
                Optional<Utilisateur> existant = utilisateurs.findByLoginIgnoreCase(login);
                if (existant.isPresent()) {
                    Utilisateur u = existant.get();
                    if (!Objects.equals(u.getEquipeId(), eq.getId()) || u.getRole() != role || !u.getNom().equalsIgnoreCase(nom)) {
                        throw ErreurMetier.conflit("le login " + login + " est déjà attribué à " + u.nomComplet() + " (" + (u.getRole() == Role.CHEF_EQUIPE ? "chef" : "agent") + " de l'équipe " + eq.getCode() + ")");
                    }
                    u.setPrenom(prenom); u.setTelephone(tel); u.setEmail(email);
                    u.setRegionCode(eq.getRegionCode()); u.setDistrictCode(eq.getDistrictCode());
                    existants++;
                    comptes.add(new Vues.CompteImporte(n, "EXISTANT", codeEq, zone, role, login, null, nom, prenom, tel, "compte déjà présent, coordonnées mises à jour"));
                    continue;
                }
                String mdp = IdentifiantsTablette.motDePasse();
                Utilisateur u = Utilisateur.builder().login(login).nom(nom).prenom(prenom).telephone(tel).email(email).role(role).phase(z)
                        .equipeId(eq.getId()).regionCode(eq.getRegionCode()).districtCode(eq.getDistrictCode()).motDePasse(encodeur.encode(mdp)).build();
                utilisateurs.save(u);
                serviceUtilisateur.synchroniserCsweb(u, mdp);
                journal.tracer("UTILISATEUR_CREE", "UTILISATEUR", u.getId(), Map.of("login", login, "role", role.name(), "phase", z, "origine", "import"));
                crees++;
                comptes.add(new Vues.CompteImporte(n, "CREE", codeEq, zone, role, login, mdp, nom, prenom, tel,
                        u.getCswebErreur() != null ? "compte tablette non créé dans CSWeb : " + u.getCswebErreur() : null));
            } catch (ErreurMetier | IllegalArgumentException ex) {
                erreurs++;
                comptes.add(new Vues.CompteImporte(n, "ERREUR", codeEq, zone, null, null, null, nom, prenom, tel, ex.getMessage()));
            }
        }
        journal.tracer("IMPORT_COMPTES", "UTILISATEUR", null, Map.of("phase", z, "equipesCreees", equipesCreees, "equipesExistantes", nbExistantes,
                "crees", crees, "existants", existants, "erreurs", erreurs));
        return new Vues.ResultatImportComptes(equipesCreees, crees, existants, erreurs, comptes);
    }

    /** Zone d'une équipe : code de district (région déduite) ou code de région. */
    private String[] zoneDe(String zone) {
        if (zone == null) return new String[]{null, null};
        Optional<District> d = districts.findById(zone);
        if (d.isPresent()) return new String[]{d.get().getRegionCode(), zone};
        if (regions.existsById(zone)) return new String[]{zone, null};
        throw ErreurMetier.invalide("zone « " + zone + " » inconnue : attendu un code de région ou de district");
    }

    /** Numéro de l'équipe dont cette personne est déjà le chef actif dans la phase, sinon null. */
    private Integer equipeDuChef(int phase, String nom, String prenom) {
        for (Utilisateur u : utilisateurs.findAllByOrderByLogin()) {
            if (u.getRole() != Role.CHEF_EQUIPE || !u.isActif() || !Objects.equals(u.getPhase(), phase) || u.getEquipeId() == null) continue;
            if (u.getNom().equalsIgnoreCase(nom) && Objects.equals(minuscule(u.getPrenom()), minuscule(prenom))) {
                String chiffres = equipes.findById(u.getEquipeId()).map(e -> e.getCode().replaceAll("[^0-9]", "")).orElse("");
                if (!chiffres.isEmpty() && chiffres.length() <= 3) return Integer.parseInt(chiffres);
            }
        }
        return null;
    }

    /** Plus grand numéro d'équipe déjà attribué dans la phase (les équipes importées sont numérotées à la suite). */
    private int plusGrandNumero(int phase) {
        int max = 0;
        for (Equipe e : equipes.findByPhaseOrderByCode(phase)) {
            String chiffres = e.getCode().replaceAll("[^0-9]", "");
            if (!chiffres.isEmpty() && chiffres.length() <= 3) max = Math.max(max, Integer.parseInt(chiffres));
        }
        return max;
    }

    /** Prochain numéro d'agent libre dans l'équipe (01, 02, …), d'après les logins déjà attribués. */
    private String prochainNumero(Equipe e) {
        int max = 0;
        for (Utilisateur u : utilisateurs.findByEquipeIdOrderByNom(e.getId())) {
            String yy = IdentifiantsTablette.numeroAgent(u.getLogin());
            if (yy != null && IdentifiantsTablette.estLoginTablette(u.getLogin(), e.getPhase(), e.getCode())) max = Math.max(max, Integer.parseInt(yy));
        }
        if (max >= 99) throw ErreurMetier.invalide("plus de numéro d'agent disponible dans l'équipe " + e.getCode());
        return String.format("%02d", max + 1);
    }

    private static String vide(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static String minuscule(String s) { return s == null ? null : s.trim().toLowerCase(Locale.ROOT); }
}
