package mg.instat.rgph4.application.service;

import mg.instat.rgph4.domain.entity.*;
import mg.instat.rgph4.domain.repository.*;
import mg.instat.rgph4.domain.service.NommageCsweb;
import mg.instat.rgph4.domain.service.CodesSig;
import mg.instat.rgph4.domain.service.cspro.DictionnairesCarto2027;
import mg.instat.rgph4.domain.service.cspro.DispositionCspro;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Ce qu'une équipe doit trouver dans CSWeb, cas par cas : une ligne REF_PREZD par pré-ZD affectée (avec ses fokontany et
 * localités), les bâtis du labo (BATI), les lots d'îlots confiés depuis le bureau (AFFECT) et ses membres (EQUIPE_TERRAIN).
 * Pur calcul à partir de la base ; la comparaison avec ce qui a déjà été envoyé est dans {@link ServiceCasCsweb}.
 */
@Component
public class GenerateurCasEquipe {

    /** Un cas voulu : dictionnaire, clé, libellé, texte et pré-ZD de rattachement (null pour la liste des membres). */
    public record CasVoulu(String dictionnaire, String cle, String libelle, String texte, String preZdCode) {}

    static final int STATUT_AFFECTEE = 1, STATUT_RETIREE = 9;
    static final int SOURCE_PLATEFORME = 1, SOURCE_LABO = 1;
    static final int CX106_ACTIF = 1, CX106_REMPLACE = 3, CX108_CHEF = 4, CX108_AGENT = 5;
    private static final DateTimeFormatter HORODATAGE = DateTimeFormatter.ofPattern("yyMMddHHmm");

    private final DictionnairesCarto2027 dicos;
    private final EquipeRepository equipes;
    private final UtilisateurRepository utilisateurs;
    private final PreZdRepository preZds;
    private final CommuneRepository communes;
    private final DistrictRepository districts;
    private final RegionRepository regions;
    private final IlotRepository ilots;
    private final LocaliteRepository localites;
    private final PaquetCarteRepository paquets;
    private final DecoupageRepository decoupages;
    private final AffectationCommuneRepository affectationsCommunes;
    private final JdbcTemplate jdbc;
    private final ZoneId fuseau;

    public GenerateurCasEquipe(DictionnairesCarto2027 dicos, EquipeRepository equipes, UtilisateurRepository utilisateurs, PreZdRepository preZds,
                               CommuneRepository communes, DistrictRepository districts, RegionRepository regions, IlotRepository ilots,
                               LocaliteRepository localites, PaquetCarteRepository paquets, DecoupageRepository decoupages,
                               AffectationCommuneRepository affectationsCommunes, JdbcTemplate jdbc,
                               @org.springframework.beans.factory.annotation.Value("${app.alertes.metier.fuseau:Indian/Antananarivo}") String fuseau) {
        this.dicos = dicos; this.equipes = equipes; this.utilisateurs = utilisateurs; this.preZds = preZds; this.communes = communes;
        this.districts = districts; this.regions = regions; this.ilots = ilots; this.localites = localites; this.paquets = paquets; this.decoupages = decoupages; this.affectationsCommunes = affectationsCommunes; this.jdbc = jdbc;
        ZoneId z; try { z = ZoneId.of(fuseau); } catch (Exception e) { z = ZoneId.of("Indian/Antananarivo"); } this.fuseau = z;
    }

