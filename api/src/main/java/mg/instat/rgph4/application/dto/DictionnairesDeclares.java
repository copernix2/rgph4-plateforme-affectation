package mg.instat.rgph4.application.dto;

import java.util.List;

/** Événement : des dictionnaires viennent d'être déclarés ou mis à jour dans CSWeb (leurs tables de breakout sont à refaire). */
public record DictionnairesDeclares(List<String> dictionnaires, String motif) {}
