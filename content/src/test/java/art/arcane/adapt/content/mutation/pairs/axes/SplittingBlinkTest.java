package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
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
import static org.assertj.core.api.Assertions.within;

/** Axes leading Rift, third ability: Splitting Blink throws a blocker back through the void. */
class SplittingBlinkTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving blocker;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRift.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int z = 0; z <= 10; z++) {
      axes.bench.world.set(0, 60, z, "stone");
    }
    blocker = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitOnARaisedShieldBlinksTheBlockerBack() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 1);
    raise();

    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);

    assertThat(blocker.location().z()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBlinksFourBlocks() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    raise();

    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);

    assertThat(blocker.location().z()).isCloseTo(6.5D, within(1.0E-9D));
  }

  @Test
  void anOpenGuardIsNotBlinked() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);

    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);

    assertThat(blocker.location().z()).isEqualTo(2.5D);
  }

  private void raise() {
    blocker.setHandRaised(true);
    blocker.setActiveItem(FakeItem.of("shield"));
  }
}