    /** Les cas voulus ; un cas impossible à écrire (valeur plus longue que le dictionnaire…) est signalé dans avertissements sans bloquer les autres. */
    public List<CasVoulu> generer(Long equipeId, List<String> avertissements) {
        Equipe e = equipes.findById(equipeId).orElseThrow(() -> ErreurMetier.introuvable("Équipe introuvable"));
        String phase = String.valueOf(e.getPhase());
        String numero = mg.instat.rgph4.domain.service.IdentifiantsTablette.numeroEquipe(e.getCode());
        String univers = e.univers();
        List<Utilisateur> membres = utilisateurs.findByEquipeIdOrderByNom(equipeId);
        Map<Long, Utilisateur> parId = membres.stream().collect(Collectors.toMap(Utilisateur::getId, u -> u));
        String chef = membres.stream().filter(u -> u.getRole() == Role.CHEF_EQUIPE && u.isActif()).map(Utilisateur::getLogin).findFirst().orElse("");
        List<CasVoulu> voulus = new ArrayList<>();

        List<PreZd> liste = e.isActif() ? preZds.findByEquipeIdOrderByCode(equipeId) : List.of();
        Map<String, Integer> versionsCartes = liste.isEmpty() ? Map.of() : paquets.findByStatutAndPreZdCodeIn(StatutPaquet.PUBLIE, liste.stream().map(PreZd::getCode).toList())
                .stream().filter(p -> p.getType() == TypePaquet.RASTER_PREZD).collect(Collectors.toMap(PaquetCarte::getPreZdCode, PaquetCarte::getVersion, Math::max));
        for (PreZd p : liste) {
            String codeCsweb = prezd8(NommageCsweb.codeCsweb(p.getCode()));
            Map<String, Object> ids = identifiants(dicos.refPrezd(), phase, numero, univers, Map.of("RP_PREZD", codeCsweb));
            try {
                voulus.add(refPrezd(e, p, ids, codeCsweb, versionsCartes.get(p.getCode()), avertissements));
                voulus.addAll(ilotsAvecLimite(p, phase, numero, univers, codeCsweb, avertissements));
                for (Ilot i : ilots.findByPreZdCodeOrderByNumero(p.getCode())) {
                    Utilisateur agent = i.getAgentId() == null ? null : parId.get(i.getAgentId());
                    if (agent == null) continue;
                    voulus.add(affect(e, p, i, agent, chef, phase, numero, univers, codeCsweb));
                }
                voulus.addAll(batis(p, phase, numero, univers, codeCsweb));
            } catch (IllegalArgumentException ex) {
                avertissements.add("pré-ZD " + p.getCode() + " : " + ex.getMessage());
            }
        }
        if (dicos.commune().isPresent() && e.isActif()) {
            for (AffectationCommune a : affectationsCommunes.findByEquipeId(equipeId)) {
                try { voulus.add(cahierCommune(dicos.commune().get(), a.getCommuneCode(), phase, numero, univers)); }
                catch (IllegalArgumentException ex) { avertissements.add("commune " + a.getCommuneCode() + " : " + ex.getMessage()); }
            }
        }
        for (Utilisateur u : membres) {
            if (u.getRole() != Role.CHEF_EQUIPE && u.getRole() != Role.AGENT) continue;
            // seuls les logins de tablette ZXXXYY ont leur place dans la lookup (les comptes de démonstration n'en ont pas)
            if (u.getLogin() == null || !u.getLogin().matches("[0-9]{6}")) continue;
            try { voulus.add(membre(u)); } catch (IllegalArgumentException ex) { avertissements.add("membre " + u.getLogin() + " : " + ex.getMessage()); }
        }
        return voulus;
    }

