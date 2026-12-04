package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.content.adaptation.nether.NetherSoulStrider;
import art.arcane.adapt.content.adaptation.nether.NetherStriderBond;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NetherLockedStatsTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillSwords.class, "swords");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void striderBondShowsNoRescueRadiusBeforeRescueUnlocks() {
    Adaptation<?> bond = adaptation(NetherStriderBond.ID);

    assertThat(stats(bond, 1).get(1)).startsWith("+ - ");
    assertThat(stats(bond, 2).get(1)).doesNotStartWith("+ - ");
  }

  @Test
  void soulStriderShowsNoBurstBelowItsTopLevel() {
    Adaptation<?> strider = adaptation(NetherSoulStrider.ID);

    assertThat(stats(strider, 1).get(1)).startsWith("+ - ");
    assertThat(stats(strider, strider.getMaxLevel()).get(1)).doesNotStartWith("+ - ");
  }

  private static Adaptation<?> adaptation(Id id) {
    return AdaptApi.content().adaptation(id).orElseThrow();
  }

  private static List<String> stats(Adaptation<?> adaptation, int level) {
    StatLines lines = new StatLines();
    adaptation.addStats(level, lines);
    return lines.lines().stream().map(C::stripColor).map(String::strip).toList();
  }
}
