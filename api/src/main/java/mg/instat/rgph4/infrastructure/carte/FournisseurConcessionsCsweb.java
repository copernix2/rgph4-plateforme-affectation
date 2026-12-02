package mg.instat.rgph4.infrastructure.carte;

import mg.instat.rgph4.application.port.FournisseurConcessions;
import mg.instat.rgph4.infrastructure.config.SourcesReporting;
import mg.instat.rgph4.infrastructure.config.SourcesReporting.LigneConcession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.*;

/** Adaptateur : base de breakout CSWeb quand elle est branchée, sinon jeu de démonstration (APP_DEMO), sinon rien. */
@Component
public class FournisseurConcessionsCsweb implements FournisseurConcessions {

    private final SourcesReporting sources;
    private final ConcessionsDemo demo;
    private final boolean modeDemo;

    public FournisseurConcessionsCsweb(SourcesReporting sources, ConcessionsDemo demo, @Value("${app.demo:false}") boolean modeDemo) {
        this.sources = sources; this.demo = demo; this.modeDemo = modeDemo;
    }

    @Override
    public Optional<List<LigneConcession>> concessions(String preZdCode) {
        if (sources.breakoutConfigure()) return sources.concessions(preZdCode);
        return modeDemo ? Optional.of(demo.concessions(preZdCode)) : Optional.empty();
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
        if (!modeDemo) return Optional.empty();
        Map<String, long[]> m = new HashMap<>();
        for (String code : preZdCodes) {
            List<LigneConcession> cs = demo.concessions(code);
            if (cs.isEmpty()) continue;
            m.put(code, new long[]{cs.stream().filter(c -> c.type() != 4).count(), cs.stream().mapToLong(c -> c.nbMenages() == null ? 0 : c.nbMenages()).sum()});
        }
        return Optional.of(m);
    }

    @Override public boolean demo() { return !sources.breakoutConfigure() && modeDemo; }
    @Override public boolean breakout() { return sources.breakoutConfigure(); }
}