    private CasVoulu refPrezd(Equipe e, PreZd p, Map<String, Object> ids, String codeCsweb, Integer versionCarte, List<String> avertissements) {
        DispositionCspro d = dicos.refPrezd();
        Commune c = communes.findById(p.getCommuneCode()).orElse(null);
        District di = c == null ? null : districts.findById(c.getDistrictCode()).orElse(null);
        Region r = di == null ? null : regions.findById(di.getRegionCode()).orElse(null);
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("RP_PROV", r == null || r.getCode().isEmpty() ? null : r.getCode().substring(0, 1));
        v.put("RP_REG", r == null ? null : r.getCode()); v.put("RP_REG_L", r == null ? null : r.getNom());
        v.put("RP_DIST", di == null ? null : di.getCode()); v.put("RP_DIST_L", di == null ? null : di.getNom());
        v.put("RP_COM", c == null ? p.getCommuneCode() : c.getCode()); v.put("RP_COM_L", c == null ? null : c.getNom());
        v.put("RP_PREZD_L", "Pré-ZD " + p.getNumero() + (c == null ? "" : " " + c.getNom()));
        v.put("RP_MILIEU", c == null ? null : milieu(c.getMilieu()));
        v.put("RP_MEN_EST", p.getMenagesEstimes()); v.put("RP_POP_EST", p.getPopulationEstimee());
        v.put("RP_NB_ILOTS", ilots.findByPreZdCodeOrderByNumero(p.getCode()).size());
        v.put("RP_VERSION", versionCarte == null ? "" : String.valueOf(versionCarte));
        v.put("RP_STATUT", STATUT_AFFECTEE);
        // découpage en ZD (proposé au fil CARTO2027 le 05/12 : items en fin de RP_REC, écrits seulement s'ils existent dans le .dcf)
        // découpage par commune (07/12/2026) : le même statut est posé sur chaque pré-ZD de la commune tenue par l'équipe
        decoupages.findByEquipeIdAndCommuneCodeOrderByVersionDesc(e.getId(), p.getCommuneCode()).stream().findFirst().ifPresent(dc -> {
            v.put("RP_DECOUP", switch (dc.getStatut()) { case SOUMIS -> 1; case VALIDE -> 2; case REJETE -> 3; });
            v.put("RP_DECOUP_V", dc.getVersion());
            v.put("RP_DECOUP_COM", dc.getStatut() == StatutDecoupage.REJETE ? dc.getMotifRejet() : dc.getCommentaire());
        });
        List<DispositionCspro.Ligne> lignes = new ArrayList<>();
        lignes.add(new DispositionCspro.Ligne("RP_REC", v));
        // Décision d'Oumar du 10/12/2026 (« à 8 ») : RP_FKT_CODE et RP_LOC_FKT = code fokontany sur 8 positions (commune 5 + numéro 3)
        // dès que l'item fait 8 positions ; numéro seul sur 3 avec un .dcf antérieur.
        boolean fktSur8 = longueurItem(d.enregistrement("RP_FKT"), "RP_FKT_CODE") >= 8;
        boolean locFktSur8 = longueurItem(d.enregistrement("RP_LOC"), "RP_LOC_FKT") >= 8;
        List<Map<String, Object>> fkts = fokontany(p.getCode());
        for (Map<String, Object> f : fkts.subList(0, Math.min(fkts.size(), d.enregistrement("RP_FKT").maximum()))) {
            lignes.add(new DispositionCspro.Ligne("RP_FKT", Map.of("RP_FKT_CODE", codeFokontany(p.getCommuneCode(), f.get("numero"), fktSur8), "RP_FKT_NOM", f.get("nom"))));
        }
        Map<Long, String> fktDesLocalites = fokontanyDesLocalites(p.getCode());
        List<Localite> locs = localites.findByPreZdCodeOrderByOrdreAscNomAsc(p.getCode());
        int max = d.enregistrement("RP_LOC").maximum();
        for (int n = 0; n < Math.min(locs.size(), max); n++) {
            Localite l = locs.get(n);
            Map<String, Object> ml = new LinkedHashMap<>();
            ml.put("RP_LOC_FKT", codeFokontany(p.getCommuneCode(), fktDesLocalites.get(l.getId()), locFktSur8)); ml.put("RP_LOC_CODE", String.format("%03d", n + 1)); ml.put("RP_LOC_NOM", l.getNom());
            lignes.add(new DispositionCspro.Ligne("RP_LOC", ml));
        }
        // Limite de la pré-ZD (refonte du 14/12/2026 : plus de lim_*.geojson) : un sommet par occurrence de RP_LIM, anneaux fermés
        if (d.enregistrements().stream().anyMatch(x -> x.nom().equals("RP_LIM"))) {
            Map<String, List<Sommet>> lim = sommets("SELECT code AS cle, geom FROM pre_zd WHERE code = ? AND geom IS NOT NULL", p.getCode());
            List<Sommet> ss = lim.getOrDefault(p.getCode(), List.of());
            int maxLim = Math.min(d.enregistrement("RP_LIM").maximum(), DictionnairesCarto2027.SOMMETS_MAX);
            if (ss.size() > maxLim) avertissements.add("pré-ZD " + p.getCode() + " : limite de " + ss.size() + " sommets après simplification (plafond " + maxLim + "), non envoyée");
            else for (Sommet x : ss) lignes.add(new DispositionCspro.Ligne("RP_LIM", Map.of("RPL_POLY", x.poly(), "RPL_ANNEAU", x.anneau(), "RPL_LON", x.lon(), "RPL_LAT", x.lat())));
        }
        return new CasVoulu(DictionnairesCarto2027.REF_PREZD, d.cle(ids), p.getCode() + (c == null ? "" : " " + c.getNom()), d.cas(ids, lignes), p.getCode());
    }

