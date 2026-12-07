package mg.instat.rgph4.domain.service;

import java.util.*;

/**
 * Contrôle d'un découpage d'une commune en ZD (décision du 07/12/2026) : chaque îlot cité, en code complet (code CSWeb de la
 * pré-ZD + numéro d'îlot), doit appartenir à une pré-ZD de la commune tenue par l'équipe, ne figurer que dans une ZD, et tous les
 * îlots de ces pré-ZD doivent être placés. Les numéros de ZD sont uniques dans la commune.
 */
public final class ControleDecoupage {
    private ControleDecoupage() {}

    public record ZdProposee(String numero, List<String> ilots) {}

    /** Anomalies relevées, dans l'ordre ; vide si le découpage est complet et cohérent. */
    public static List<String> anomalies(Set<String> ilotsAttendus, List<ZdProposee> zds) {
        List<String> a = new ArrayList<>();
        if (ilotsAttendus.isEmpty()) a.add("Aucun îlot connu pour les pré-ZD de la commune tenues par l'équipe");
        if (zds.isEmpty()) a.add("Aucune ZD proposée");
        Set<String> numeros = new HashSet<>(), vus = new HashSet<>();
        Set<String> inconnus = new TreeSet<>(), doubles = new TreeSet<>();
        for (ZdProposee z : zds) {
            if (!numeros.add(z.numero())) a.add("Numéro de ZD en double : " + z.numero());
            if (z.ilots().isEmpty()) a.add("ZD " + z.numero() + " sans îlot");
            for (String i : z.ilots()) {
                if (!ilotsAttendus.contains(i)) inconnus.add(i + " (ZD " + z.numero() + ")");
                if (!vus.add(i)) doubles.add(i);
            }
        }
        if (!inconnus.isEmpty()) a.add("Îlots hors des pré-ZD de l'équipe dans la commune : " + String.join(", ", inconnus));
        if (!doubles.isEmpty()) a.add("Îlots placés dans plusieurs ZD : " + String.join(", ", doubles));
        Set<String> oublies = new TreeSet<>(ilotsAttendus);
        oublies.removeAll(vus);
        if (!oublies.isEmpty()) a.add("Îlots non placés dans une ZD : " + String.join(", ", oublies));
        return a;
    }
}
