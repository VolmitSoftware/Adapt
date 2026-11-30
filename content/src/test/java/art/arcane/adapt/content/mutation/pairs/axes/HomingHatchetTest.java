package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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

/** Axes leading Rift, first ability: Homing Hatchet brings a thrown axe back and drags its target. */
class HomingHatchetTest {
  private static final Id AXE = Id.minecraft("iron_axe");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitBringsTheAxeBackAndDragsTheTargetTowardYou() {
    axes.bench.ability("axes", "rift", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 8.5D);

    axes.land(stamped(), zombie);
    zombie.setVelocity(new Vec3(0D, 0.4D, 0.4D));
    axes.bench.advance(1);

    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
    assertThat(zombie.velocity().z()).as("dragged after the hit's own knockback").isNegative();
  }

  @Test
  void aLongThrowComesBackOnlyAtAHigherLevel() {
    axes.bench.ability("axes", "rift", AbilitySlot.FIRST, 1);
    FakeLiving far = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 20.5D);
    ProjectileRef first = stamped();
    first.teleport(far.location(), null);

    axes.land(first, far);
    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();

    axes.bench.kit.learn("axes", "rift", AbilitySlot.FIRST, 2);
    ProjectileRef second = stamped();
    second.teleport(far.location(), null);
    axes.land(second, far);
    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(AXE);
  }

  @Test
  void withoutTheAbilityTheAxeIsLeftToThrowingAxe() {
    axes.bench.kit.mutate("axes", "rift");
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 8.5D);

    axes.land(stamped(), zombie);

    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  private ProjectileRef stamped() {
    ProjectileRef ball = axes.thrown("iron_axe");
    ball.teleport(axes.bench.player.location().add(0D, 1D, 8D), null);
    axes.bench.player.data().set(DataKey.of(AxesKit.recoveryKey(ball.uuid()), DataCodecs.BYTE_ARRAY),
        AdaptApi.platform().host().items().serialize(FakeItem.tool("iron_axe", 250)));
    return ball;
  }
}