    /** Un sommet d'une limite : n° de polygone, n° d'anneau (1 = extérieur, 2+ = trous), coordonnées à 7 décimales. */
    public record Sommet(int poly, int anneau, java.math.BigDecimal lon, java.math.BigDecimal lat) {}

    /** Tolérance de simplification des limites (Douglas-Peucker sans auto-intersection), environ 1 m en degrés. */
    static final double TOLERANCE_SIMPLIFICATION = 0.00001;

    /**
     * Sommets des limites, par clé (code de pré-ZD ou numéro d'îlot), dans l'ordre : polygone, anneau, sommet ; chaque anneau est
     * fermé (dernier sommet = premier). La requête rend deux colonnes, cle et geom. Les géométries sont simplifiées à ~1 m.
     */
    Map<String, List<Sommet>> sommets(String requete, Object... args) {
        Map<String, List<Sommet>> m = new LinkedHashMap<>();
        Object[] a = new Object[args.length + 1];
        a[0] = TOLERANCE_SIMPLIFICATION;
        System.arraycopy(args, 0, a, 1, args.length);
        jdbc.query("""
                SELECT cle, (dp).path[1] AS poly, (dp).path[2] AS anneau, ST_X((dp).geom) AS lon, ST_Y((dp).geom) AS lat
                FROM (SELECT g.cle, ST_DumpPoints(ST_Multi(ST_CollectionExtract(ST_MakeValid(ST_SimplifyPreserveTopology(g.geom, ?)), 3))) AS dp
                      FROM (""" + requete + """
                ) g) s
                ORDER BY cle, (dp).path[1], (dp).path[2], (dp).path[3]""", rs -> {
            m.computeIfAbsent(rs.getString("cle"), k -> new ArrayList<>()).add(new Sommet(rs.getInt("poly"), rs.getInt("anneau"),
                    java.math.BigDecimal.valueOf(rs.getDouble("lon")).setScale(7, java.math.RoundingMode.HALF_UP),
                    java.math.BigDecimal.valueOf(rs.getDouble("lat")).setScale(7, java.math.RoundingMode.HALF_UP)));
        }, a);
        return m;
    }

