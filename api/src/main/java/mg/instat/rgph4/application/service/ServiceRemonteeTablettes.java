package mg.instat.rgph4.application.service;

import mg.instat.rgph4.application.dto.Requetes;
import mg.instat.rgph4.application.dto.Vues;
import mg.instat.rgph4.application.port.PasserelleCsweb;
import mg.instat.rgph4.domain.entity.Equipe;
import mg.instat.rgph4.domain.entity.PreZd;
import mg.instat.rgph4.domain.repository.EquipeRepository;
import mg.instat.rgph4.domain.repository.PreZdRepository;
import mg.instat.rgph4.domain.service.NommageCsweb;
import mg.instat.rgph4.domain.service.cspro.CasCspro;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.LectureCasTablette;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Remontée des tablettes (décision d'Oumar du 07/12/2026) : la plateforme relit dans CSWeb, équipe par équipe (univers ZXXX),
 *  - ZD_DICT : les ZD que le chef a soumises (statut 2) ; celles d'une même commune forment une proposition de découpage enregistrée
 *    pour validation par le central (ServiceDecoupage.recevoirDeTablette) ;
 *  - REF_PREZD_DICT : la clôture de chaque pré-ZD (RP_CLOTURE, date, auteur, îlots, unités, ménages), recopiée sur la pré-ZD.
 * Toutes les 10 minutes, et à la demande (POST /api/systeme/csweb/remontee).
 */
@Service
public class ServiceRemonteeTablettes {

    private static final Logger log = LoggerFactory.getLogger(ServiceRemonteeTablettes.class);
    public static final String ZD = "ZD_DICT";
    static final int ZD_SOUMISE = 2;
    private static final DateTimeFormatter HORODATAGE = DateTimeFormatter.ofPattern("yyMMddHHmm");

    private final PasserelleCsweb csweb;
    private final EquipeRepository equipes;
    private final PreZdRepository preZds;
    private final ServiceDecoupage decoupages;
    private final TransactionTemplate tx;
    private final Clock horloge;
    private final ZoneId fuseau;
    private volatile Vues.Remontee derniere;

    public ServiceRemonteeTablettes(PasserelleCsweb csweb, EquipeRepository equipes, PreZdRepository preZds, ServiceDecoupage decoupages, TransactionTemplate tx,
                                    Clock horloge, @Value("${app.alertes.metier.fuseau:Indian/Antananarivo}") String fuseau) {
        this.csweb = csweb; this.equipes = equipes; this.preZds = preZds; this.decoupages = decoupages; this.tx = tx; this.horloge = horloge;
        ZoneId z; try { z = ZoneId.of(fuseau); } catch (Exception e) { z = ZoneId.of("Indian/Antananarivo"); } this.fuseau = z;
    }

    public Optional<Vues.Remontee> derniere() { return Optional.ofNullable(derniere); }

    @Scheduled(fixedDelayString = "${app.remontee-tablettes.intervalle-ms:600000}", initialDelayString = "${app.remontee-tablettes.initiale-ms:120000}")
    public void periodique() {
        try { lire(); } catch (RuntimeException e) { log.warn("Remontée des tablettes impossible : {}", e.getMessage()); }
    }

    @CacheEvict(cacheNames = "reporting", allEntries = true)
    public synchronized Vues.Remontee lire() {
        Instant debut = horloge.instant();
        if (!csweb.actif()) return derniere = new Vues.Remontee(debut, false, 0, 0, 0, List.of());
        int equipesLues = 0, decoupagesRecus = 0, clotures = 0;
        List<String> erreurs = new ArrayList<>();
        for (Equipe e : equipes.findAllByOrderByCode()) {
            if (!e.isActif()) continue;
            equipesLues++;
            try { clotures += clotures(e); } catch (RuntimeException ex) { erreurs.add("clôtures " + e.univers() + " : " + ex.getMessage()); }
            try { decoupagesRecus += decoupages(e); } catch (RuntimeException ex) { erreurs.add("ZD " + e.univers() + " : " + ex.getMessage()); }
        }
        if (decoupagesRecus + clotures > 0) log.info("Remontée des tablettes : {} découpage(s) reçu(s), {} clôture(s) mise(s) à jour", decoupagesRecus, clotures);
        return derniere = new Vues.Remontee(debut, true, equipesLues, decoupagesRecus, clotures, erreurs);
    }

    /** Recopie sur les pré-ZD de l'équipe la clôture saisie par le chef ; retourne le nombre de pré-ZD modifiées. */
    int clotures(Equipe e) {
        Map<String, CasCspro.Distant> cas = csweb.casDistants(DictionnairesCarto2027.REF_PREZD, e.univers());
        if (cas.isEmpty()) return 0;
        Map<String, LectureCasTablette.ClotureLue> lues = new HashMap<>();
        for (CasCspro.Distant d : cas.values()) {
            if (d.supprime()) continue;
            LectureCasTablette.cloture(d.texte()).filter(c -> e.univers().equals(c.equipe())).ifPresent(c -> lues.put(c.preZd(), c));
        }
        Integer n = tx.execute(s -> {
            int modifiees = 0;
            for (PreZd p : preZds.findByEquipeIdOrderByCode(e.getId())) {
                LectureCasTablette.ClotureLue c = lues.get(NommageCsweb.codeCsweb(p.getCode()));
                if (c == null) continue;
                Instant le = date(c.date());
                boolean change = p.isCloturee() != c.cloturee() || !Objects.equals(p.getClotureLe(), le) || !Objects.equals(p.getCloturePar(), c.par())
                        || !Objects.equals(p.getClotureIlots(), c.ilots()) || !Objects.equals(p.getClotureUd(), c.unites()) || !Objects.equals(p.getClotureMenages(), c.menages());
                if (!change) continue;
                p.setCloturee(c.cloturee()); p.setClotureLe(le); p.setCloturePar(c.par());
                p.setClotureIlots(c.ilots()); p.setClotureUd(c.unites()); p.setClotureMenages(c.menages());
                preZds.save(p);
                modifiees++;
            }
            return modifiees;
        });
        return n == null ? 0 : n;
    }

    /** Enregistre, commune par commune, la dernière proposition soumise par la tablette ; retourne le nombre de découpages nouveaux. */
    int decoupages(Equipe e) {
        Map<String, CasCspro.Distant> cas = csweb.casDistants(ZD, e.univers());
        if (cas.isEmpty()) return 0;
        Map<String, List<LectureCasTablette.ZdLue>> parCommune = new TreeMap<>();
        for (CasCspro.Distant d : cas.values()) {
            LectureCasTablette.zd(d.texte(), d.supprime())
                    .filter(z -> e.univers().equals(z.equipe()) && !z.supprimee() && z.statut() == ZD_SOUMISE)
                    .ifPresent(z -> parCommune.computeIfAbsent(z.commune(), k -> new ArrayList<>()).add(z));
        }
        int recus = 0;
        for (Map.Entry<String, List<LectureCasTablette.ZdLue>> c : parCommune.entrySet()) {
            List<LectureCasTablette.ZdLue> zds = c.getValue().stream().sorted(Comparator.comparing(LectureCasTablette.ZdLue::numero)).toList();
            int version = zds.stream().mapToInt(LectureCasTablette.ZdLue::version).max().orElse(0);
            if (version <= 0) continue;
            String par = zds.stream().map(LectureCasTablette.ZdLue::par).filter(Objects::nonNull).findFirst().orElse(null);
            List<Requetes.ZdSoumise> soumises = zds.stream()
                    .map(z -> new Requetes.ZdSoumise(z.numero(), z.ilots(), z.menages(), z.population())).toList();
            if (decoupages.recevoirDeTablette(e.getId(), c.getKey(), version, par, soumises).isPresent()) recus++;
        }
        return recus;
    }

    private Instant date(String aammjjhhmm) {
        if (aammjjhhmm == null || aammjjhhmm.chars().allMatch(ch -> ch == '0')) return null;
        try { return LocalDateTime.parse(aammjjhhmm, HORODATAGE).atZone(fuseau).toInstant(); } catch (RuntimeException ex) { return null; }
    }
}
