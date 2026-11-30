package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Blocking, third ability: Shield Bubble carries frozen shots along with you. */
class ShieldBubbleTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Vec3 FLIGHT = new Vec3(-1D, 0D, 0D);

  @Test
  void aShotAtTheShieldIsHeldAndWalkedForward() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    Loc start = ShieldBubble.shieldCenter(bench.player);
    FakeProjectile arrow = arrowAt(start);

    bench.advance(2);
    Vec3 held = arrow.velocity();
    bench.player.teleport(bench.player.location().add(2D, 0D, 0D), TeleportCause.PLUGIN);
    bench.advance(2);

    assertThat(held).isEqualTo(Vec3.ZERO);
    assertThat(arrow.hasGravity()).isFalse();
    assertThat(arrow.location().x() - start.x()).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void theShotFliesOnWhenTheBubbleStopsFollowing() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeProjectile arrow = arrowAt(ShieldBubble.shieldCenter(bench.player));

    bench.advance(44);

    assertThat(arrow.velocity()).isEqualTo(FLIGHT);
    assertThat(arrow.hasGravity()).isTrue();
  }

  @Test
  void withoutAShieldNothingFollows() {
    learn(3);
    StasisBench.cast(bench, 30.5D, SignatureBench.Y, 0.5D);
    FakeProjectile arrow = arrowAt(ShieldBubble.shieldCenter(bench.player));

    bench.advance(2);

    assertThat(arrow.velocity()).isEqualTo(FLIGHT);
  }

  private void learn(int level) {
    bench.ability("chronos", "blocking", AbilitySlot.THIRD, level);
    bench.handler("chronos", "blocking", AbilitySlot.THIRD, ShieldBubble.class);
  }

  private FakeProjectile arrowAt(Loc at) {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), at);
    arrow.setVelocity(FLIGHT);
    return bench.world.add(arrow);
  }
}
