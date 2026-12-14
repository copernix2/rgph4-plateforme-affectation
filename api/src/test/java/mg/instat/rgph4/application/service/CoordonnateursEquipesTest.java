package mg.instat.rgph4.application.service;

import mg.instat.rgph4.domain.entity.Permission;
import mg.instat.rgph4.domain.entity.Role;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Demande d'Oumar du 14/12/2026 : les coordonnateurs créent les équipes de leur territoire et font les affectations. */
class CoordonnateursEquipesTest {

    @Test
    void lesCoordonnateursComposentEtAffectentMaisNeSupprimentPas() {
        for (Role r : new Role[]{Role.ADMIN, Role.SUPERVISEUR_NATIONAL, Role.SUPERVISEUR_REGIONAL, Role.SUPERVISEUR_DEPARTEMENTAL}) {
            assertThat(Permission.parDefaut(r)).as(r.name()).contains(Permission.EQUIPES_COMPOSER, Permission.AFFECTATION_COMMUNES);
        }
        assertThat(Permission.parDefaut(Role.SUPERVISEUR_REGIONAL)).doesNotContain(Permission.EQUIPES_GERER);
        for (Role r : new Role[]{Role.CONTROLEUR, Role.GEOMATICIEN, Role.CHEF_EQUIPE, Role.AGENT}) {
            assertThat(Permission.parDefaut(r)).as(r.name()).doesNotContain(Permission.EQUIPES_COMPOSER, Permission.AFFECTATION_COMMUNES);
        }
    }

    @Test
    void fonctionDeLImport() {
        assertThat(ServiceAgentsTerrain.estChef("CHEF")).isTrue();
        assertThat(ServiceAgentsTerrain.estChef("chef d'équipe")).isTrue();
        assertThat(ServiceAgentsTerrain.estChef("C")).isTrue();
        assertThat(ServiceAgentsTerrain.estChef(null)).isFalse();
        assertThat(ServiceAgentsTerrain.estChef("Agent")).isFalse();
        assertThat(ServiceAgentsTerrain.estChef("cartographe")).isFalse();
        assertThatThrownBy(() -> ServiceAgentsTerrain.estChef("superviseur")).isInstanceOf(ErreurMetier.class);
    }
}