    /**
     * Cas ILOT des îlots de la pré-ZD qui ont une limite (contrat du 14/12/2026 avec CARTO2027) : la plateforme crée le cas avec la
     * limite d'origine (IL_GEO, IL_GEO_SRC = 1, IL_VALID = 0, IL_STATUT = 0) ; à l'envoi, un cas déjà pris en main par la tablette
     * n'est plus touché (voir ServiceCasCsweb). Un îlot dont la limite dépasse le plafond n'est pas envoyé : il est signalé.
     */
    private List<CasVoulu> ilotsAvecLimite(PreZd p, String phase, String numero, String univers, String codeCsweb, List<String> avertissements) {
        if (dicos.ilot().isEmpty()) return List.of();
        DispositionCspro d = dicos.ilot().get();
        int max = Math.min(d.enregistrement("IL_GEO").maximum(), DictionnairesCarto2027.SOMMETS_MAX);
        List<CasVoulu> res = new ArrayList<>();
        for (Map.Entry<String, List<Sommet>> e : sommets("SELECT numero AS cle, geom FROM ilots WHERE pre_zd_code = ? AND geom IS NOT NULL", p.getCode()).entrySet()) {
            if (e.getValue().size() > max) {
                avertissements.add("îlot " + p.getCode() + "/" + e.getKey() + " : limite de " + e.getValue().size() + " sommets après simplification (plafond " + max + "), non envoyée");
                continue;
            }
            Map<String, Object> ids = identifiants(d, phase, numero, univers, Map.of("IL_PREZD", codeCsweb, "IL_ILOT", ilot5(e.getKey())));
            String cle = d.cle(ids);
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("IL_UUID", mg.instat.rgph4.domain.service.cspro.CasCspro.identifiant(DictionnairesCarto2027.ILOT, cle).toString());
            v.put("IL_VALID", 0); v.put("IL_STATUT", 0); v.put("IL_GEO_SRC", SOURCE_PLATEFORME);
            List<DispositionCspro.Ligne> lignes = new ArrayList<>();
            lignes.add(new DispositionCspro.Ligne("IL_REC", v));
            for (Sommet x : e.getValue()) lignes.add(new DispositionCspro.Ligne("IL_GEO", Map.of("ILG_POLY", x.poly(), "ILG_ANNEAU", x.anneau(), "ILG_LON", x.lon(), "ILG_LAT", x.lat())));
            res.add(new CasVoulu(DictionnairesCarto2027.ILOT, cle, "Îlot " + e.getKey() + " " + p.getCode(), d.cas(ids, lignes), p.getCode()));
        }
        return res;
    }

    private CasVoulu affect(Equipe e, PreZd p, Ilot i, Utilisateur agent, String chef, String phase, String numero, String univers, String codeCsweb) {
        DispositionCspro d = dicos.affect();
        Map<String, Object> ids = identifiants(d, phase, numero, univers, Map.of("AF_PREZD", codeCsweb, "AF_ILOT", ilot5(i.getNumero())));
        String cle = d.cle(ids);
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("AF_UUID", mg.instat.rgph4.domain.service.cspro.CasCspro.identifiant(DictionnairesCarto2027.AFFECT, cle).toString());
        v.put("AF_AGENT", agent.getLogin());
        v.put("AF_ACTIF", 1);
        String par = i.getAffectePar() != null && i.getAffectePar().matches("[0-9]{6}") ? i.getAffectePar() : chef;
        v.put("AF_PAR", par);
        v.put("AF_DATE", horodatage(i.getAffecteLe()));
        v.put("AF_SOURCE", SOURCE_PLATEFORME);
        v.put("AF_CTRL", 0);
        return new CasVoulu(DictionnairesCarto2027.AFFECT, cle, "Îlot " + i.getNumero() + " → " + agent.getLogin(),
                d.cas(ids, List.of(new DispositionCspro.Ligne("AF_REC", v))), p.getCode());
    }

    private List<CasVoulu> batis(PreZd p, String phase, String numero, String univers, String codeCsweb) {
        DispositionCspro d = dicos.bati();
        return jdbc.query("SELECT code, ilot_numero, numero, ST_Y(point) AS lat, ST_X(point) AS lon FROM batiments WHERE pre_zd_code = ? AND point IS NOT NULL ORDER BY ilot_numero, numero",
                (rs, n) -> {
                    Map<String, Object> ids = identifiants(d, phase, numero, univers, Map.of("BT_PREZD", codeCsweb, "BT_ILOT", ilot5(rs.getString("ilot_numero")), "BT_NUM", num3(rs.getString("numero"))));
                    Map<String, Object> v = new LinkedHashMap<>();
                    v.put("BT_LAT", rs.getBigDecimal("lat")); v.put("BT_LON", rs.getBigDecimal("lon")); v.put("BT_SOURCE", SOURCE_LABO);
                    return new CasVoulu(DictionnairesCarto2027.BATI, d.cle(ids), rs.getString("code"), d.cas(ids, List.of(new DispositionCspro.Ligne("BT_REC", v))), p.getCode());
                }, p.getCode());
    }

