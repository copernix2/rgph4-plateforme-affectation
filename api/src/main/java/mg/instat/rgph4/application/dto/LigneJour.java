package mg.instat.rgph4.application.dto;

import java.time.LocalDate;

/** Ménages et structures enregistrés un jour donné dans une pré-ZD (vue facultative v_avancement_jour). */
public record LigneJour(String preZd, LocalDate jour, long structures, long menages) {}
