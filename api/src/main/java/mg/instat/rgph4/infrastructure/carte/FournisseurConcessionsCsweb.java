package mg.instat.rgph4.infrastructure.carte;

import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.infrastructure.config.SourcesReporting;
import mg.instat.rgph4.infrastructure.config.SourcesReporting.LigneConcession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;

/** Adaptateur : base de breakout CSWeb quand elle est branchée, sinon bâtis SIG importés (données test), sinon démonstration (APP_DEMO), sinon rien. */
@Component
public class FournisseurConcessionsCsweb implements FournisseurConcessions {

    private final SourcesReporting sources;
    private final ConcessionsDemo demo;
    private final ConcessionsSig sig;
    private final boolean modeDemo;

    public FournisseurConcessionsCsweb(SourcesReporting sources, ConcessionsDemo demo, ConcessionsSig sig, @Value("${app.demo:false}") boolean modeDemo) {
        this.sources = sources; this.demo = demo; this.sig = sig; this.modeDemo = modeDemo;
    }

    @Override
    public Optional<List<LigneConcession>> concessions(String preZdCode) {
        if (sources.breakoutConfigure()) return sources.concessions(preZdCode);
        if (sig.disponible(preZdCode)) return Optional.of(sig.concessions(preZdCode));
        return modeDemo ? Optional.of(demo.concessions(preZdCode)) : Optional.empty();
    }

    @Override
    public String source(String preZdCode) {
        if (sources.breakoutConfigure()) return "BREAKOUT";
        if (sig.disponible(preZdCode)) return "SIG";
        return modeDemo ? "DEMO" : "AUCUNE";
    }

    @Override
    public Optional<Map<String, long[]>> volumes(Collection<String> preZdCodes) {
        if (sources.breakoutConfigure()) {
            return sources.avancementIlots().map(lignes -> {
                Map<String, long[]> m = new HashMap<>();
                for (var l : lignes) { long[] v = m.computeIfAbsent(l.preZd(), k -> new long[2]); v[0] += l.structures(); v[1] += l.menages(); }
                return m;
            });
        }
        Map<String, long[]> m = new HashMap<>(sig.volumes(preZdCodes));
        if (!modeDemo) return m.isEmpty() ? Optional.empty() : Optional.of(m);
        for (String code : preZdCodes) {
            if (m.containsKey(code)) continue;
            List<LigneConcession> cs = demo.concessions(code);
            if (cs.isEmpty()) continue;
            m.put(code, new long[]{cs.stream().filter(c -> c.type() != 4).count(), cs.stream().mapToLong(c -> c.nbMenages() == null ? 0 : c.nbMenages()).sum()});
        }
        return Optional.of(m);
    }

    @Override public boolean demo() { return !sources.breakoutConfigure() && modeDemo; }
    @Override public boolean breakout() { return sources.breakoutConfigure(); }
    @Override public Map<String, mg.instat.rgph4.application.dto.SituationSource> situations() {
        return Map.of("breakout", sources.situationBreakout(), "synchroCsweb", sources.situationSynchros());
    }
}
