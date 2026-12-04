package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.LigneAppareil;
import mg.instat.rgph4.application.dto.SituationSource;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.application.port.SourceAvancement;
import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.UtilisateurRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Appareils et versions des tablettes (sprint G7). L'historique de synchronisation CSWeb (cspro_sync_history) donne, pour chaque
 * login, l'identifiant de l'appareil CSPro qui a synchronisé : on en déduit les changements d'appareil (un login vu sur plusieurs
 * tablettes) et les appareils partagés (une tablette utilisée par plusieurs logins). CSWeb n'enregistre pas la version de
 * l'application : l'appli CSPro la dépose en déposant un fichier vide {@code RGPH4/versions/<login>_<version>.txt} par syncfile
 * (voir docs/DEPLOIEMENT.md § 5) ; la version attendue est {@code app.appareils.version-attendue}.
 */
@Service
public class ServiceAppareils {

    public static final String DOSSIER_VERSIONS = "RGPH4/versions";
    private static final Pattern NOM_VERSION = Pattern.compile("^(.+?)_([0-9][0-9A-Za-z._-]*)\\.txt$", Pattern.CASE_INSENSITIVE);

    private final UtilisateurRepository utilisateurs;
    private final EquipeRepository equipes;
    private final SourceAvancement sources;
    private final PasserelleCsweb csweb;
    private final ServicePerimetre perimetre;
    private final String versionAttendue;

    public ServiceAppareils(UtilisateurRepository utilisateurs, EquipeRepository equipes, SourceAvancement sources, PasserelleCsweb csweb,
                            ServicePerimetre perimetre, @Value("${app.appareils.version-attendue:}") String versionAttendue) {
        this.utilisateurs = utilisateurs; this.equipes = equipes; this.sources = sources; this.csweb = csweb; this.perimetre = perimetre;
        this.versionAttendue = versionAttendue == null ? "" : versionAttendue.trim();
    }

    @Transactional(readOnly = true)
    public Vues.TableauAppareils tableau() {
        Map<Long, Equipe> eqs = perimetre.equipesVisibles().stream().collect(Collectors.toMap(Equipe::getId, e -> e));
        List<Utilisateur> tablettes = utilisateurs.findByEquipeIdIsNotNullOrderByNom().stream()
                .filter(Utilisateur::isActif).filter(u -> eqs.containsKey(u.getEquipeId()))
                .filter(u -> u.getRole() == Role.CHEF_EQUIPE || u.getRole() == Role.AGENT).toList();
        List<LigneAppareil> hist = sources.appareils();
        SituationSource.Etat source = sources.situationSynchros().etat();
        Map<String, List<LigneAppareil>> parLogin = hist.stream().collect(Collectors.groupingBy(l -> l.login().toLowerCase()));
        Map<String, Set<String>> loginsParAppareil = new HashMap<>();
        hist.forEach(l -> loginsParAppareil.computeIfAbsent(l.appareil(), k -> new TreeSet<>()).add(l.login().toLowerCase()));
        Map<String, String> versions = versionsDeposees();
        List<Vues.AppareilVue> lignes = new ArrayList<>();
        for (Utilisateur u : tablettes) {
            String login = u.getLogin().toLowerCase();
            List<LigneAppareil> l = parLogin.getOrDefault(login, List.of()).stream().sorted(Comparator.comparing(LigneAppareil::derniere).reversed()).toList();
            List<String> appareils = l.stream().map(LigneAppareil::appareil).distinct().toList();
            String courant = appareils.isEmpty() ? null : appareils.get(0);
            List<String> partage = courant == null ? List.of() : loginsParAppareil.getOrDefault(courant, Set.of()).stream().filter(x -> !x.equals(login)).toList();
            String version = versions.get(login);
            Boolean aJour = version == null || versionAttendue.isEmpty() ? null : versionAttendue.equalsIgnoreCase(version);
            Equipe e = eqs.get(u.getEquipeId());
            lignes.add(new Vues.AppareilVue(u.getLogin(), nomComplet(u), u.getRole(), e == null ? null : e.getCode(), u.getDistrictCode(), u.getRegionCode(), appareils, courant,
                    appareils.size(), partage, l.stream().map(LigneAppareil::premiere).min(Comparator.naturalOrder()).orElse(null),
                    l.stream().map(LigneAppareil::derniere).max(Comparator.naturalOrder()).orElse(null), l.stream().mapToLong(LigneAppareil::nbSynchros).sum(), version, aJour));
        }
        return new Vues.TableauAppareils(source, versionAttendue.isEmpty() ? null : versionAttendue, lignes.size(),
                (int) lignes.stream().filter(x -> x.derniereSynchro() == null).count(), (int) lignes.stream().filter(x -> x.nbAppareils() > 1).count(),
                (int) lignes.stream().filter(x -> !x.partageAvec().isEmpty()).count(), (int) lignes.stream().filter(x -> x.version() == null).count(),
                (int) lignes.stream().filter(x -> Boolean.FALSE.equals(x.aJour())).count(), lignes);
    }

    /** Versions déposées par l'appli : nom de fichier {@code <login>_<version>.txt} dans RGPH4/versions ; la plus récente par login (ordre lexical des versions). */
    Map<String, String> versionsDeposees() {
        Map<String, String> res = new HashMap<>();
        if (!csweb.actif()) return res;
        for (String nom : csweb.fichiersPresents(DOSSIER_VERSIONS)) {
            Matcher m = NOM_VERSION.matcher(nom);
            if (!m.matches()) continue;
            String login = m.group(1).toLowerCase(), v = m.group(2);
            res.merge(login, v, (a, b) -> comparer(a, b) >= 0 ? a : b);
        }
        return res;
    }

    /** Compare deux versions numériques par segment (8.0.1 < 8.0.10 < 8.1). */
    static int comparer(String a, String b) {
        String[] x = a.split("[._-]"), y = b.split("[._-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0", q = i < y.length ? y[i] : "0";
            int c;
            try { c = Integer.compare(Integer.parseInt(p), Integer.parseInt(q)); } catch (NumberFormatException e) { c = p.compareToIgnoreCase(q); }
            if (c != 0) return c;
        }
        return 0;
    }

    private static String nomComplet(Utilisateur u) {
        return (u.getPrenom() == null ? "" : u.getPrenom() + " ") + (u.getNom() == null ? "" : u.getNom());
    }
}
