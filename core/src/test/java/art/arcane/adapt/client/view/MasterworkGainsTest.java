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

  private static SkillView skill(List<MasteryView> groups) {
    return new SkillView("agility", "Agility", "", ICON, 0x55FF55, true, List.of(), List.of(),
        List.of(adaptation("dash", "Dash", 3), adaptation("jump", "Jump", 3), adaptation("roll", "Roll", 2), adaptation("vault", "Vault", 2)),
        groups);
  }

  private static MasterworkView rules() {
    return new MasterworkView(25, 1, 20, 30, List.of(new MasterworkView.Entry("agility", "Windrunner", "Falls never hurt",
        List.of(new MasterworkView.Gain("dash", "Dash twice", false), new MasterworkView.Gain("roll", "", true)), "Falls heal")));
  }

  private static PlayerView player(Map<String, Integer> levels, MasterworkState masterwork, long knowledge, List<String> masteries) {
    return new PlayerView(new PlayerHeader(1, 0D, 0, 5, 0L), List.of(new SkillLineView("agility", 0D, 30, 0D, 1D, knowledge, masterwork)),
        levels, List.of(), PlayerAccess.NONE, masteries, List.of());
  }

  private static PlayerView player(Map<String, Integer> levels) {
    return player(levels, MasterworkState.AVAILABLE, 0L, List.of());
  }

  private static MasterworkGains.Row row(String id, String name, int from, int to, int cap, boolean pastMax, String text) {
    return new MasterworkGains.Row(id, name, ICON, from, to, cap, pastMax, text, List.of());
  }

  @Test
  void rowsRunFromGainingToUnchangedToUnlearnedWithTheLevelBeforeAndAfter() {
    MasterworkGains gains = MasterworkGains.of(skill(List.of()), rules(), player(Map.of("jump", 1, "roll", 2, "vault", 2)));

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
  void aSkillWithMasteriesStillRaisesLevelsAndOffersEachMasteryAndItsCapstone() {
    MasteryView leaps = new MasteryView("agility/leaps", "Leaps", ICON, List.of("dash", "jump"), "Leap farther", "");

    MasterworkGains locked = MasterworkGains.of(skill(List.of(leaps)), rules(), player(Map.of("dash", 3, "jump", 1)));
    MasterworkGains poor = MasterworkGains.of(skill(List.of(leaps)), rules(),
        player(Map.of("dash", 3, "jump", 1), MasterworkState.MASTERWORKED, 19L, List.of()));
    MasterworkGains ready = MasterworkGains.of(skill(List.of(leaps)), rules(),
        player(Map.of("dash", 3, "jump", 1), MasterworkState.MASTERWORKED, 20L, List.of()));
    MasterworkGains bought = MasterworkGains.of(skill(List.of(leaps)), rules(),
        player(Map.of("dash", 3, "jump", 1), MasterworkState.MASTERWORKED, 30L, List.of("agility/leaps")));

    assertThat(locked.masteries()).containsExactly(new MasterworkGains.Mastery("agility/leaps", "Leaps", ICON, "Leap farther",
        List.of(new MasterworkGains.Member("dash", "Dash", ICON, 3), new MasterworkGains.Member("jump", "Jump", ICON, 1)),
        MasterworkGains.State.LOCKED, 20));
    assertThat(locked.capstone()).isEqualTo(new MasterworkGains.Capstone("Falls heal", MasterworkGains.State.LOCKED, 30));
    assertThat(locked.bonusLevels()).isEqualTo(1);
    assertThat(locked.rows()).extracting(MasterworkGains.Row::to).containsExactlyInAnyOrder(2, 3);
    assertThat(poor.masteries().get(0).state()).isEqualTo(MasterworkGains.State.KNOWLEDGE);
    assertThat(ready.masteries().get(0).state()).isEqualTo(MasterworkGains.State.AVAILABLE);
    assertThat(ready.capstone().state()).isEqualTo(MasterworkGains.State.MASTERIES);
    assertThat(bought.masteries().get(0).state()).isEqualTo(MasterworkGains.State.BOUGHT);
    assertThat(bought.capstone().state()).isEqualTo(MasterworkGains.State.AVAILABLE);
  }

  @Test
  void aSkillTheRulesDoNotNameStillShowsItsLevelGains() {
    MasterworkGains gains = MasterworkGains.of(skill(List.of()), new MasterworkView(25, 1, 20, 30, List.of()), player(Map.of("dash", 3, "jump", 2)));

    assertThat(gains.perk()).isEmpty();
    assertThat(gains.rows()).containsExactly(row("jump", "Jump", 2, 3, 3, false, ""), row("dash", "Dash", 3, 3, 3, false, ""));
  }

  @Test
  void aRaisedRowCarriesTheStatLinesThatChangeIncludingThosePastTheMax() {
    List<MasterworkGains.Source> sources = List.of(
        new MasterworkGains.Source("jump", "Jump", ICON, 1, 3, false, "",
            (int level) -> List.of("Height " + level, "Cooldown 5s")),
        new MasterworkGains.Source("roll", "Roll", ICON, 2, 2, true, "", (int level) -> List.of("Distance " + level)));

    MasterworkGains gains = MasterworkGains.of(ICON, "Windrunner: Falls never hurt", 2, List.of(), null, sources);

    assertThat(gains.rows().get(0).to()).isEqualTo(3);
    assertThat(gains.rows().get(0).stats()).containsExactly("Height 1 » 3");
    assertThat(gains.rows().get(1).to()).isEqualTo(4);
    assertThat(gains.rows().get(1).cap()).isEqualTo(4);
    assertThat(gains.rows().get(1).stats()).containsExactly("Distance 2 » 4");
    assertThat(gains.perkName()).isEqualTo("Windrunner");
    assertThat(gains.perkText()).isEqualTo("Falls never hurt");
  }

  @Test
  void aCapstoneLineReadsItsOwnNameUpToTheColonAndHasNoneWithout() {
    MasterworkGains.Capstone named = new MasterworkGains.Capstone("Perfect Parry: parry timing widens to 0.35s",
        MasterworkGains.State.AVAILABLE, 30);
    MasterworkGains.Capstone wide = new MasterworkGains.Capstone("完璧なパリィ：受付時間が0.35秒に延びる", MasterworkGains.State.AVAILABLE, 30);
    MasterworkGains.Capstone plain = new MasterworkGains.Capstone("Falls heal", MasterworkGains.State.AVAILABLE, 30);

    assertThat(named.name()).isEqualTo("Perfect Parry");
    assertThat(named.effect()).isEqualTo("Parry timing widens to 0.35s");
    assertThat(wide.name()).isEqualTo("完璧なパリィ");
    assertThat(wide.effect()).isEqualTo("受付時間が0.35秒に延びる");
    assertThat(plain.name()).isEmpty();
    assertThat(plain.effect()).isEqualTo("Falls heal");
  }
}
