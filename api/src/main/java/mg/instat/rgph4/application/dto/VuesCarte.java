package mg.instat.rgph4.application.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Vues de la carte en cascade (régions → districts → communes → pré-ZD → concessions). */
public final class VuesCarte {
    private VuesCarte() {}

    /** Indicateurs d'une unité (région, district, commune ou pré-ZD) : propriétés des entités GeoJSON et lignes de la liste. */
    public record Unite(String niveau, String code, String nom, String parentCode, String situation, long nbPreZd, long preZdAffectees,
                        long preZdEnCours, long preZdTerminees, long nbIlots, long ilotsTermines, long structures, long menages,
                        double tauxAvancement, Instant derniereDonnee, boolean avecGeometrie, List<String> equipes, long zdPrevues,
                        /** Part des pré-ZD avec données reçues (sprint G8). */ double tauxDonnees) {}

    /** Réponse d'un niveau : la liste des unités et la FeatureCollection (texte JSON) de leurs contours. */
    public record Niveau(String niveau, String parentNiveau, String parentCode, String parentNom, List<Unite> unites, String geojson,
                         boolean sourceBreakout, boolean demo, String fokontanyGeojson) {}

    public record Repartition(String cle, String libelle, long nombre) {}
    public record VolumeJour(LocalDate jour, long structures, long menages) {}

    /** Tableau de bord d'une pré-ZD : indicateurs, répartitions, îlots et limite en GeoJSON. */
    public record TableauPreZd(Unite unite, String communeNom, String districtNom, String regionNom, String equipeCode, String equipeNom,
                               String statut, Integer menagesEstimes, Integer populationEstimee, long concessions, long batiments,
                               long infrastructures, long sitesSansAbri, long pointsASupprimer, long menages, long personnes,
                               List<Repartition> parType, List<Repartition> parAgent, List<Repartition> parIlot, List<VolumeJour> parJour,
                               String ilotsGeojson, String limiteGeojson, boolean carteDisponible, boolean sourceBreakout, boolean demo,
                               String source) {}

    /** Une concession (unité de dénombrement) relevée sur la tablette. */
    public record Concession(String cle, String preZdCode, String ilotNumero, Integer numero, int type, String typeLibelle,
                             double latitude, double longitude, Integer precisionGps, String forme, String etages, String occupation,
                             String usageLocal, Integer nbLocaux, Integer nbMenages, Integer nbPersonnes, String agentLogin,
                             String agentNom, String chefLogin, Instant dateReleve, Map<String, Object> details) {}
}
