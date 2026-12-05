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

  private static MasterworkGains.Row row(String id, String name, int from, int to, int cap, boolean pastMax, String text) {
    return new MasterworkGains.Row(id, name, ICON, from, to, cap, pastMax, text, List.of());
  }

  @Test
  void rowsRunFromGainingToUnchangedToUnlearnedWithTheLevelBeforeAndAfter() {
    MasterworkGains gains = MasterworkGains.of(skill(List.of()), rules(), Map.of("jump", 1, "roll", 2, "vault", 2));

    assertThat(gains.perk()).isEqualTo("Falls never hurt");
    assertThat(gains.bonusLevels()).isEqualTo(1);
    assertThat(gains.rows()).containsExactly(
        row("jump", "Jump", 1, 2, 3, false, ""),
        row("roll", "Roll", 2, 3, 3, true, ""),
        row("vault", "Vault", 2, 2, 2, false, ""),
        row("dash", "Dash", 0, 0, 3, false, "Dash twice"));
    assertThat(gains.raised()).isEqualTo(2);
    assertThat(gains.rows().get(2).gains()).isFalse();
  }

  @Test
  void aSkillWithGroupsRaisesMembersToTheGroupsLevelAndNamesItsGroups() {
    MasterworkGroupView leaps = new MasterworkGroupView(adaptation("leaps", "Leaps", 3), List.of("dash", "jump"), "Leap farther");

    MasterworkGains gains = MasterworkGains.of(skill(List.of(leaps)), rules(), Map.of("dash", 3, "jump", 1));

    assertThat(gains.groups()).containsExactly(new MasterworkGains.Group("Leaps", ICON, "Leap farther", List.of("Dash", "Jump")));
    assertThat(gains.groupNames()).isEqualTo("Leaps");
    assertThat(gains.bonusLevels()).isZero();
    assertThat(gains.rows()).containsExactly(
        row("dash", "Dash", 3, 3, 3, false, "Dash twice"),
        row("jump", "Jump", 1, 3, 3, false, ""));
    assertThat(gains.raised()).isEqualTo(1);
  }

  @Test
  void aSkillTheRulesDoNotNameStillShowsItsLevelGains() {
    MasterworkGains gains = MasterworkGains.of(skill(List.of()), new MasterworkView(25, 1, List.of()), Map.of("dash", 3, "jump", 2));

    assertThat(gains.perk()).isEmpty();
    assertThat(gains.rows()).containsExactly(row("jump", "Jump", 2, 3, 3, false, ""), row("dash", "Dash", 3, 3, 3, false, ""));
  }

  @Test
  void aRaisedRowCarriesTheStatLinesThatChangeIncludingThosePastTheMax() {
    List<MasterworkGains.Source> sources = List.of(
        new MasterworkGains.Source("jump", "Jump", ICON, 1, 3, false, true, "",
            (int level) -> List.of("Height " + level, "Cooldown 5s")),
        new MasterworkGains.Source("roll", "Roll", ICON, 2, 2, true, true, "", (int level) -> List.of("Distance " + level)));

    MasterworkGains gains = MasterworkGains.of(ICON, "Windrunner: Falls never hurt", 2, List.of(), sources);

    assertThat(gains.rows().get(0).to()).isEqualTo(3);
    assertThat(gains.rows().get(0).stats()).containsExactly("Height 1 » 3");
    assertThat(gains.rows().get(1).to()).isEqualTo(4);
    assertThat(gains.rows().get(1).cap()).isEqualTo(4);
    assertThat(gains.rows().get(1).stats()).containsExactly("Distance 2 » 4");
    assertThat(gains.perkName()).isEqualTo("Windrunner");
    assertThat(gains.perkText()).isEqualTo("Falls never hurt");
  }

  @Test
  void aMemberTheRegionGrantsIsNotRaisedByItsGroup() {
    List<MasterworkGains.Source> sources = List.of(
        new MasterworkGains.Source("dash", "Dash", ICON, 3, 3, false, true, "", (int level) -> List.of()),
        new MasterworkGains.Source("jump", "Jump", ICON, 1, 3, false, false, "", (int level) -> List.of()));

    MasterworkGains gains = MasterworkGains.of(ICON, "", 1, List.of(new MasterworkGains.Set("Leaps", ICON, "", List.of("dash", "jump"))), sources);

    assertThat(gains.rows()).extracting(MasterworkGains.Row::to).containsExactly(3, 1);
  }
}
