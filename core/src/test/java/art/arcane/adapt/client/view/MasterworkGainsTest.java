package art.arcane.adapt.client.view;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MasterworkGainsTest {
  private static final IconRef ICON = IconRef.item("minecraft:feather");

  private static AdaptationView adaptation(String id, String name, int maxLevel) {
    List<Integer> costs = Collections.nCopies(maxLevel, 1);
    return new AdaptationView(id, "agility", name, "", "", ICON, true, maxLevel, false, costs, costs, costs, List.of(),
        Collections.nCopies(maxLevel, List.of()), List.of(), List.of());
  }

  private static SkillView skill(List<MasterworkGroupView> groups) {
    return new SkillView("agility", "Agility", "", ICON, 0x55FF55, true, List.of(), List.of(),
        List.of(adaptation("dash", "Dash", 3), adaptation("jump", "Jump", 3), adaptation("roll", "Roll", 2), adaptation("vault", "Vault", 2)),
        groups);
  }

  private static MasterworkView rules() {
    return new MasterworkView(25, 1, List.of(new MasterworkView.Entry("agility", "Windrunner", "Falls never hurt",
        List.of(new MasterworkView.Gain("dash", "Dash twice", false), new MasterworkView.Gain("roll", "", true)))));
  }

  @Test
  void learnedAdaptationsComeFirstWithTheirLevelBeforeAndAfter() {
    MasterworkGains gains = MasterworkGains.of(skill(List.of()), rules(), Map.of("jump", 1, "roll", 2, "vault", 2));

    assertThat(gains.perk()).isEqualTo("Falls never hurt");
    assertThat(gains.rows()).containsExactly(
        new MasterworkGains.Row("jump", "Jump", 1, 2, false, ""),
        new MasterworkGains.Row("roll", "Roll", 2, 3, true, ""),
        new MasterworkGains.Row("dash", "Dash", 0, 0, false, "Dash twice"));
    assertThat(gains.raised()).isEqualTo(2);
  }

  @Test
  void aSkillWithGroupsRaisesNoLevelsAndNamesItsGroups() {
    MasterworkGroupView leaps = new MasterworkGroupView(adaptation("leaps", "Leaps", 3), List.of("dash", "jump"));

    MasterworkGains gains = MasterworkGains.of(skill(List.of(leaps)), rules(), Map.of("dash", 1, "jump", 1));

    assertThat(gains.groups()).containsExactly(new MasterworkGains.Group("Leaps", List.of("Dash", "Jump")));
    assertThat(gains.groupNames()).isEqualTo("Leaps");
    assertThat(gains.rows()).containsExactly(new MasterworkGains.Row("dash", "Dash", 1, 1, false, "Dash twice"));
    assertThat(gains.raised()).isZero();
  }

  @Test
  void aSkillTheRulesDoNotNameStillShowsItsLevelGains() {
    MasterworkGains gains = MasterworkGains.of(skill(List.of()), new MasterworkView(25, 1, List.of()), Map.of("dash", 3, "jump", 2));

    assertThat(gains.perk()).isEmpty();
    assertThat(gains.rows()).containsExactly(new MasterworkGains.Row("jump", "Jump", 2, 3, false, ""));
  }
}
