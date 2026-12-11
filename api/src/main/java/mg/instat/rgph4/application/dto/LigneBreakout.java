package mg.instat.rgph4.application.dto;

import java.time.Instant;

/** Avancement d'un îlot par agent (vue v_avancement_ilot de la base de breakout) ; les trois derniers compteurs sont facultatifs (0 s'ils manquent). */
public record LigneBreakout(String preZd, String ilot, String agent, long structures, long menages, Instant derniereMaj,
                            long sansGps, long horsPreZd, long doublons) {}
