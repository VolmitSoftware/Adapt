package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Seaborne, third ability: Driftwood Hide feeds Tidal Ward from logs chopped while wet. */
class DriftwoodHideTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private SeaborneTidalWard ward;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillSeaborne.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    ward = (SeaborneTidalWard) axes.bench.registry.getAdaptation(SeaborneTidalWard.ID);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitMakesTheNextChopOnDryGroundFeedTheWard() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("seaborne", Leviathan.class, 1);
    assertThat(SeaborneWet.isWet(axes.bench.player)).isFalse();
    axes.bench.kit.hit(axes.bench.player, MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D), 5D, false);
    assertThat(SeaborneWet.isWet(axes.bench.player)).isTrue();
    axes.chop(2, 61, 0, "oak_log");
    assertThat(ward.held(axes.bench.player)).isGreaterThanOrEqualTo(2D);
  }

  @Test
  void itNamesTidalWardAsWhatItNeeds() {
    axes.bench.kit.mutate("axes", "seaborne");

    assertThat(axes.bench.handler("axes", "seaborne", AbilitySlot.THIRD, DriftwoodHide.class).getRequired())
        .containsExactly(SeaborneTidalWard.ID);
  }

  @Test
  void aLogChoppedStandingInWaterAddsWard() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("seaborne", Leviathan.class, 1);
    axes.bench.player.setInWater(true);

    axes.chop(2, 61, 0, "oak_log");

    assertThat(ward.held(axes.bench.player)).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void theTopLevelAddsTwoPerLog() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("seaborne", Leviathan.class, 1);
    axes.bench.player.setInWater(true);

    axes.chop(2, 61, 0, "oak_log");
    axes.chop(2, 61, 0, "oak_log");

    assertThat(ward.held(axes.bench.player)).isCloseTo(Math.min(4D, ward.getCap(AxesKit.level(axes.bench.player, ward))), within(1.0E-9D));
  }

  @Test
  void aDryChopAddsNothing() {
    axes.bench.ability("axes", "seaborne", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("seaborne", Leviathan.class, 1);

    axes.chop(2, 61, 0, "oak_log");

    assertThat(ward.held(axes.bench.player)).isZero();
  }
}
