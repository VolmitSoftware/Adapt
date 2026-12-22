package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Taming, third ability: Bark Coat pads your nearest pet with bark while you chop. */
class BarkCoatTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTaming.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void eightLogsCoatThePetOnceAtTheFirstLevel() {
    axes.bench.ability("axes", "taming", AbilitySlot.THIRD, 1);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 3.5D, 0.5D);

    chop(7);
    assertThat(wolf.absorption()).isZero();
    chop(9);

    assertThat(wolf.absorption()).isEqualTo(4D);
  }

  @Test
  void theTopLevelCoatsFasterAndThicker() {
    axes.bench.ability("axes", "taming", AbilitySlot.THIRD, 3);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 3.5D, 0.5D);

    chop(16);

    assertThat(wolf.absorption()).isEqualTo(12D);
  }

  @Test
  void aStrayAnimalGetsNoBark() {
    axes.bench.ability("axes", "taming", AbilitySlot.THIRD, 3);
    AxesMob stray = AxesMob.animal(axes.bench.platform, Id.minecraft("wolf"), 3.5D, 0.5D);

    chop(8);

    assertThat(stray.absorption()).isZero();
  }

  @Test
  void aDirectAttackProtectsOnlyTheNearestPetsUpToTheCombatLimit() {
    axes.bench.ability("axes", "taming", AbilitySlot.THIRD, 2);
    AxesMob near = AxesMob.pet(axes.bench.platform, axes.bench.player, 1.5D, 0.5D);
    AxesMob next = AxesMob.pet(axes.bench.platform, axes.bench.player, 2.5D, 0.5D);
    AxesMob far = AxesMob.pet(axes.bench.platform, axes.bench.player, 4.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    for (int n = 0; n < 5; n++) {
      axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    }
    assertThat(near.absorption()).isEqualTo(12D);
    assertThat(next.absorption()).isEqualTo(12D);
    assertThat(far.absorption()).isZero();
  }

  private void chop(int logs) {
    for (int i = 0; i < logs; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }
}