    /**
     * Cahier commune (COM_DICT, demande d'Oumar du 06/12) : posé à l'affectation de la commune à l'équipe. Clé = phase + équipe + code
     * commune complet (les identifiants sont pris dans l'ordre du .dcf : les deux premiers sont la phase et l'équipe, le dernier reçoit le
     * code commune). La plateforme ne renseigne que ses items de COM1 (libellés, codes, population projetée) ; les autres items et
     * enregistrements sont au chef et sont préservés à l'envoi (voir ServiceCasCsweb).
     */
    /** Un code numérique n'est repris que s'il tient dans l'item (les codes de démonstration sortent du découpage réel) : le mobile redéduit ces codes de la clé. */
    private static int longueurItem(DispositionCspro.Enregistrement e, String item) {
        return e.items().stream().filter(i -> i.nom().equals(item)).findFirst().map(DispositionCspro.Item::longueur).orElse(0);
    }

    /** Code fokontany écrit dans un item : commune (5) + numéro (3) quand l'item fait 8 positions, sinon le numéro seul. */
    private static String codeFokontany(String communeCode, Object numero, boolean sur8) {
        if (numero == null) return null;
        String n = String.format("%03d", Integer.parseInt(String.valueOf(numero).trim()));
        return sur8 ? communeCode + n : n;
    }

    private static Object siTient(DispositionCspro.Enregistrement e, String item, String valeur) {
        if (valeur == null) return null;
        return e.items().stream().filter(i -> i.nom().equals(item)).findFirst().map(i -> valeur.strip().length() <= i.longueur() ? valeur : null).orElse(null);
    }

    private CasVoulu cahierCommune(DispositionCspro d, String communeCode, String phase, String numero, String univers) {
        Commune c = communes.findById(communeCode).orElseThrow(() -> new IllegalArgumentException("commune inconnue"));
        District di = districts.findById(c.getDistrictCode()).orElse(null);
        Region r = di == null ? null : regions.findById(di.getRegionCode()).orElse(null);
        Map<String, Object> cle = identifiants(d, phase, numero, univers, Map.of());
        for (DispositionCspro.Item id : d.ids()) {
            if (cle.containsKey(id.nom())) continue;
            if (id.longueur() == 5) cle.put(id.nom(), communeCode);
            else throw new IllegalArgumentException("identifiant " + id.nom() + " du cahier commune non pris en charge (attendu : code commune sur 5)");
        }
        if (!cle.containsValue(communeCode)) throw new IllegalArgumentException("le dictionnaire " + d.nom() + " doit avoir un identifiant commune sur 5 positions");
        Map<String, Object> v = new LinkedHashMap<>();
        // COM1 du CAHIER_COMMUNE.dcf final (06/12) : LCOM11 province, IDREG/LCOM12 région, IDDIS/LCOM13 district, IDCOM/LCOM14 commune,
        // COM_POP_PROJ ; les libellés sont courts (15, 20, 25, 30) et tronqués par la disposition. COM11 à COM14 (codes séparés) et
        // tout ce qui suit sont au chef : le mobile les redéduit de la clé.
        DispositionCspro.Enregistrement com1 = d.enregistrement("COM1");
        v.put("LCOM11", CodesSig.nomProvince(communeCode));
        v.put("IDREG", siTient(com1, "IDREG", di == null ? null : di.getRegionCode())); v.put("LCOM12", r == null ? null : r.getNom());
        v.put("IDDIS", siTient(com1, "IDDIS", c.getDistrictCode())); v.put("LCOM13", di == null ? null : di.getNom());
        v.put("IDCOM", siTient(com1, "IDCOM", communeCode)); v.put("LCOM14", c.getNom());
        v.put("COM_POP_PROJ", c.getPopulationProjetee());
        List<DispositionCspro.Ligne> lignes = new ArrayList<>();
        lignes.add(new DispositionCspro.Ligne("COM1", v));
        // COM2 (07/12/2026) : fokontany de la commune pré-remplis (COM22A code, COM22B nom) ; le chef complète sur la tablette et
        // la fusion par code (DictionnairesCarto2027.clesOccurrences) ne retire ni ne réécrit jamais ses lignes.
        // Règle d'Oumar du 08/12/2026 : le code fokontany fait 8 positions = commune (5) + numéro (3, ex. 001) ; il va dans COM22A
        // dès que l'item fait 8 positions (alpha ou numérique), sinon COM22A reçoit le numéro seul ; IDFKT26, s'il existe, reçoit le code.
        if (d.enregistrements().stream().anyMatch(x -> x.nom().equals("COM2")) && d.aItem("COM22A")) {
            DispositionCspro.Enregistrement com2 = d.enregistrement("COM2");
            Optional<DispositionCspro.Item> com22a = com2.items().stream().filter(i -> i.nom().equals("COM22A")).findFirst();
            boolean codeDansCom22a = com22a.map(i -> i.longueur() >= 8).orElse(false);
            boolean idfkt = com2.items().stream().anyMatch(i -> i.nom().equals("IDFKT26"));
            List<Map<String, Object>> fkts = fokontanyDeLaCommune(communeCode);
            for (Map<String, Object> f : fkts.subList(0, Math.min(fkts.size(), com2.maximum()))) {
                String numFkt = String.format("%03d", Integer.parseInt(String.valueOf(f.get("numero"))));
                String code = communeCode + numFkt;
                Map<String, Object> l = new LinkedHashMap<>();
                l.put("COM22A", codeDansCom22a ? code : numFkt);
                if (idfkt) l.put("IDFKT26", code);
                l.put("COM22B", f.get("nom"));
                lignes.add(new DispositionCspro.Ligne("COM2", l));
            }
        }
        String texte = d.cas(cle, lignes);
        return new CasVoulu(DictionnairesCarto2027.COMMUNE, d.cle(cle), c.getNom(), texte, null);
    }

