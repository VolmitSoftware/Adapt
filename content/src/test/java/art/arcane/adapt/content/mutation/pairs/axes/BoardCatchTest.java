package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Blocking, third ability: Board Catch bounces a thrown axe back to a raised shield. */
class BoardCatchTest {
  private static final Id AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aRaisedShieldCatchesTheAxeAndCutsItsCooldown() {
    axes.bench.ability("axes", "blocking", AbilitySlot.THIRD, 1);
    axes.bench.player.setCooldown(AXE, 40);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 3.5D);

    axes.land(near(3D), zombie);
    axes.bench.player.setBlocking(true);
    axes.bench.advance(4);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
    assertThat(axes.bench.player.cooldownTicks(AXE)).isLessThanOrEqualTo(30);
    assertThat(GuardStacks.held(axes.bench.player)).isEqualTo(1);
  }

  @Test
  void aCatchCutsWhatIsLeftOfWorldsplittersThrowCooldown() {
    axes.bench.ability("axes", "blocking", AbilitySlot.THIRD, 3);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.holding(FakeItem.tool(AXE, 250));
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 3.5D);
    ProjectileRef ball = axes.worldsplitterThrow();
    ball.teleport(axes.bench.player.location().add(0D, 0D, 3D), null);

    axes.land(ball, zombie);
    axes.bench.player.setBlocking(true);
    axes.bench.advance(4);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
    assertThat(axes.bench.player.cooldownTicks(AXE)).isPositive().isLessThanOrEqualTo(20);
  }

  @Test
  void aLowShieldStillGetsTheAxeBackWithoutTheBonus() {
    axes.bench.ability("axes", "blocking", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 3.5D);

    axes.land(near(3D), zombie);
    axes.bench.advance(4);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
    assertThat(GuardStacks.held(axes.bench.player)).isZero();
  }

  @Test
  void aHitBeyondTheFirstLevelRangeDoesNotBounce() {
    axes.bench.ability("axes", "blocking", AbilitySlot.THIRD, 1);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 6.5D);

    axes.land(near(6D), zombie);
    axes.bench.advance(10);

    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void anAxeComingBackToADeadThrowerDropsWhereTheyLie() {
    axes.bench.ability("axes", "blocking", AbilitySlot.THIRD, 1);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 3.5D);

    axes.land(near(3D), zombie);
    axes.bench.player.setDead(true);
    axes.bench.advance(10);

    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(axes.bench.world.items()).anyMatch((FakeItemEntity item) -> AXE.equals(item.item().type()));
  }

  private ProjectileRef near(double ahead) {
    ProjectileRef ball = axes.stamped(ahead);
    ball.teleport(axes.bench.player.location().add(0D, 0D, ahead), null);
    return ball;
  }
}
