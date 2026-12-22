package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Chronos, first ability: Blink Wake leaves a Stasis bubble where you left. */
class BlinkWakeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeProjectile arrow;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillChronos.class));
    arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 2.5D, SignatureBench.Y + 1D, 0.5D)));
    arrow.setVelocity(new Vec3(-1.5D, 0D, 0D));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPearlLeavesABubbleThatFreezesAProjectileAimedAtWhereYouStood() {
    BlinkWake wake = learn(1);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));
    pulse(wake);

    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(arrow.hasGravity()).isFalse();
  }

  @Test
  void aBlinkLeavesOneTooAndTheCooldownStopsASecondBubble() {
    BlinkWake wake = learn(3);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    pulse(wake);
    assertThat(arrow.velocity()).isEqualTo(Vec3.ZERO);

    FakeProjectile second = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, RiftArrivalMoves.FAR_X + 1D, SignatureBench.Y + 1D, 0.5D)));
    second.setVelocity(new Vec3(-1.5D, 0D, 0D));
    RiftArrivalMoves.pearl(bench, new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    pulse(wake);

    assertThat(second.velocity()).isEqualTo(new Vec3(-1.5D, 0D, 0D));
  }

  @Test
  void aCommandTeleportLeavesNoBubble() {
    BlinkWake wake = learn(3);

    RiftArrivalMoves.move(bench, RiftArrivalMoves.far(bench), TeleportCause.COMMAND);
    pulse(wake);

    assertThat(arrow.velocity()).isEqualTo(new Vec3(-1.5D, 0D, 0D));
  }

  @Test
  void theBubbleLastsLongerAndTheCooldownShrinksWithTheLevel() {
    BlinkWake wake = learn(1);

    assertThat(wake.getConfig().bubbleMillisByLevel).containsExactly(3_000L, 4_000L, 6_000L);
    assertThat(List.of(wake.cooldownMillis(1), wake.cooldownMillis(2), wake.cooldownMillis(3)))
        .containsExactly(12_000L, 10_000L, 8_000L);
  }

  private BlinkWake learn(int level) {
    bench.ability("rift", "chronos", AbilitySlot.FIRST, level);
    return bench.handler("rift", "chronos", AbilitySlot.FIRST, BlinkWake.class);
  }

  private void pulse(BlinkWake wake) {
    for (int tick = 0; tick < 4; tick++) {
      wake.onTick();
      bench.advance(1);
    }
  }
}