    /**
     * Identifiants d'un cas selon la disposition du dictionnaire (décision d'Oumar du 06/12/2026 : la phase peut disparaître des clés,
     * l'identifiant d'équipe portant déjà la phase) : un item *_PHASE reçoit la phase ; l'item *_EQUIPE reçoit l'univers ZXXX s'il fait
     * 4 positions, le numéro XXX sinon ; les autres identifiants viennent de « autres », par nom, dans l'ordre du .dcf.
     */
    static Map<String, Object> identifiants(DispositionCspro d, String phase, String numero, String univers, Map<String, Object> autres) {
        Map<String, Object> ids = new LinkedHashMap<>();
        for (DispositionCspro.Item id : d.ids()) {
            if (id.nom().endsWith("_PHASE")) ids.put(id.nom(), phase);
            else if (id.nom().endsWith("_EQUIPE")) ids.put(id.nom(), id.longueur() >= 4 ? univers : numero);
            else if (autres.containsKey(id.nom())) ids.put(id.nom(), autres.get(id.nom()));
        }
        return ids;
    }

    private CasVoulu membre(Utilisateur u) {
        DispositionCspro d = dicos.equipeTerrain();
        Map<String, Object> ids = Map.of("CXID", u.getLogin());
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("CX101", u.getLogin()); v.put("CX102", u.nomComplet()); v.put("CX105", u.getTelephone());
        v.put("CX106", u.isActif() ? CX106_ACTIF : CX106_REMPLACE);
        v.put("CX107C", 1);
        v.put("CX108", u.getRole() == Role.CHEF_EQUIPE ? CX108_CHEF : CX108_AGENT);
        return new CasVoulu(DictionnairesCarto2027.EQUIPE_TERRAIN, d.cle(ids), u.getLogin() + " " + u.nomComplet(),
                d.cas(ids, List.of(new DispositionCspro.Ligne("OPERATEUR", v))), null);
    }

