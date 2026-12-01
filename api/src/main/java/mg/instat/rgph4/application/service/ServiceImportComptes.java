package mg.instat.rgph4.application.service;

import lombok.RequiredArgsConstructor;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.DistrictRepository;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import mg.instat.rgph4.domain.service.IdentifiantsTablette;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * Import CSV des chefs d'équipe et agents cartographes : crée les équipes manquantes, puis les comptes web + tablette (CSWeb)
 * avec le login ZXXXYY et un mot de passe numérique tiré au hasard, rendu une seule fois dans le compte rendu.
 * Colonnes : equipe_code;equipe_nom;district_code;role;numero;nom;prenom;telephone;email   (role = CHEF ou AGENT ; numero YY facultatif).
 * Rejouable : un login déjà présent est mis à jour (nom, téléphone, email) sans toucher au mot de passe.
 */
@Service
@RequiredArgsConstructor
public class ServiceImportComptes {

    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final DistrictRepository districts;
    private final PasswordEncoder encodeur;
    private final ServiceUtilisateur serviceUtilisateur;
    private final ServiceJournal journal;
    @Value("${app.test.phase:1}") private int phase;

    public int phase() { return phase; }

    @Transactional
    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public Vues.ResultatImportComptes importer(InputStream csv) throws IOException {
        List<String[]> lignes = ServiceReferentiel.lireCsv(csv, 6);
        List<Vues.CompteImporte> comptes = new ArrayList<>();
        int equipesCreees = 0, crees = 0, existants = 0, erreurs = 0, n = 1;
        Map<String, Equipe> cache = new HashMap<>();
        for (String[] l : lignes) {
            n++;
            String codeEq = l[0].trim().toUpperCase(Locale.ROOT), nomEq = l[1].trim(), district = vide(l[2]);
            String roleTexte = l[3].trim().toUpperCase(Locale.ROOT), numero = l.length > 4 ? vide(l[4]) : null;
            String nom = l.length > 5 ? l[5].trim() : "", prenom = l.length > 6 ? vide(l[6]) : null;
            String tel = l.length > 7 ? vide(l[7]) : null, email = l.length > 8 ? vide(l[8]) : null;
            try {
                Role role = roleTexte.startsWith("CHEF") ? Role.CHEF_EQUIPE : roleTexte.startsWith("AGENT") ? Role.AGENT : null;
                if (role == null) throw ErreurMetier.invalide("rôle « " + l[3] + " » inconnu (CHEF ou AGENT)");
                if (nom.isEmpty()) throw ErreurMetier.invalide("nom manquant");
                if (!codeEq.matches("[A-Z0-9_-]{2,20}")) throw ErreurMetier.invalide("code d'équipe « " + codeEq + " » invalide");
                String numeroEq = IdentifiantsTablette.numeroEquipe(codeEq);
                Equipe e = cache.get(codeEq);
                if (e == null) {
                    Optional<Equipe> ex = equipes.findByCode(codeEq);
                    if (ex.isPresent()) e = ex.get();
                    else {
                        if (district != null && !districts.existsById(district)) throw ErreurMetier.invalide("district inconnu : " + district);
                        String region = district == null ? null : districts.findById(district).map(District::getRegionCode).orElse(null);
                        e = equipes.save(Equipe.builder().code(codeEq).nom(nomEq.isEmpty() ? "Équipe " + numeroEq : nomEq).regionCode(region).districtCode(district).build());
                        journal.tracer("EQUIPE_CREEE", "EQUIPE", e.getId(), Map.of("code", codeEq, "origine", "import"));
                        equipesCreees++;
                    }
                    cache.put(codeEq, e);
                }
                final Equipe eq = e;
                // Sans numéro YY : un agent déjà importé (même nom et prénom dans l'équipe) est reconnu, pour que l'import soit rejouable
                Optional<Utilisateur> homonyme = role == Role.AGENT && numero == null ? utilisateurs.findByEquipeIdAndRole(eq.getId(), Role.AGENT).stream()
                        .filter(u -> u.getNom().equalsIgnoreCase(nom) && Objects.equals(u.getPrenom() == null ? null : u.getPrenom().toLowerCase(Locale.ROOT), prenom == null ? null : prenom.toLowerCase(Locale.ROOT))).findFirst() : Optional.empty();
                String yy = role == Role.CHEF_EQUIPE ? IdentifiantsTablette.CHEF : numero != null ? String.format("%02d", Integer.parseInt(numero))
                        : homonyme.map(u -> IdentifiantsTablette.numeroAgent(u.getLogin())).orElseGet(() -> prochainNumero(eq));
                if (role == Role.AGENT && IdentifiantsTablette.CHEF.equals(yy)) throw ErreurMetier.invalide("le numéro 00 est réservé au chef d'équipe");
                String login = IdentifiantsTablette.login(phase, codeEq, yy);
                Optional<Utilisateur> existant = utilisateurs.findByLoginIgnoreCase(login);
                if (existant.isPresent()) {
                    Utilisateur u = existant.get();
                    if (!Objects.equals(u.getEquipeId(), eq.getId()) || u.getRole() != role || !u.getNom().equalsIgnoreCase(nom)) {
                        throw ErreurMetier.conflit("le login " + login + " est déjà attribué à " + u.nomComplet() + " (" + u.getRole() + ", équipe " + eq.getCode() + ")");
                    }
                    u.setNom(nom); u.setPrenom(prenom); u.setTelephone(tel); u.setEmail(email);
                    existants++;
                    comptes.add(new Vues.CompteImporte(n, "EXISTANT", codeEq, role, login, null, nom, prenom, tel, "compte déjà présent, coordonnées mises à jour"));
                    continue;
                }
                if (role == Role.CHEF_EQUIPE && utilisateurs.findByEquipeIdAndRole(eq.getId(), Role.CHEF_EQUIPE).stream().anyMatch(Utilisateur::isActif)) {
                    throw ErreurMetier.conflit("l'équipe " + codeEq + " a déjà un chef actif");
                }
                String mdp = IdentifiantsTablette.motDePasse();
                Utilisateur u = Utilisateur.builder().login(login).nom(nom).prenom(prenom).telephone(tel).email(email).role(role)
                        .equipeId(eq.getId()).regionCode(eq.getRegionCode()).districtCode(eq.getDistrictCode()).motDePasse(encodeur.encode(mdp)).build();
                utilisateurs.save(u);
                serviceUtilisateur.synchroniserCsweb(u, mdp);
                journal.tracer("UTILISATEUR_CREE", "UTILISATEUR", u.getId(), Map.of("login", login, "role", role.name(), "origine", "import"));
                crees++;
                comptes.add(new Vues.CompteImporte(n, "CREE", codeEq, role, login, mdp, nom, prenom, tel,
                        u.getCswebErreur() != null ? "compte tablette non créé dans CSWeb : " + u.getCswebErreur() : null));
            } catch (ErreurMetier | IllegalArgumentException ex) {
                erreurs++;
                comptes.add(new Vues.CompteImporte(n, "ERREUR", codeEq, null, null, null, nom, prenom, tel, ex.getMessage()));
            }
        }
        journal.tracer("IMPORT_COMPTES", "UTILISATEUR", null, Map.of("equipesCreees", equipesCreees, "crees", crees, "existants", existants, "erreurs", erreurs));
        return new Vues.ResultatImportComptes(equipesCreees, crees, existants, erreurs, comptes);
    }

    /** Prochain numéro d'agent libre dans l'équipe (01, 02, …), d'après les logins déjà attribués. */
    private String prochainNumero(Equipe e) {
        int max = 0;
        for (Utilisateur u : utilisateurs.findByEquipeIdOrderByNom(e.getId())) {
            String yy = IdentifiantsTablette.numeroAgent(u.getLogin());
            if (yy != null && IdentifiantsTablette.estLoginTablette(u.getLogin(), phase, e.getCode())) max = Math.max(max, Integer.parseInt(yy));
        }
        if (max >= 99) throw ErreurMetier.invalide("plus de numéro d'agent disponible dans l'équipe " + e.getCode());
        return String.format("%02d", max + 1);
    }

    private static String vide(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
