package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** On a mutated Axes line, Sundering Cleave sends one flake burst per stack gained and none at the cap. */
class SunderCuesTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillUnarmed.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    axes.bench.ability("axes", "unarmed", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void eachGainedStackShredsOnce() {
    List<AdaptEffectEvent> shreds = axes.cues(AxesDeclarations.CUE_SUNDERING_SHRED);

    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);

    assertThat(shreds).hasSize(2);
    assertThat(shreds).allMatch((AdaptEffectEvent shred) -> shred.args().integer("gained", 0) == 1);
  }

  @Test
  void aHitAtTheCapShredsNothing() {
    int cap = AxesKit.sunderCap(axes.bench.player);
    for (int i = 0; i < cap; i++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
    List<AdaptEffectEvent> shreds = axes.cues(AxesDeclarations.CUE_SUNDERING_SHRED);

    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(cap);
    assertThat(shreds).isEmpty();
  }

  @Test
  void theArcCarriesItsReach() {
    MutationKit.zombie(axes.bench.world, 1.5D, 61D, 2.5D);
    List<AdaptEffectEvent> arcs = axes.cues(AxesDeclarations.CUE_SUNDERING_ARC);

    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);

    assertThat(arcs).hasSize(1);
    assertThat(arcs.get(0).args().number("reach", 0D)).isBetween(2D, 6D);
  }
}