    /** Fokontany d'une pré-ZD : ceux de sa commune qui couvrent au moins 1 % de sa surface (tous ceux de la commune sans contour). */
    List<Map<String, Object>> fokontany(String preZd) {
        return jdbc.queryForList("""
                SELECT f.numero, f.nom FROM fokontany f JOIN pre_zd p ON p.commune_code = f.commune_code
                WHERE p.code = ? AND (p.geom IS NULL OR f.geom IS NULL OR ST_Area(ST_Intersection(f.geom, p.geom)) > ST_Area(p.geom) * 0.01)
                ORDER BY f.numero""", preZd);
    }

    /**
     * Ce qui empêche de faire le cahier commune d'une commune (demande d'Oumar du 14/12/2026 : le cahier commune doit être fait
     * avant l'assignation, pour que les agents aient la liste des fokontany). Vide quand le cahier peut partir avec sa liste COM2.
     */
    public Optional<String> obstacleCahierCommune(String communeCode) {
        if (dicos.commune().isEmpty()) return Optional.of("le dictionnaire du cahier commune (COM_DICT) n'est pas chargé sur la plateforme");
        if (fokontanyDeLaCommune(communeCode).isEmpty())
            return Optional.of("aucun fokontany de la commune " + communeCode + " dans le référentiel, le cahier commune n'aurait pas la liste des fokontany : importez d'abord le dossier SIG de la commune");
        return Optional.empty();
    }

    /** Fokontany d'une commune (numéro sur 3 positions et nom), dans l'ordre des numéros. */
    List<Map<String, Object>> fokontanyDeLaCommune(String communeCode) {
        return jdbc.queryForList("SELECT numero, nom FROM fokontany WHERE commune_code = ? AND numero ~ '^[0-9]{1,3}$' ORDER BY numero", communeCode);
    }

    /** Numéro du fokontany qui contient chaque localité géolocalisée de la pré-ZD. */
    Map<Long, String> fokontanyDesLocalites(String preZd) {
        Map<Long, String> m = new HashMap<>();
        jdbc.query("""
                SELECT l.id, f.numero FROM localites l JOIN pre_zd p ON p.code = l.pre_zd_code
                JOIN fokontany f ON f.commune_code = p.commune_code AND f.geom IS NOT NULL
                 AND ST_Contains(f.geom, ST_SetSRID(ST_MakePoint(l.longitude, l.latitude), 4326))
                WHERE l.pre_zd_code = ? AND l.longitude IS NOT NULL AND l.latitude IS NOT NULL""",
                rs -> { m.put(rs.getLong("id"), rs.getString("numero")); }, preZd);
        return m;
    }

    static Integer milieu(String m) {
        if (m == null) return null;
        return switch (m.trim().toUpperCase(Locale.ROOT)) { case "URBAIN", "1" -> 1; case "RURAL", "2" -> 2; default -> null; };
    }

    /**
     * Numéro d'îlot sur 5 positions comme dans les .dcf de CARTO2027 : LILOT sur 3 + extension EXT sur 2
     * (îlot 001 sans extension → « 00100 », îlot 001 extension 2 → « 00102 »). Même chaîne dans AFFECT, BATI et ILOT :
     * le mobile fait la jointure sur cette clé. Un numéro hors de ce format est gardé tel quel.
     */
    static String ilot5(String numero) {
        String n = numero == null ? "" : numero.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9]+)(?:-([0-9]+))?").matcher(n);
        if (!m.matches()) return n;
        int lilot = Integer.parseInt(m.group(1)), ext = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (lilot > 999 || ext > 99) return n;
        return String.format("%03d%02d", lilot, ext);
    }

    /** Code de pré-ZD sur 8 positions, comme pad_zeros(prezd, 8) de l'application mobile (codes de démonstration à 7 chiffres). */
    static String prezd8(String code) {
        return code.matches("[0-9]{1,8}") ? String.format("%8s", code).replace(' ', '0') : code;
    }

    static String num3(String numero) {
        String n = numero == null ? "" : numero.trim();
        if (n.matches("[0-9]+")) { if (n.length() > 3) n = n.substring(n.length() - 3); return String.format("%3s", n).replace(' ', '0'); }
        return n;
    }

    private String horodatage(Instant t) {
        return t == null ? null : HORODATAGE.format(t.atZone(fuseau));
    }
}
